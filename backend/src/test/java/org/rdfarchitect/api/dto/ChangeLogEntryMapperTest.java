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

package org.rdfarchitect.api.dto;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.models.changelog.CapturedState;
import org.rdfarchitect.models.changelog.ChangeLogParticipant;
import org.rdfarchitect.models.changelog.ContextDelta;
import org.rdfarchitect.models.changelog.FileChange;
import org.rdfarchitect.models.changelog.ParticipantId;
import org.rdfarchitect.models.changelog.ParticipantVersion;
import org.rdfarchitect.models.changelog.ValueChange;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.rdf.graph.DeltaCompressible;

import java.lang.ref.Reference;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

class ChangeLogEntryMapperTest {

    private final ChangeLogEntryMapper changeLogEntryMapper =
            Mappers.getMapper(ChangeLogEntryMapper.class);

    private static final LocalDateTime TIMESTAMP = LocalDateTime.now();
    private static final UUID CHANGE_ID = UUID.randomUUID();
    private static final String MESSAGE = "test message";
    private static final String GRAPH_URI = "http://example.org/a";
    private static final String SUB = "sub";
    private static final String PRED = "pred";
    private static final String OBJ1 = "obj1";
    private static final String DELETED = "deleted";
    private static final String ADDED = "added";

    private static WorkspaceChangeLogEntry changeLogEntry;

    /**
     * An entry holds the triples of its delta only weakly, as the live graph is what keeps them;
     * here this is that graph, or a collection between setup and test would leave nothing to map.
     */
    private static DeltaCompressible delta;

    @BeforeAll
    static void beforeAll() {
        var baseGraph = GraphFactory.createDefaultGraph();
        baseGraph.add(
                Triple.create(
                        NodeFactory.createURI(SUB),
                        NodeFactory.createURI(PRED),
                        NodeFactory.createURI(OBJ1)));
        baseGraph.add(
                Triple.create(
                        NodeFactory.createURI(SUB),
                        NodeFactory.createURI(PRED),
                        NodeFactory.createURI(DELETED)));
        delta = new DeltaCompressible(baseGraph);
        delta.add(
                Triple.create(
                        NodeFactory.createURI(SUB),
                        NodeFactory.createURI(PRED),
                        NodeFactory.createURI(ADDED)));
        delta.delete(
                Triple.create(
                        NodeFactory.createURI(SUB),
                        NodeFactory.createURI(PRED),
                        NodeFactory.createURI(DELETED)));

        var contextDeltas =
                List.of(
                        ContextDelta.ofTriples(
                                ParticipantId.ofGraph(ParticipantId.Kind.RDF, GRAPH_URI),
                                null,
                                delta.getAdditions(),
                                delta.getDeletions()));
        var participant =
                ParticipantVersion.of(
                        ParticipantId.ofGraph(ParticipantId.Kind.RDF, GRAPH_URI),
                        new UnsteppableParticipant(),
                        UUID.randomUUID());
        changeLogEntry =
                new WorkspaceChangeLogEntry(
                        CHANGE_ID, TIMESTAMP, MESSAGE, List.of(participant), contextDeltas, false);
    }

    /** Stands in for a participant where only what the entry says about it is under test. */
    private record UnsteppableParticipant() implements ChangeLogParticipant {

        @Override
        public CapturedState capture(int versionsBack) {
            return () -> {};
        }

        @Override
        public void undo() {}

        @Override
        public void redo() {}

        @Override
        public void discardOldestVersion() {}

        @Override
        public void discardRedoHistory() {}

        @Override
        public boolean foldLastVersionIntoPrevious() {
            return true;
        }
    }

    @Test
    void toDTO_changeLogEntry() {
        var dto = changeLogEntryMapper.toDTO(changeLogEntry);

        assertThat(dto.getContextDeltas()).hasSize(1);
        var contextDelta = dto.getContextDeltas().getFirst();
        var addition = assertDoesNotThrow(() -> contextDelta.getAdditions().getFirst());
        var deletion = assertDoesNotThrow(() -> contextDelta.getDeletions().getFirst());

        assertAll(
                () -> assertThat(dto.getChangeId()).isEqualTo(CHANGE_ID.toString()),
                () -> assertThat(LocalDateTime.parse(dto.getTimestamp())).isEqualTo(TIMESTAMP),
                () -> assertThat(dto.getMessage()).isEqualTo(MESSAGE),
                () -> assertThat(contextDelta.getContextName()).isEqualTo("rdf"),
                () -> assertThat(contextDelta.getAdditions()).hasSize(1),
                () -> assertThat(addition.getSubject()).isEqualTo(SUB),
                () -> assertThat(addition.getPredicate()).isEqualTo(PRED),
                () -> assertThat(addition.getObject()).isEqualTo(ADDED),
                () -> assertThat(contextDelta.getDeletions()).hasSize(1),
                () -> assertThat(deletion.getSubject()).isEqualTo(SUB),
                () -> assertThat(deletion.getPredicate()).isEqualTo(PRED),
                () -> assertThat(deletion.getObject()).isEqualTo(DELETED),
                () -> assertThat(dto.getAffectedKinds()).containsExactly("rdf"),
                () -> assertThat(dto.getAffectedSchemaNames()).containsExactly(GRAPH_URI),
                () -> assertThat(dto.getRestorableSchemaNames()).containsExactly(GRAPH_URI));
    }

    @Test
    void toDTO_theDeltasOfOneParticipantAreShownAsOneContext() {
        var layout = ParticipantId.ofGraph(ParticipantId.Kind.DL, GRAPH_URI);
        var owner = new UnsteppableParticipant();
        var movedThere = triple("there");
        var movedOn = triple("on");
        var firstAdditions = graphOf(movedThere);
        var firstDeletions = graphOf(triple("before"));
        var secondAdditions = graphOf(movedOn);
        var secondDeletions = graphOf(movedThere);
        var entry =
                new WorkspaceChangeLogEntry(
                        UUID.randomUUID(),
                        TIMESTAMP,
                        "renamed a class",
                        List.of(ParticipantVersion.of(layout, owner, UUID.randomUUID())),
                        List.of(
                                ContextDelta.ofTriples(
                                        layout, owner, firstAdditions, firstDeletions),
                                ContextDelta.ofTriples(
                                        layout, owner, secondAdditions, secondDeletions)),
                        false);

        var dto = changeLogEntryMapper.toDTO(entry);

        assertThat(dto.getContextDeltas()).hasSize(1);
        var contextDelta = dto.getContextDeltas().getFirst();
        assertAll(
                () -> assertThat(contextDelta.getContextName()).isEqualTo("dl"),
                () ->
                        assertThat(contextDelta.getAdditions())
                                .extracting(TripleDTO::getObject)
                                .containsExactly("on"),
                () ->
                        assertThat(contextDelta.getDeletions())
                                .extracting(TripleDTO::getObject)
                                .containsExactly("before"));
        Reference.reachabilityFence(
                List.of(firstAdditions, firstDeletions, secondAdditions, secondDeletions));
    }

    @Test
    void mapTriples_derivedDomain_isLeftOut() {
        var graph = graphOf(triple(ADDED));
        var subject = NodeFactory.createURI(SUB);
        var domain = NodeFactory.createURI(OBJ1);
        graph.add(subject, RDFS.domain.asNode(), domain);
        graph.add(subject, RDFA.derivedDomain.asNode(), domain);

        assertThat(changeLogEntryMapper.mapTriples(graph))
                .extracting(TripleDTO::getPredicate)
                .containsExactly(PRED);
    }

    private static Triple triple(String object) {
        return Triple.create(
                NodeFactory.createURI(SUB),
                NodeFactory.createURI(PRED),
                NodeFactory.createURI(object));
    }

    private static Graph graphOf(Triple triple) {
        var graph = GraphFactory.createDefaultGraph();
        graph.add(triple);
        return graph;
    }

    @Test
    void toDTO_aDeltaOfValuesCarriesThemInsteadOfTriples() {
        var entry =
                new WorkspaceChangeLogEntry(
                        UUID.randomUUID(),
                        TIMESTAMP,
                        "changed the namespace prefixes",
                        List.of(
                                ParticipantVersion.of(
                                        ParticipantId.ofWorkspace(ParticipantId.Kind.PREFIXES),
                                        new UnsteppableParticipant(),
                                        UUID.randomUUID())),
                        List.of(
                                ContextDelta.ofValues(
                                        ParticipantId.ofWorkspace(ParticipantId.Kind.PREFIXES),
                                        null,
                                        List.of(
                                                new ValueChange(
                                                        "ex", null, "http://example.org/")))),
                        false);

        var dto = changeLogEntryMapper.toDTO(entry);

        var contextDelta = dto.getContextDeltas().getFirst();
        var value = contextDelta.getValues().getFirst();
        assertAll(
                () -> assertThat(contextDelta.getContextName()).isEqualTo("prefixes"),
                () -> assertThat(contextDelta.getAdditions()).isNull(),
                () -> assertThat(contextDelta.getDeletions()).isNull(),
                () -> assertThat(contextDelta.getValues()).hasSize(1),
                () -> assertThat(value.getKey()).isEqualTo("ex"),
                () -> assertThat(value.getBefore()).isNull(),
                () -> assertThat(value.getAfter()).isEqualTo("http://example.org/"));
    }

    @Test
    void toDTO_fileChangedAndRenamedInOneEntry_isOneChangeFromFirstToLast() {
        var files = ParticipantId.ofWorkspace(ParticipantId.Kind.SHACL);
        var owner = new UnsteppableParticipant();
        var id = UUID.randomUUID();
        var changed =
                new ValueChange(
                        "a.ttl", "a @ 1", "a @ 2", new FileChange(id, "a.ttl", "1", "a.ttl", "2"));
        var renamed =
                new ValueChange(
                        "b.ttl", "a @ 2", "b @ 2", new FileChange(id, "a.ttl", "2", "b.ttl", "2"));
        var entry =
                new WorkspaceChangeLogEntry(
                        UUID.randomUUID(),
                        TIMESTAMP,
                        "changed two things",
                        List.of(ParticipantVersion.of(files, owner, UUID.randomUUID())),
                        List.of(
                                ContextDelta.ofValues(files, owner, List.of(changed)),
                                ContextDelta.ofValues(files, owner, List.of(renamed))),
                        false);

        var dto = changeLogEntryMapper.toDTO(entry);

        assertThat(dto.getContextDeltas().getFirst().getValues())
                .containsExactly(
                        new ValueChangeDTO(
                                "b.ttl",
                                "a @ 1",
                                "b @ 2",
                                new FileChangeDTO(id, "a.ttl", "1", "b.ttl", "2")));
    }

    @Test
    void toDTO_whatBecameOfAGraphIsShownThereButNotRestorableThere() {
        var createdGraph =
                new ParticipantVersion(
                        ParticipantId.ofWorkspace(ParticipantId.Kind.GRAPHS),
                        new UnsteppableParticipant(),
                        UUID.randomUUID(),
                        List.of(GRAPH_URI),
                        List.of(GRAPH_URI));
        var entry =
                new WorkspaceChangeLogEntry(
                        UUID.randomUUID(),
                        TIMESTAMP,
                        "created a graph",
                        List.of(createdGraph),
                        List.of(),
                        false);

        var dto = changeLogEntryMapper.toDTO(entry);

        assertAll(
                () -> assertThat(dto.getAffectedSchemaNames()).containsExactly(GRAPH_URI),
                () -> assertThat(dto.getRestorableSchemaNames()).isEmpty());
    }
}
