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

import lombok.experimental.UtilityClass;

import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.git.GitFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Reads the files of one folder from a commit in a local repository. */
@UtilityClass
class GitTreeReader {

    /**
     * Returns the files directly in the folder whose names pass the filter. Subfolders are skipped.
     *
     * @throws org.rdfarchitect.exception.git.GitImportException if the folder does not exist or the
     *     files are larger than the limits allow
     */
    List<GitFile> readFiles(
            Repository repository,
            ObjectId commitId,
            String path,
            Predicate<String> fileNameFilter,
            GitImportProperties properties)
            throws IOException {
        var folder = findFolder(repository, repository.parseCommit(commitId).getTree(), path);
        var files = new ArrayList<GitFile>();
        var size = 0L;
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(folder);
            walk.setRecursive(false);
            while (walk.next()) {
                var name = walk.getNameString();
                if (!isFile(walk.getFileMode(0)) || !fileNameFilter.test(name)) {
                    continue;
                }
                var loader = repository.open(walk.getObjectId(0), Constants.OBJ_BLOB);
                size += loader.getSize();
                if (size > properties.getMaxSize().toBytes()) {
                    throw GitImportProblems.sizeLimitExceeded(properties);
                }
                try (var content = loader.openStream()) {
                    files.add(new GitFile(name, content.readAllBytes()));
                }
            }
        }
        return files;
    }

    private ObjectId findFolder(Repository repository, ObjectId root, String path)
            throws IOException {
        if (path.isEmpty()) {
            return root;
        }
        try (var walk = TreeWalk.forPath(repository, path, root)) {
            if (walk == null || !FileMode.TREE.equals(walk.getFileMode(0))) {
                throw GitImportProblems.pathNotFound(path);
            }
            return walk.getObjectId(0);
        }
    }

    private boolean isFile(FileMode mode) {
        return FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode);
    }
}
