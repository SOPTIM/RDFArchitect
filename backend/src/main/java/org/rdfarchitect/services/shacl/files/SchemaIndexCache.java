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

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The schemas of the most recently checked workspaces, indexed for checking constraints files
 * against them. An index is built again only after a schema changed, so saving a constraints file
 * reuses it.
 *
 * <p>Workspaces and sessions end without notice, so the cache keeps a fixed number of indexes and
 * drops the least recently used one. Building an index again takes a few seconds.
 */
@Component
class SchemaIndexCache {

    private static final Logger logger = LoggerFactory.getLogger(SchemaIndexCache.class);

    private static final int DEFAULT_MAX_ENTRIES = 8;

    /**
     * @param versions the version id of each schema the index was built from
     * @param api the index, {@code null} if no schema is a CIM profile
     */
    private record CachedIndex(Map<String, UUID> versions, SparqlValidationApi api) {}

    /** A map in access order that drops its least recently used entry beyond a size. */
    private static final class LeastRecentlyUsed<K, V> extends LinkedHashMap<K, V> {

        @Serial private static final long serialVersionUID = 1L;

        private final int maxEntries;

        LeastRecentlyUsed(int maxEntries) {
            super(maxEntries + 1, 1f, true);
            this.maxEntries = maxEntries;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return size() > maxEntries;
        }
    }

    private final Map<UUID, CachedIndex> entries;

    SchemaIndexCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    /**
     * Creates a cache that keeps at most {@code maxEntries} indexes.
     *
     * @param maxEntries the number of indexes to keep
     */
    SchemaIndexCache(int maxEntries) {
        this.entries = Collections.synchronizedMap(new LeastRecentlyUsed<>(maxEntries));
    }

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
            entry = new CachedIndex(versions, build(transaction));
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
