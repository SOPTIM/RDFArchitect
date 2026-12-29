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

package org.rdfarchitect.rdf.graph.wrapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.rdfarchitect.rdf.TestRDFUtils.triple;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.sparql.graph.GraphFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Compares a graph with plain copies of its versions while it moves through its history. */
class RDFGraphDeltaHistoryTest {

    private static final int STEPS = 200;
    private static final int RETAINED_VERSIONS = 12;

    private record State(Set<Triple> triples, Map<String, String> prefixes) {}

    private final List<State> versions = new ArrayList<>();
    private int position;

    private WorkspaceTransactionContext txnContext;
    private RDFGraphDelta graph;

    @BeforeEach
    void setUp() {
        txnContext = new WorkspaceTransactionContext("workspace");
        graph = new RDFGraphDelta(GraphFactory.createDefaultGraph(), txnContext);
        txnContext.begin(ReadWrite.WRITE);
        versions.add(state());
    }

    @AfterEach
    void tearDown() {
        while (txnContext.isInTransaction()) {
            txnContext.end();
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4, 5})
    void randomHistory_everyStep_leavesTheRecordedState(long seed) {
        var random = new Random(seed);
        for (int step = 0; step < STEPS; step++) {
            switch (random.nextInt(10)) {
                case 0, 1, 2 -> {
                    edit(random);
                    commit();
                }
                case 3 -> {
                    edit(random);
                    graph.abort();
                }
                case 4 -> {
                    edit(random);
                    foldIntoCurrentVersion();
                }
                case 5 -> {
                    var versionsBack = random.nextInt(position + 1);
                    graph.capture(versionsBack).reinstate();
                    assertThat(state()).isEqualTo(versions.get(position - versionsBack));
                    commit();
                }
                case 6, 7 -> undo();
                default -> redo();
            }

            assertStandsOnRecordedState("seed %d, step %d".formatted(seed, step));
            var plainCopy = graph.getLastDelta().releasePlainCopy();
            assertStandsOnRecordedState("seed %d, step %d, without copy".formatted(seed, step));
            if (random.nextInt(8) > 0) {
                graph.getLastDelta().setPlainCopy(plainCopy);
            }
        }
    }

    @Test
    void commit_afterThePlainCopyWasLost_makesANewOne() {
        for (int i = 0; i < 4; i++) {
            graph.add(triple("s p o" + i));
            graph.commit();
        }
        assertThat(graph.getLastDelta().releasePlainCopy()).isNotNull();

        graph.delete(triple("s p o0"));
        graph.commit();

        assertThat(graph.getLastDelta().releasePlainCopy().find().toList())
                .containsExactlyInAnyOrder(triple("s p o1"), triple("s p o2"), triple("s p o3"));
    }

    @Test
    void commit_noMemoryToMoveThePlainCopy_keepsTheChangeAndDropsTheCopy() {
        graph.add(triple("s p o1"));
        graph.commit();
        graph.add(triple("s p o2"));
        var fullCopy = mock(Graph.class);
        doThrow(new OutOfMemoryError()).when(fullCopy).add(any(Triple.class));
        graph.getLastDelta().setPlainCopy(fullCopy);

        assertThatNoException().isThrownBy(graph::commit);

        assertThat(graph.getLastDelta().releasePlainCopy()).isNull();
        assertThat(graph.find().toList())
                .containsExactlyInAnyOrder(triple("s p o1"), triple("s p o2"));
    }

    private void assertStandsOnRecordedState(String description) {
        var recorded = versions.get(position);
        assertThat(state()).as(description).isEqualTo(recorded);
        assertThat(graph.size()).as(description).isEqualTo(recorded.triples().size());
    }

    private void edit(Random random) {
        for (int i = random.nextInt(6); i >= 0; i--) {
            var triple = triple("s%d p o%d".formatted(random.nextInt(4), random.nextInt(4)));
            if (random.nextBoolean()) {
                graph.add(triple);
            } else {
                graph.delete(triple);
            }
        }
        var prefix = "p" + random.nextInt(3);
        switch (random.nextInt(6)) {
            case 0 -> graph.getPrefixMapping().removeNsPrefix(prefix);
            case 1, 2 -> graph.getPrefixMapping().setNsPrefix(prefix, "ns" + random.nextInt(3));
            default -> {
                // Most changes leave the prefixes alone.
            }
        }
    }

    private void commit() {
        if (!graph.hasChanges()) {
            return;
        }
        var state = state();
        graph.commit();
        graph.discardRedoHistory();
        versions.subList(position + 1, versions.size()).clear();
        versions.add(state);
        position++;
        if (versions.size() > RETAINED_VERSIONS) {
            graph.discardOldestVersion();
            versions.removeFirst();
            position--;
        }
    }

    private void foldIntoCurrentVersion() {
        if (!graph.hasChanges()) {
            return;
        }
        var state = state();
        graph.commit();
        graph.discardRedoHistory();
        graph.foldLastVersionIntoPrevious();
        versions.subList(position, versions.size()).clear();
        versions.add(state);
    }

    private void undo() {
        if (position > 0) {
            var undone = graph.getLastDelta();
            graph.undo();
            assertThat(undone.releasePlainCopy()).as("copy of an undone version").isNull();
            position--;
        }
    }

    private void redo() {
        if (position < versions.size() - 1) {
            graph.redo();
            position++;
        }
    }

    private State state() {
        return new State(
                Set.copyOf(graph.find().toList()),
                Map.copyOf(graph.getPrefixMapping().getNsPrefixMap()));
    }
}
