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
import org.rdfarchitect.api.dto.AvailableNamespaceDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AvailableNamespacesService implements ListAvailableNamespacesUseCase {

    private final DatabasePort databasePort;
    private final SchemaConfig schemaConfig;

    @Override
    public List<AvailableNamespaceDTO> listAvailableNamespaces(String workspaceName) {
        var namespaces = new TreeMap<String, String>();
        usedIris(workspaceName).stream()
                .map(AvailableNamespacesService::namespaceOf)
                .flatMap(Optional::stream)
                .forEach(namespace -> namespaces.put(namespace, null));
        schemaConfig
                .getNamespaces()
                .forEach((prefix, namespace) -> namespaces.put(namespace, prefix));

        return namespaces.entrySet().stream()
                .map(entry -> new AvailableNamespaceDTO(entry.getKey(), entry.getValue()))
                .toList();
    }

    /** Collects the distinct IRIs first, because splitting an IRI parses it. */
    private Set<String> usedIris(String workspaceName) {
        var iris = new HashSet<String>();
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (var schemaName : transaction.schemaNames()) {
                iris.addAll(irisOf(transaction.graph(schemaName).getRdfGraph()));
            }
        }
        return iris;
    }

    /** Skips the uuid statements the editor adds to identify resources. */
    private static Set<String> irisOf(Graph graph) {
        return graph
                .find()
                .filterDrop(triple -> triple.getPredicate().equals(RDFA.uuid.asNode()))
                .toList()
                .stream()
                .flatMap(
                        triple ->
                                Stream.of(
                                        triple.getSubject(),
                                        triple.getPredicate(),
                                        triple.getObject()))
                .filter(Node::isURI)
                .map(Node::getURI)
                .collect(toSet());
    }

    /**
     * Returns the namespace of an IRI as the editor splits it. Skips IRIs that are not valid and
     * namespaces that do not end with {@code #} or {@code /}, because the workspace cannot define a
     * prefix for them.
     */
    private static Optional<String> namespaceOf(String iri) {
        try {
            var namespace = new URI(iri).getPrefix();
            return namespace.endsWith("#") || namespace.endsWith("/")
                    ? Optional.of(namespace)
                    : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
