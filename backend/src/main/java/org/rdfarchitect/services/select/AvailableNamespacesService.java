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

package org.rdfarchitect.services.select;

import static java.util.stream.Collectors.toSet;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.util.SplitIRI;
import org.rdfarchitect.api.dto.workspace.AvailableNamespaceDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AvailableNamespacesService implements ListAvailableNamespacesUseCase {

    private final DatabasePort databasePort;
    private final SchemaConfig schemaConfig;

    @Override
    public List<AvailableNamespaceDTO> listAvailableNamespaces(
            String workspaceName, String schemaName) {
        var usedIris = usedIris(workspaceName, schemaName);
        var predicateNamespaces =
                namespaces(usedIris.predicates(), AvailableNamespacesService::predicateNamespaceOf);
        var resourceNamespaces =
                namespaces(usedIris.resources(), AvailableNamespacesService::resourceNamespaceOf);

        var configuredPrefixes = new TreeMap<String, String>();
        Stream.concat(predicateNamespaces.stream(), resourceNamespaces.stream())
                .forEach(namespace -> configuredPrefixes.put(namespace, null));
        schemaConfig
                .getNamespaces()
                .forEach((prefix, namespace) -> configuredPrefixes.put(namespace, prefix));

        var workspacePrefixes = databasePort.getPrefixMapping(workspaceName);

        return configuredPrefixes.entrySet().stream()
                .map(
                        entry ->
                                new AvailableNamespaceDTO(
                                        entry.getKey(),
                                        entry.getValue(),
                                        predicateNamespaces.contains(entry.getKey()),
                                        resourceNamespaces.contains(entry.getKey()),
                                        predicateNamespaces.contains(entry.getKey())
                                                && generatesRdfXmlPrefix(
                                                        entry.getKey(), workspacePrefixes)))
                .toList();
    }

    private record UsedIris(Set<String> predicates, Set<String> resources) {}

    /** Collects the distinct IRIs first, because splitting an IRI parses it. */
    private UsedIris usedIris(String workspaceName, String schemaName) {
        var usedIris = new UsedIris(new HashSet<>(), new HashSet<>());
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (var name : schemaNames(transaction, schemaName)) {
                collectIris(transaction.graph(name).getRdfGraph(), usedIris);
            }
        }
        return usedIris;
    }

    private static List<String> schemaNames(WorkspaceTransaction transaction, String schemaName) {
        return schemaName == null ? transaction.schemaNames() : List.of(schemaName);
    }

    /** Skips the uuid statements the editor adds to identify resources. */
    private static void collectIris(Graph graph, UsedIris usedIris) {
        graph.find()
                .filterDrop(triple -> triple.getPredicate().equals(RDFA.uuid.asNode()))
                .forEachRemaining(
                        triple -> {
                            usedIris.predicates().add(triple.getPredicate().getURI());
                            Stream.of(triple.getSubject(), triple.getObject())
                                    .filter(Node::isURI)
                                    .map(Node::getURI)
                                    .forEach(usedIris.resources()::add);
                        });
    }

    private static Set<String> namespaces(
            Set<String> iris, Function<String, Optional<String>> namespaceOf) {
        return iris.stream().map(namespaceOf).flatMap(Optional::stream).collect(toSet());
    }

    /**
     * Returns the namespace of a predicate as the RDF/XML writer splits it. The writer generates a
     * prefix ({@code j.0}, ...) for exactly this namespace if the workspace defines none.
     */
    private static Optional<String> predicateNamespaceOf(String iri) {
        return definable(SplitIRI.namespaceXML(iri));
    }

    /**
     * Returns whether the RDF/XML writer generates a prefix for a predicate namespace. The writer
     * declares rdf, rdfs, dc and owl itself. {@link PrefixMapping#Standard} also holds xsd, which
     * schemas do not use for predicates.
     */
    private static boolean generatesRdfXmlPrefix(
            String namespace, PrefixMapping workspacePrefixes) {
        return PrefixMapping.Standard.getNsURIPrefix(namespace) == null
                && workspacePrefixes.getNsURIPrefix(namespace) == null;
    }

    /** Returns the namespace of a subject or object as the editor splits it. */
    private static Optional<String> resourceNamespaceOf(String iri) {
        try {
            return definable(new URI(iri).getPrefix());
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    /**
     * Skips namespaces that do not end with {@code #} or {@code /}, because the workspace cannot
     * define a prefix for them.
     */
    private static Optional<String> definable(String namespace) {
        return namespace.endsWith("#") || namespace.endsWith("/")
                ? Optional.of(namespace)
                : Optional.empty();
    }
}
