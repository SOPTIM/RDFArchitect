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

import static org.assertj.core.api.Assertions.assertThat;
import static org.rdfarchitect.database.inmemory.WorkspaceFixtures.GRAPH_A;
import static org.rdfarchitect.database.inmemory.WorkspaceFixtures.WORKSPACE;
import static org.rdfarchitect.rdf.TestRDFUtils.triple;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.GraphCompressionConfig;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.models.changelog.FileChange;
import org.rdfarchitect.models.changelog.RevertScope;
import org.rdfarchitect.models.changelog.ValueChange;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

class ConstraintsFileCollectionTest {

    private static final UUID ID = UUID.randomUUID();

    private Workspace workspace;

    @BeforeEach
    void setUp() {
        workspace = new Workspace(WORKSPACE);
    }

    @Test
    void undoAndRedo_ofATextChange_switchBetweenTheTexts() {
        put("a.ttl", "# old");
        put("a.ttl", "# new");

        workspace.undo();
        var afterUndo = text();
        workspace.redo();

        assertThat(afterUndo).isEqualTo("# old");
        assertThat(text()).isEqualTo("# new");
    }

    @Test
    void commit_ofAnUnchangedFile_recordsNoVersion() {
        put("a.ttl", "# a");
        var before = newestChange();

        put("a.ttl", "# a");

        assertThat(newestChange().changeId()).isEqualTo(before.changeId());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void restoreToVersion_scope_putsFilesBackOnlyForTheWholeWorkspace(boolean wholeWorkspace) {
        WorkspaceFixtures.createGraph(workspace, GRAPH_A);
        put("a.ttl", "# old");
        var target = newestChange().changeId();
        put("a.ttl", "# new");
        WorkspaceFixtures.commitTriple(workspace, GRAPH_A, triple("s p o"), "edit a");

        workspace.restoreToVersion(
                target, wholeWorkspace ? RevertScope.everything() : RevertScope.ofGraphs(GRAPH_A));

        assertThat(text()).isEqualTo(wholeWorkspace ? "# old" : "# new");
    }

    @Test
    void removedOnUndo_ofACreation_namesTheFile() {
        put("a.ttl", "# a");

        assertThat(newestChange().removedOnUndo()).containsExactly("a.ttl");
    }

    @Test
    void changelog_ofEachOperation_showsOneValuePerFileWithNameAndRevision() {
        put("a.ttl", "# a");
        var created = valuesOfNewestChange();
        put("a.ttl", "# b");
        var changed = valuesOfNewestChange();
        commit(files -> files.put(ID, files.get(ID).withName("b.ttl")));
        var renamed = valuesOfNewestChange();
        commit(files -> files.remove(ID));
        var deleted = valuesOfNewestChange();

        var a = "b2e77fbb";
        var b = "aaddfeb1";
        var ofA = new ConstraintsFile(ID, "a.ttl", "# a").getRevision();
        var ofB = new ConstraintsFile(ID, "a.ttl", "# b").getRevision();
        assertThat(created)
                .containsExactly(
                        new ValueChange(
                                "a.ttl",
                                null,
                                "a.ttl @ " + a,
                                new FileChange(ID, null, null, "a.ttl", ofA)));
        assertThat(changed)
                .containsExactly(
                        new ValueChange(
                                "a.ttl",
                                "a.ttl @ " + a,
                                "a.ttl @ " + b,
                                new FileChange(ID, "a.ttl", ofA, "a.ttl", ofB)));
        assertThat(renamed)
                .containsExactly(
                        new ValueChange(
                                "b.ttl",
                                "a.ttl @ " + b,
                                "b.ttl @ " + b,
                                new FileChange(ID, "a.ttl", ofB, "b.ttl", ofB)));
        assertThat(deleted)
                .containsExactly(
                        new ValueChange(
                                "b.ttl",
                                "b.ttl @ " + b,
                                null,
                                new FileChange(ID, "b.ttl", ofB, null, null)));
    }

    @Test
    void retainedConstraintsFile_undoneChange_isHeldUntilANewChange() {
        put("a.ttl", "# old");
        put("a.ttl", "# undone");
        workspace.undo();
        var undone = retained("# undone");
        put("a.ttl", "# new");

        assertThat(undone.text()).isEqualTo("# undone");
        assertThat(retained("# undone")).isNull();
        assertThat(retained("# old").text()).isEqualTo("# old");
    }

    @Test
    void retainedConstraintsFile_historyAtItsLimit_holdsEveryRevisionTheChangelogNames() {
        var config = new GraphCompressionConfig();
        var original = GraphCompressionConfig.getMaxVersions();
        try {
            config.setMaxVersions(4);
            workspace = new Workspace(WORKSPACE);
            for (int i = 0; i < 10; i++) {
                put("a.ttl", "# " + i);
            }
            commit(files -> files.remove(ID));
            workspace.undo();
            workspace.undo();

            var named =
                    workspace.getChangeHistory().stream()
                            .flatMap(entry -> entry.deltas().stream())
                            .flatMap(delta -> delta.values().stream())
                            .map(ValueChange::file)
                            .flatMap(
                                    file ->
                                            Stream.of(file.revisionBefore(), file.revisionAfter())
                                                    .filter(Objects::nonNull))
                            .toList();

            assertThat(named)
                    .hasSizeGreaterThan(4)
                    .allSatisfy(revision -> assertThat(retainedRevision(revision)).isNotNull());
            assertThat(retained("# 0")).isNull();
        } finally {
            config.setMaxVersions(original);
        }
    }

    private ConstraintsFile retained(String text) {
        return retainedRevision(new ConstraintsFile(ID, "a.ttl", text).getRevision());
    }

    private ConstraintsFile retainedRevision(String revision) {
        try (var transaction = workspace.begin(ReadWrite.READ)) {
            return transaction.retainedConstraintsFile(ID, revision);
        }
    }

    private void commit(Consumer<Map<UUID, ConstraintsFile>> change) {
        try (var transaction = workspace.begin(ReadWrite.WRITE)) {
            change.accept(transaction.constraintsFiles());
            transaction.commit("changed the files");
        }
    }

    private List<ValueChange> valuesOfNewestChange() {
        var entry = newestChange();
        assertThat(entry.affectedSchemaNames()).isEmpty();
        return entry.deltas().stream()
                .filter(delta -> delta.contextName().equals("shacl"))
                .findFirst()
                .orElseThrow()
                .values();
    }

    @Test
    void constraintsGraph_sameRevision_isParsedOnce() {
        put("a.ttl", "<urn:s> <urn:p> <urn:old> .");
        var old = graph();
        var again = graph();
        put("a.ttl", "<urn:s> <urn:p> <urn:new> .");
        var changed = graph();
        put("a.ttl", "not turtle");

        assertThat(again).isSameAs(old);
        assertThat(changed).isNotSameAs(old);
        assertThat(changed.contains(triple("urn:s urn:p urn:new"))).isTrue();
        assertThat(graph()).isNull();
    }

    private Graph graph() {
        try (var transaction = workspace.begin(ReadWrite.READ)) {
            return transaction.constraintsGraph(transaction.constraintsFiles().get(ID));
        }
    }

    private void put(String name, String text) {
        commit(files -> files.put(ID, new ConstraintsFile(ID, name, text)));
    }

    private String text() {
        try (var transaction = workspace.begin(ReadWrite.READ)) {
            return transaction.constraintsFiles().get(ID).text();
        }
    }

    private WorkspaceChangeLogEntry newestChange() {
        return WorkspaceFixtures.newestChange(workspace);
    }
}
