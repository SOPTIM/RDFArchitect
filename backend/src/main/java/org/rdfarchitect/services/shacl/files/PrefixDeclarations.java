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

package org.rdfarchitect.services.shacl.files;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.shacl.vocabulary.SHACL;
import org.apache.jena.sparql.graph.GraphFactory;
import org.rdfarchitect.database.ConstraintsFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The SPARQL prefix declarations ({@code sh:declare}) of the constraints files of a workspace. A
 * SPARQL-based constraint names the node holding its prefixes with {@code sh:prefixes}, and that
 * node may be declared in another file. Only declarations on a named node are shared.
 */
final class PrefixDeclarations {

    private record Key(Node node, String prefix) {}

    /** A prefix declared on a node, with the three triples that declare it. */
    private record Declaration(
            ConstraintsFile file, Key key, String namespace, List<Triple> triples) {

        boolean conflictsWith(Declaration other) {
            return !file.getId().equals(other.file.getId())
                    && key.equals(other.key)
                    && !namespace.equals(other.namespace);
        }
    }

    /**
     * A prefix that a file and another file give different namespaces.
     *
     * @param node the node the prefix is declared on
     * @param namespace the namespace the file gives it
     * @param otherNamespace the namespace the other file gives it
     */
    record Conflict(
            Node node,
            String prefix,
            String namespace,
            ConstraintsFile otherFile,
            String otherNamespace) {}

    private final List<Declaration> declarations;

    /** The prefixes two files give different namespaces, which no file borrows. */
    private final Set<Key> contested;

    private PrefixDeclarations(List<Declaration> declarations) {
        this.declarations = declarations;
        this.contested =
                declarations.stream()
                        .filter(own -> declarations.stream().anyMatch(own::conflictsWith))
                        .map(Declaration::key)
                        .collect(Collectors.toSet());
    }

    /**
     * Reads the declarations of the files that parse.
     *
     * @param files the files of the workspace
     * @param graphs the graph of each file that parses, by file id
     * @return the declarations
     */
    static PrefixDeclarations of(Collection<ConstraintsFile> files, Map<UUID, Graph> graphs) {
        var declarations = new ArrayList<Declaration>();
        for (var file : files) {
            var graph = graphs.get(file.getId());
            if (graph != null) {
                graph.find(Node.ANY, SHACL.declare, Node.ANY)
                        .filterKeep(declare -> declare.getSubject().isURI())
                        .forEachRemaining(declare -> read(file, graph, declare, declarations));
            }
        }
        return new PrefixDeclarations(List.copyOf(declarations));
    }

    private static void read(
            ConstraintsFile file, Graph graph, Triple declare, List<Declaration> declarations) {
        var node = declare.getObject();
        for (var prefix : graph.find(node, SHACL.prefix, Node.ANY).toList()) {
            for (var namespace : graph.find(node, SHACL.namespace, Node.ANY).toList()) {
                var namespaceNode = namespace.getObject();
                if (prefix.getObject().isLiteral() && !namespaceNode.isBlank()) {
                    declarations.add(
                            new Declaration(
                                    file,
                                    new Key(
                                            declare.getSubject(),
                                            prefix.getObject().getLiteralLexicalForm()),
                                    namespaceNode.isURI()
                                            ? namespaceNode.getURI()
                                            : namespaceNode.getLiteralLexicalForm(),
                                    List.of(declare, prefix, namespace)));
                }
            }
        }
    }

    /**
     * Returns the declarations of the other files, except for prefixes two files give different
     * namespaces.
     *
     * @param file the file that borrows them
     * @return a new graph with the triples of the declarations
     */
    Graph borrowedBy(ConstraintsFile file) {
        var borrowed = GraphFactory.createDefaultGraph();
        declarations.stream()
                .filter(declaration -> !declaration.file().getId().equals(file.getId()))
                .filter(declaration -> !contested.contains(declaration.key()))
                .flatMap(declaration -> declaration.triples().stream())
                .forEach(borrowed::add);
        return borrowed;
    }

    /**
     * Returns the prefixes a file gives other namespaces than other files do.
     *
     * @param file the file
     * @return one conflict per declaration of the file and other file that declares it differently
     */
    List<Conflict> conflictsOf(ConstraintsFile file) {
        return declarations.stream()
                .filter(own -> own.file().getId().equals(file.getId()))
                .flatMap(
                        own ->
                                declarations.stream()
                                        .filter(own::conflictsWith)
                                        .map(
                                                other ->
                                                        new Conflict(
                                                                own.key().node(),
                                                                own.key().prefix(),
                                                                own.namespace(),
                                                                other.file(),
                                                                other.namespace())))
                .distinct()
                .toList();
    }
}
