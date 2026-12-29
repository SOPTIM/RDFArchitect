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

import lombok.RequiredArgsConstructor;

import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Indexes a commit by file name and reads files directly in a selected folder. */
final class GitTreeReader {
    private final Map<String, ObjectId> trees = new HashMap<>();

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
        var folder =
                trees.isEmpty()
                        ? findFolder(repository, repository.parseCommit(commitId).getTree(), path)
                        : trees.get(path);
        if (folder == null) {
            throw GitImportProblems.pathNotFound(path);
        }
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

    GitPreview index(Repository repository, ObjectId commitId, LimitingProgressMonitor monitor)
            throws IOException {
        var root = repository.parseCommit(commitId).getTree();
        var folders = new ArrayList<FolderFiles>();
        var activeByDepth = new HashMap<Integer, FolderFiles>();
        activeByDepth.put(0, addFolder(folders, "", root));
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(root);
            while (walk.next()) {
                monitor.checkPreviewEntry(walk.getPathLength());
                var parent = activeByDepth.get(walk.getDepth());
                if (walk.isSubtree()) {
                    // Decode each component independently. Git names can use different encodings.
                    var path = parent.childPath(walk.getNameString());
                    var child = addFolder(folders, path, walk.getObjectId(0));
                    activeByDepth.put(walk.getDepth() + 1, child);
                    walk.enterSubtree();
                } else if (isFile(walk.getFileMode(0))) {
                    parent.add(walk.getNameString());
                }
            }
        }
        return new GitPreview(
                commitId.name(), folders.stream().map(FolderFiles::toFolder).toList());
    }

    /** Returns whether the index contains the folder with exactly this path. */
    boolean hasFolder(String path) {
        return trees.containsKey(path);
    }

    private FolderFiles addFolder(List<FolderFiles> folders, String path, ObjectId tree) {
        if (trees.putIfAbsent(path, tree) != null) {
            throw GitImportProblems.ambiguousName();
        }
        var folder = new FolderFiles(path);
        folders.add(folder);
        return folder;
    }

    @RequiredArgsConstructor
    private static final class FolderFiles {
        private final String path;
        private final LinkedHashSet<String> files = new LinkedHashSet<>();
        private int zipCount;

        String childPath(String name) {
            return path.isEmpty() ? name : path + "/" + name;
        }

        void add(String name) {
            if (!GitFile.isImportable(name)) {
                return;
            }
            if (!files.add(name)) {
                throw GitImportProblems.ambiguousName();
            }
            if (GitFile.isArchive(name)) {
                zipCount++;
            }
        }

        GitPreview.Folder toFolder() {
            return new GitPreview.Folder(path, List.copyOf(files), zipCount);
        }
    }

    private ObjectId findFolder(Repository repository, ObjectId root, String path)
            throws IOException {
        if (path.isEmpty()) {
            return root;
        }
        try (var walk = TreeWalk.forPath(repository, path, root)) {
            return walk != null && FileMode.TREE.equals(walk.getFileMode(0))
                    ? walk.getObjectId(0)
                    : null;
        }
    }

    private boolean isFile(FileMode mode) {
        return FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode);
    }
}
