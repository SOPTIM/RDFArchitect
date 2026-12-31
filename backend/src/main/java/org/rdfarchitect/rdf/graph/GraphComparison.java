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

package org.rdfarchitect.rdf.graph;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tells whether two graphs are the same except for the ids of their blank nodes. */
@UtilityClass
public class GraphComparison {

    public enum Result {
        SAME,
        DIFFERENT,
        /** The graphs have the same values, but too many blank nodes to compare their links. */
        UNDECIDED
    }

    /** {@link Graph#isIsomorphicWith} can take forever for a few dozen blank nodes. */
    private static final int MAX_BLANK_NODES = 12;

    /** Compares the graphs by their triples. Prefixes do not count. */
    public static Result compare(Graph first, Graph second) {
        if (!triplesWithoutIds(first).equals(triplesWithoutIds(second))) {
            return Result.DIFFERENT;
        }
        var blankNodes =
                first.stream()
                        .flatMap(triple -> Stream.of(triple.getSubject(), triple.getObject()))
                        .filter(Node::isBlank)
                        .distinct()
                        .count();
        if (blankNodes > MAX_BLANK_NODES) {
            return Result.UNDECIDED;
        }
        return blankNodes == 0 || first.isIsomorphicWith(second) ? Result.SAME : Result.DIFFERENT;
    }

    /** Counts the triples, with all blank nodes replaced by the same node. */
    private static Map<Triple, Long> triplesWithoutIds(Graph graph) {
        return graph.stream()
                .map(
                        triple ->
                                Triple.create(
                                        withoutId(triple.getSubject()),
                                        triple.getPredicate(),
                                        withoutId(triple.getObject())))
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    private static Node withoutId(Node node) {
        return node.isBlank() ? Node.ANY : node;
    }
}
