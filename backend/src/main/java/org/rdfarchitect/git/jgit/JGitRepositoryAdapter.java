/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

package org.rdfarchitect.git.jgit;

import lombok.extern.slf4j.Slf4j;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.TagOpt;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.FileUtils;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.git.GitSource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Reads from Git repositories with JGit. Fetches only the newest commit of one branch into a
 * temporary bare repository, which is deleted again before returning.
 */
@Component
@Slf4j
public class JGitRepositoryAdapter implements GitRepositoryPort {

    private static final String NOT_READABLE =
            "The repository could not be read. Check URL, branch and path.";

    @Override
    public GitFolder readFolder(GitSource source, Predicate<String> fileNameFilter) {
        var repositoryUrl = source.repositoryUrl();
        if (source.branch() == null || source.branch().isEmpty()) {
            throw notReadable();
        }
        var ref = Constants.R_HEADS + source.branch();
        if (!Repository.isValidRefName(ref)) {
            throw notReadable();
        }

        Path directory;
        try {
            directory = Files.createTempDirectory("rdfa-git-import-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (var git = Git.init().setBare(true).setDirectory(directory.toFile()).call()) {
            var repository = git.getRepository();
            git.fetch()
                    .setRemote(repositoryUrl.toString())
                    .setRefSpecs(new RefSpec("+" + ref + ":" + ref))
                    .setDepth(1)
                    .setTagOpt(TagOpt.NO_TAGS)
                    .call();
            var commitId = repository.resolve(ref);
            if (commitId == null) {
                throw notReadable();
            }
            var files = readFolder(repository, commitId, source.path(), fileNameFilter);
            log.info(
                    "Read {} file(s) from {}, branch {}, folder \"{}\", commit {}.",
                    files.size(),
                    repositoryUrl,
                    source.branch(),
                    source.path(),
                    commitId.name());
            return new GitFolder(source.branch(), source.path(), commitId.name(), files);
        } catch (GitAPIException | JGitInternalException | IOException e) {
            log.info("Could not read {}: {}", repositoryUrl, e.getMessage());
            throw new GitImportException(NOT_READABLE, e);
        } finally {
            deleteQuietly(directory);
        }
    }

    private static List<GitFile> readFolder(
            Repository repository, ObjectId commitId, String path, Predicate<String> fileNameFilter)
            throws IOException {
        try (var revWalk = new RevWalk(repository)) {
            ObjectId folder = revWalk.parseCommit(commitId).getTree();
            if (!path.isEmpty()) {
                try (var walk = TreeWalk.forPath(repository, path, folder)) {
                    if (walk == null || !FileMode.TREE.equals(walk.getFileMode(0))) {
                        throw notReadable();
                    }
                    folder = walk.getObjectId(0);
                }
            }
            var files = new ArrayList<GitFile>();
            try (var walk = new TreeWalk(repository)) {
                walk.addTree(folder);
                walk.setRecursive(false);
                while (walk.next()) {
                    var name = walk.getNameString();
                    if (!isFile(walk.getFileMode(0)) || !fileNameFilter.test(name)) {
                        continue;
                    }
                    var loader = repository.open(walk.getObjectId(0), Constants.OBJ_BLOB);
                    try (var content = loader.openStream()) {
                        files.add(new GitFile(name, content.readAllBytes()));
                    }
                }
            }
            return files;
        }
    }

    private static boolean isFile(FileMode mode) {
        return FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode);
    }

    private static GitImportException notReadable() {
        return new GitImportException(NOT_READABLE);
    }

    private static void deleteQuietly(Path directory) {
        try {
            FileUtils.delete(
                    directory.toFile(),
                    FileUtils.RECURSIVE | FileUtils.RETRY | FileUtils.SKIP_MISSING);
        } catch (IOException e) {
            log.warn("Could not delete the temporary repository {}.", directory, e);
        }
    }
}
