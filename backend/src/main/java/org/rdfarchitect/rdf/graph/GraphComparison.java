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
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.graph.GraphFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tells whether two graphs are the same except for the ids of their blank nodes, in limited time.
 * {@link Graph#isIsomorphicWith} tries out all assignments of blank nodes that look alike, which
 * can take forever already for a few dozen of them.
 */
@UtilityClass
public class GraphComparison {

    public enum Result {
        SAME,
        DIFFERENT,
        /** The graphs have too many blank nodes that look alike. */
        UNDECIDED
    }

    /** Trying out all assignments of this many blank nodes takes milliseconds. */
    private static final int MAX_AMBIGUOUS_NODES = 12;

    private static final long MAX_VISITED_TRIPLES = 50_000_000;

    private static final Node TERM_SUBJECT = termPart("subject");
    private static final Node TERM_PREDICATE = termPart("predicate");
    private static final Node TERM_OBJECT = termPart("object");

    /** Compares the graphs by their triples. Prefixes do not count. */
    public static Result compare(Graph first, Graph second) {
        if (first.size() != second.size()) {
            return Result.DIFFERENT;
        }
        var firstBlank = triplesWithBlankNodes(first);
        var secondBlank = triplesWithBlankNodes(second);
        if (firstBlank.size() != secondBlank.size()
                || !first.stream()
                        .filter(triple -> !hasBlankNode(triple))
                        .allMatch(second::contains)) {
            return Result.DIFFERENT;
        }
        if (firstBlank.isEmpty()) {
            return Result.SAME;
        }
        var firstExpanded = expandTripleTerms(firstBlank);
        var secondExpanded = expandTripleTerms(secondBlank);
        return firstExpanded.size() == secondExpanded.size()
                ? compareBlankNodes(firstExpanded, secondExpanded)
                : Result.DIFFERENT;
    }

    /**
     * Replaces each triple term by a blank node with the parts of the term as its properties, so
     * that blank nodes inside of terms are compared like all others.
     */
    private static List<Triple> expandTripleTerms(List<Triple> triples) {
        var expanded = new ArrayList<Triple>();
        var terms = new HashMap<Node, Node>();
        for (var triple : triples) {
            expanded.add(
                    Triple.create(
                            triple.getSubject(),
                            triple.getPredicate(),
                            expand(triple.getObject(), terms, expanded)));
        }
        return expanded;
    }

    private static Node expand(Node node, Map<Node, Node> terms, List<Triple> expanded) {
        if (!node.isTripleTerm()) {
            return node;
        }
        var known = terms.get(node);
        if (known != null) {
            return known;
        }
        var replacement = NodeFactory.createBlankNode();
        terms.put(node, replacement);
        var term = node.getTriple();
        expanded.add(Triple.create(replacement, TERM_SUBJECT, term.getSubject()));
        expanded.add(Triple.create(replacement, TERM_PREDICATE, term.getPredicate()));
        expanded.add(
                Triple.create(replacement, TERM_OBJECT, expand(term.getObject(), terms, expanded)));
        return replacement;
    }

    /**
     * Describes each blank node by its surroundings, one step further in each round, until the
     * descriptions tell no more nodes apart.
     */
    private static Result compareBlankNodes(List<Triple> first, List<Triple> second) {
        var firstColors = initialColors(first);
        var secondColors = initialColors(second);
        var distinct = 0;
        var visited = 0L;
        while (true) {
            if (!countByColor(firstColors).equals(countByColor(secondColors))) {
                return Result.DIFFERENT;
            }
            var found = new HashSet<>(firstColors.values()).size();
            if (found == distinct || found == firstColors.size()) {
                break;
            }
            distinct = found;
            visited += first.size();
            if (visited > MAX_VISITED_TRIPLES) {
                return Result.UNDECIDED;
            }
            firstColors = refine(first, firstColors);
            secondColors = refine(second, secondColors);
        }
        var ambiguous =
                countByColor(firstColors).values().stream()
                        .filter(count -> count > 1)
                        .mapToLong(Long::longValue)
                        .sum();
        if (ambiguous == 0) {
            return hasSameTriples(first, firstColors, second, secondColors)
                    ? Result.SAME
                    : Result.DIFFERENT;
        }
        if (ambiguous > MAX_AMBIGUOUS_NODES) {
            return Result.UNDECIDED;
        }
        return graphOf(first).isIsomorphicWith(graphOf(second)) ? Result.SAME : Result.DIFFERENT;
    }

    private static Map<Node, Long> initialColors(List<Triple> triples) {
        var colors = new HashMap<Node, Long>();
        for (var triple : triples) {
            if (triple.getSubject().isBlank()) {
                colors.put(triple.getSubject(), 1L);
            }
            if (triple.getObject().isBlank()) {
                colors.put(triple.getObject(), 1L);
            }
        }
        return colors;
    }

    private static Map<Node, Long> refine(List<Triple> triples, Map<Node, Long> colors) {
        var refined = new HashMap<Node, Long>();
        colors.forEach((node, color) -> refined.put(node, mix(color)));
        for (var triple : triples) {
            var subject = triple.getSubject();
            var object = triple.getObject();
            var predicate = mix(triple.getPredicate().hashCode());
            if (subject.isBlank()) {
                refined.merge(subject, mix(predicate + colorOf(object, colors)), Long::sum);
            }
            if (object.isBlank()) {
                refined.merge(object, mix(~predicate + colorOf(subject, colors)), Long::sum);
            }
        }
        return refined;
    }

    private static long colorOf(Node node, Map<Node, Long> colors) {
        return node.isBlank() ? mix(colors.get(node)) : mix(~(long) node.hashCode());
    }

    /** Spreads the bits, so that sums of different values practically never match. */
    private static long mix(long value) {
        var mixed = (value + 0x9e3779b97f4a7c15L) * 0xbf58476d1ce4e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }

    private static Map<Long, Long> countByColor(Map<Node, Long> colors) {
        return colors.values().stream()
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    private static boolean hasSameTriples(
            List<Triple> first,
            Map<Node, Long> firstColors,
            List<Triple> second,
            Map<Node, Long> secondColors) {
        var nodes = new HashMap<Long, Node>();
        secondColors.forEach((node, color) -> nodes.put(color, node));
        var expected = new HashSet<>(second);
        return first.stream()
                .map(
                        triple ->
                                Triple.create(
                                        counterpart(triple.getSubject(), firstColors, nodes),
                                        triple.getPredicate(),
                                        counterpart(triple.getObject(), firstColors, nodes)))
                .allMatch(expected::contains);
    }

    private static Node counterpart(Node node, Map<Node, Long> colors, Map<Long, Node> nodes) {
        return node.isBlank() ? nodes.get(colors.get(node)) : node;
    }

    private static List<Triple> triplesWithBlankNodes(Graph graph) {
        return graph.stream().filter(GraphComparison::hasBlankNode).toList();
    }

    private static boolean hasBlankNode(Triple triple) {
        return triple.getSubject().isBlank()
                || triple.getObject().isBlank()
                || triple.getObject().isTripleTerm();
    }

    private static Node termPart(String name) {
        return NodeFactory.createURI("urn:rdfarchitect:triple-term:" + name);
    }

    private static Graph graphOf(List<Triple> triples) {
        var graph = GraphFactory.createDefaultGraph();
        triples.forEach(graph::add);
        return graph;
    }
}
