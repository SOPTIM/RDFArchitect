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

import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.util.Paths;
import org.rdfarchitect.git.GitAuthor;
import org.rdfarchitect.git.GitCommit;
import org.rdfarchitect.git.PortableFileNames;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Creates commits that add or replace files, without a working tree. */
@UtilityClass
class GitFileCommitter {

    /**
     * Writes the commit to the repository without moving a branch to it.
     *
     * @throws org.rdfarchitect.exception.git.GitImportException if Git does not allow a path, or a
     *     folder or another kind of entry is in its place
     */
    ObjectId commit(
            Repository repository,
            ObjectId parent,
            String folder,
            GitCommit content,
            GitAuthor author)
            throws IOException {
        var tree = repository.parseCommit(parent).getTree();
        for (var file : content.files()) {
            checkPath(folder.isEmpty() ? file.name() : folder + "/" + file.name());
        }
        try (var inserter = repository.newObjectInserter();
                var reader = repository.newObjectReader()) {
            var blobs = new HashMap<String, ObjectId>();
            for (var file : content.files()) {
                blobs.put(file.name(), inserter.insert(Constants.OBJ_BLOB, file.content()));
            }
            var folders = folder.isEmpty() ? List.<String>of() : List.of(folder.split("/"));

            var commit = new CommitBuilder();
            commit.setTreeId(writeTree(reader, inserter, tree, folders, blobs));
            commit.setParentId(parent);
            var person = new PersonIdent(author.name(), author.email());
            commit.setAuthor(person);
            commit.setCommitter(person);
            commit.setMessage(content.message());
            var id = inserter.insert(commit);
            inserter.flush();
            return id;
        }
    }

    /**
     * Writes the tree with the files added in the given folder. Only the folders on the way to it
     * are read: a small repository can expand to more paths than fit into memory.
     *
     * @param tree the tree to change, or {@code null} for a new folder
     */
    private ObjectId writeTree(
            ObjectReader reader,
            ObjectInserter inserter,
            ObjectId tree,
            List<String> folders,
            Map<String, ObjectId> blobs)
            throws IOException {
        var entries = new HashMap<String, Entry>();
        if (tree != null) {
            var parser = new CanonicalTreeParser(null, reader, tree);
            for (; !parser.eof(); parser.next(1)) {
                var name = new byte[parser.getNameLength()];
                parser.getName(name, 0);
                entries.put(
                        // Names in other encodings than UTF-8 must stay distinct.
                        new String(name, StandardCharsets.ISO_8859_1),
                        new Entry(name, parser.getEntryFileMode(), parser.getEntryObjectId()));
            }
        }
        if (folders.isEmpty()) {
            blobs.forEach(
                    (name, blob) -> {
                        var old = entries.get(key(name));
                        if (old != null
                                && !FileMode.REGULAR_FILE.equals(old.mode())
                                && !FileMode.EXECUTABLE_FILE.equals(old.mode())) {
                            throw GitImportProblems.invalidPath(name);
                        }
                        put(entries, name, FileMode.REGULAR_FILE, blob);
                    });
        } else {
            var name = folders.getFirst();
            var child = entries.get(key(name));
            if (child == null) {
                checkNewFolder(name, entries.values());
            } else if (!FileMode.TREE.equals(child.mode())) {
                throw GitImportProblems.invalidPath(name);
            }
            var childTree =
                    writeTree(
                            reader,
                            inserter,
                            child == null ? null : child.id(),
                            folders.subList(1, folders.size()),
                            blobs);
            put(entries, name, FileMode.TREE, childTree);
        }
        var formatter = new TreeFormatter();
        entries.values().stream()
                .sorted(Entry.GIT_ORDER)
                .forEach(e -> formatter.append(e.name(), 0, e.name().length, e.mode(), e.id()));
        return inserter.insert(formatter);
    }

    private void put(Map<String, Entry> entries, String name, FileMode mode, ObjectId id) {
        entries.merge(
                key(name),
                new Entry(Constants.encode(name), mode, id),
                (old, added) -> new Entry(old.name(), old.mode(), id));
    }

    private String key(String name) {
        return new String(Constants.encode(name), StandardCharsets.ISO_8859_1);
    }

    private record Entry(byte[] name, FileMode mode, ObjectId id) {

        static final Comparator<Entry> GIT_ORDER =
                (a, b) ->
                        Paths.compare(
                                a.name,
                                0,
                                a.name.length,
                                a.mode.getBits(),
                                b.name,
                                0,
                                b.name.length,
                                b.mode.getBits());
    }

    private void checkPath(String path) {
        try {
            new DirCacheEntry(path);
        } catch (IllegalArgumentException _) {
            throw GitImportProblems.invalidPath(path);
        }
    }

    /**
     * Refuses a new folder if Windows cannot create it, or if Windows and macOS would merge it with
     * an existing one.
     */
    private void checkNewFolder(String name, Collection<Entry> siblings) {
        for (var sibling : siblings) {
            var existing = new String(sibling.name(), StandardCharsets.UTF_8);
            if (existing.equalsIgnoreCase(name)) {
                throw GitImportProblems.folderDiffersInCase(name, existing);
            }
        }
        if (!PortableFileNames.isPortable(name)) {
            throw GitImportProblems.folderNotPortable(name);
        }
    }
}
