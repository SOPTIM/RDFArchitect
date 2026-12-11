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

package org.rdfarchitect.services.git;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.TagOpt;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.FileUtils;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.services.update.graph.InMemoryMultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Reads the importable files of one folder of a Git repository. Fetches only the newest commit of
 * one branch into a temporary bare repository, which is deleted again before returning.
 */
@Component
public class GitFolderReader {

    private static final Logger logger = LoggerFactory.getLogger(GitFolderReader.class);

    private static final String ZIP_EXTENSION = ".zip";

    private static final String NOT_READABLE =
            "The repository could not be read. Check URL, branch and path.";

    /**
     * Reads the files directly in a folder of a branch that the schema import accepts.
     *
     * @param repositoryUrl the checked https or http URL of the repository
     * @param branch the branch
     * @param path the folder, empty or {@code null} for the repository root
     * @return the files with the branch and commit they were read from
     * @throws GitImportException if the files cannot be read
     */
    public GitFolder read(URI repositoryUrl, String branch, String path) {
        var folderPath = normalizePath(path);
        var branchName = normalizeBranch(branch);

        Path directory;
        try {
            directory = Files.createTempDirectory("rdfa-git-import-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (var git = Git.init().setBare(true).setDirectory(directory.toFile()).call()) {
            var repository = git.getRepository();
            var ref = Constants.R_HEADS + branchName;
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
            var files = readFolder(repository, commitId, folderPath);
            logger.info(
                    "Read {} file(s) from {}, branch {}, folder \"{}\", commit {}.",
                    files.size(),
                    repositoryUrl,
                    branchName,
                    folderPath,
                    commitId.name());
            return new GitFolder(branchName, folderPath, commitId.name(), files);
        } catch (GitAPIException | IOException e) {
            logger.info("Could not read {}: {}", repositoryUrl, e.getMessage());
            throw new GitImportException(NOT_READABLE, e);
        } finally {
            deleteQuietly(directory);
        }
    }

    /**
     * Returns the folder path without leading and trailing slashes.
     *
     * @throws GitImportException if a segment of the path is {@code .} or {@code ..}
     */
    static String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        var segments =
                Arrays.stream(path.strip().replace('\\', '/').split("/"))
                        .filter(segment -> !segment.isEmpty())
                        .toList();
        if (segments.stream().anyMatch(segment -> segment.equals(".") || segment.equals(".."))) {
            throw notReadable();
        }
        return String.join("/", segments);
    }

    private static String normalizeBranch(String branch) {
        var name = branch == null ? "" : branch.strip();
        if (name.startsWith(Constants.R_HEADS)) {
            name = name.substring(Constants.R_HEADS.length());
        }
        if (name.isEmpty()) {
            throw notReadable();
        }
        return name;
    }

    private static List<MultipartFile> readFolder(
            Repository repository, ObjectId commitId, String path) throws IOException {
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
            var files = new ArrayList<MultipartFile>();
            try (var walk = new TreeWalk(repository)) {
                walk.addTree(folder);
                walk.setRecursive(false);
                while (walk.next()) {
                    var name = walk.getNameString();
                    if (!isFile(walk.getFileMode(0)) || !isImportable(name)) {
                        continue;
                    }
                    var loader = repository.open(walk.getObjectId(0), Constants.OBJ_BLOB);
                    try (var content = loader.openStream()) {
                        files.add(InMemoryMultipartFile.of(name, content));
                    }
                }
            }
            if (files.isEmpty()) {
                throw notReadable();
            }
            return files;
        }
    }

    private static boolean isFile(FileMode mode) {
        return FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode);
    }

    private static boolean isImportable(String fileName) {
        return RDFFileLanguages.of(fileName) != null
                || fileName.toLowerCase(Locale.ROOT).endsWith(ZIP_EXTENSION);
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
            logger.warn("Could not delete the temporary repository {}.", directory, e);
        }
    }
}
