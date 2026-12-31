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

package org.rdfarchitect.database.inmemory;

import org.apache.jena.graph.Graph;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.models.changelog.FileChange;
import org.rdfarchitect.models.changelog.ValueChange;
import org.rdfarchitect.rdf.graph.wrapper.SnapshotParticipant;
import org.rdfarchitect.rdf.graph.wrapper.WorkspaceTransactionContext;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The constraints files of a workspace. The files are immutable, so a version copies only the map
 * and shares the files it did not change.
 */
class ConstraintsFileCollection extends SnapshotParticipant<Map<UUID, ConstraintsFile>> {

    private static final int SHOWN_REVISION_LENGTH = 8;

    private final Map<UUID, ConstraintsFile> files = new ConcurrentHashMap<>();

    private final Map<String, Graph> graphsByRevision = new ConcurrentHashMap<>();

    ConstraintsFileCollection(WorkspaceTransactionContext txnContext) {
        super(txnContext);
    }

    /**
     * Returns the files for use inside the running transaction. In a write transaction this enrols
     * the collection, because the caller may change what it hands back.
     */
    Map<UUID, ConstraintsFile> get() {
        beginChange();
        return files;
    }

    /** Returns whether there is no file, without joining a transaction. */
    boolean isEmpty() {
        return files.isEmpty();
    }

    /**
     * Returns the graph of a file, parsed once per revision. Drops the graphs of revisions the
     * collection no longer holds, so the cache stays as large as the current files.
     */
    Graph graph(ConstraintsFile file) {
        var held =
                files.values().stream()
                        .map(ConstraintsFile::getRevision)
                        .collect(Collectors.toSet());
        graphsByRevision.keySet().retainAll(held);
        return file.getParseError() != null
                ? null
                : graphsByRevision.computeIfAbsent(file.getRevision(), _ -> file.parseGraph());
    }

    /**
     * Returns a file as the history holds it, {@code null} if no version has the file with this
     * revision.
     */
    ConstraintsFile retained(UUID fileId, String revision) {
        return retainedStates()
                .map(state -> state.get(fileId))
                .filter(file -> file != null && file.getRevision().equals(revision))
                .findFirst()
                .orElse(null);
    }

    @Override
    protected Map<UUID, ConstraintsFile> snapshot() {
        return Map.copyOf(files);
    }

    @Override
    protected void restore(Map<UUID, ConstraintsFile> state) {
        files.clear();
        files.putAll(state);
    }

    @Override
    protected List<String> describeAdditions(
            Map<UUID, ConstraintsFile> before, Map<UUID, ConstraintsFile> after) {
        return after.values().stream()
                .filter(file -> !before.containsKey(file.getId()))
                .map(ConstraintsFile::getName)
                .toList();
    }

    /**
     * Compares by id, so that a rename is one change rather than a removal and an addition. Shows
     * each file as its name and the start of its revision, never its text.
     */
    @Override
    protected List<ValueChange> describeValueChanges(
            Map<UUID, ConstraintsFile> before, Map<UUID, ConstraintsFile> after) {
        return Stream.concat(before.keySet().stream(), after.keySet().stream())
                .distinct()
                .filter(id -> !Objects.equals(before.get(id), after.get(id)))
                .map(id -> describe(before.get(id), after.get(id)))
                .sorted(Comparator.comparing(ValueChange::key))
                .toList();
    }

    private static ValueChange describe(ConstraintsFile before, ConstraintsFile after) {
        var key = after != null ? after.getName() : before.getName();
        var file =
                new FileChange(
                        (after != null ? after : before).getId(),
                        before == null ? null : before.getName(),
                        before == null ? null : before.getRevision(),
                        after == null ? null : after.getName(),
                        after == null ? null : after.getRevision());
        return new ValueChange(key, describe(before), describe(after), file);
    }

    private static String describe(ConstraintsFile file) {
        return file == null
                ? null
                : file.getName() + " @ " + file.getRevision().substring(0, SHOWN_REVISION_LENGTH);
    }
}
