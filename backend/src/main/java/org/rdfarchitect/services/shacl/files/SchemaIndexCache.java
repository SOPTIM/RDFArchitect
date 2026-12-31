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
import de.soptim.opencgmes.cimvocabcheck.core.VersionIri;
import de.soptim.opencgmes.cimxml.graph.CimProfile;

import org.apache.jena.graph.Graph;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The schemas of the most recently checked workspaces, indexed for checking constraints files
 * against them. An index is built again only after a schema changed, so saving a constraints file
 * reuses it.
 *
 * <p>Workspaces and sessions end without notice, so the cache keeps a fixed number of indexes and
 * drops the least recently used one. Building an index again takes well under a second for the
 * CGMES 3.0 and NC profiles together.
 *
 * <p>An index is looked up inside a read transaction and built after it, so that a build does not
 * hold the workspace's lock: {@link #lookUp} reads what the build needs, {@link #resolve} builds.
 */
@Component
class SchemaIndexCache {

    private static final Logger logger = LoggerFactory.getLogger(SchemaIndexCache.class);

    private static final int DEFAULT_MAX_ENTRIES = 8;

    /**
     * The index of a workspace's schemas.
     *
     * @param api the index, {@code null} if no schema is a CIM profile or it could not be built
     * @param skippedSchemas the schemas whose terms the index does not hold, by name
     * @param failure why the index could not be built, {@code null} if it could
     */
    record IndexedSchemas(
            SparqlValidationApi api, List<String> skippedSchemas, RuntimeException failure) {}

    /**
     * What {@link #lookUp} read: the cached index, or what building it needs.
     *
     * @param versions the version id of each schema
     * @param cached the cached index for these versions, {@code null} if there is none
     * @param copies copies of the schema graphs by name, empty if {@code cached} is set
     */
    record Lookup(
            UUID workspaceId,
            Map<String, UUID> versions,
            IndexedSchemas cached,
            Map<String, Graph> copies) {}

    /**
     * @param versions the version id of each schema the index was built from
     */
    private record CachedIndex(Map<String, UUID> versions, IndexedSchemas index) {}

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
     * Reads, in a running read transaction, what {@link #resolve} needs: the version ids of the
     * schemas, and copies of the schema graphs if no index for them is cached.
     *
     * @param workspaceId the id of the transaction's workspace
     * @param transaction a running read transaction on the workspace
     * @return what was read
     */
    Lookup lookUp(UUID workspaceId, WorkspaceTransaction transaction) {
        var versions =
                transaction.schemaNames().stream()
                        .collect(
                                Collectors.toMap(
                                        Function.identity(),
                                        name -> transaction.graph(name).getRdfGraphVersionId()));
        var entry = entries.get(workspaceId);
        if (entry != null && entry.versions().equals(versions)) {
            return new Lookup(workspaceId, versions, entry.index(), Map.of());
        }
        // The loader adds a cim prefix to a graph without one, and the graphs change after the
        // transaction, so the build gets copies.
        var copies =
                versions.keySet().stream()
                        .collect(
                                Collectors.toMap(
                                        Function.identity(),
                                        name -> copy(transaction.graph(name).getRdfGraph())));
        return new Lookup(workspaceId, versions, null, copies);
    }

    /**
     * Returns the index a lookup found, or builds and caches it. Call it after the transaction of
     * the lookup has closed.
     *
     * @param lookup what {@link #lookUp} read
     * @return the index; a failed build is returned with its failure and not cached
     */
    IndexedSchemas resolve(Lookup lookup) {
        if (lookup.cached() != null) {
            return lookup.cached();
        }
        IndexedSchemas index;
        try {
            index = build(lookup.copies());
        } catch (RuntimeException e) {
            logger.warn("The schemas of a workspace could not be indexed.", e);
            return new IndexedSchemas(null, List.of(), e);
        }
        entries.put(lookup.workspaceId(), new CachedIndex(lookup.versions(), index));
        return index;
    }

    private static IndexedSchemas build(Map<String, Graph> copies) {
        SparqlValidationApi api;
        try {
            api = new SparqlValidationApi(CgmesSchemaLoader.indexFromGraphs(copies.values()));
        } catch (CgmesSchemaLoader.SchemaLoadException e) {
            logger.debug("No schema of the workspace is a CIM profile: {}", e.getMessage());
            return new IndexedSchemas(null, List.of(), null);
        }
        var indexed = api.schemaIndex().getAllProfiles();
        var skipped =
                copies.entrySet().stream()
                        .filter(schema -> !isIndexed(schema.getValue(), indexed))
                        .map(Map.Entry::getKey)
                        .sorted()
                        .toList();
        return new IndexedSchemas(api, skipped, null);
    }

    /**
     * Whether the index holds a profile a schema graph declares. The loader leaves out graphs that
     * are not CIM profiles, and header profiles.
     */
    private static boolean isIndexed(Graph graph, List<VersionIri> indexed) {
        try {
            var versionIris = CimProfile.wrap(graph).getOwlVersionIris();
            return versionIris != null
                    && versionIris.stream().anyMatch(iri -> indexed.contains(new VersionIri(iri)));
        } catch (RuntimeException _) {
            // The loader skips a graph that cannot be wrapped as a profile, whatever the reason.
            return false;
        }
    }

    private static Graph copy(Graph graph) {
        var copy = GraphUtils.deepCopy(graph);
        copy.getPrefixMapping().setNsPrefixes(graph.getPrefixMapping());
        return copy;
    }
}
