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

import de.soptim.opencgmes.cimvocabcheck.core.CgmesSchemaLoader;
import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationApi;

import org.apache.jena.graph.Graph;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The schemas of each workspace, indexed for checking constraints files against them. An index is
 * built again only after a schema changed, so saving a constraints file reuses it.
 */
@Component
class SchemaIndexCache {

    private static final Logger logger = LoggerFactory.getLogger(SchemaIndexCache.class);

    /**
     * @param versions the version id of each schema the index was built from
     * @param api the index, {@code null} if no schema is a CIM profile
     */
    private record Entry(Map<String, UUID> versions, SparqlValidationApi api) {}

    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

    /**
     * Returns the index of the schemas a transaction sees.
     *
     * @param workspaceId the id of the transaction's workspace
     * @param transaction a running transaction on the workspace
     * @return the index, empty if no schema is a CIM profile
     */
    Optional<SparqlValidationApi> get(UUID workspaceId, WorkspaceTransaction transaction) {
        var versions =
                transaction.schemaNames().stream()
                        .collect(
                                Collectors.toMap(
                                        Function.identity(),
                                        name -> transaction.graph(name).getRdfGraphVersionId()));
        var entry = entries.get(workspaceId);
        if (entry == null || !entry.versions().equals(versions)) {
            entry = new Entry(versions, build(transaction));
            entries.put(workspaceId, entry);
        }
        return Optional.ofNullable(entry.api());
    }

    private static SparqlValidationApi build(WorkspaceTransaction transaction) {
        // The loader adds a cim prefix to a graph without one, so it gets copies.
        var copies =
                transaction.schemaNames().stream()
                        .map(name -> copy(transaction.graph(name).getRdfGraph()))
                        .toList();
        try {
            return new SparqlValidationApi(CgmesSchemaLoader.indexFromGraphs(copies));
        } catch (CgmesSchemaLoader.SchemaLoadException e) {
            logger.debug("No schema of the workspace is a CIM profile: {}", e.getMessage());
            return null;
        }
    }

    private static Graph copy(Graph graph) {
        var copy = GraphUtils.deepCopy(graph);
        copy.getPrefixMapping().setNsPrefixes(graph.getPrefixMapping());
        return copy;
    }
}
