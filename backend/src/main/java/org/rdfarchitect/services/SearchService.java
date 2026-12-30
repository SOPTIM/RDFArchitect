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

package org.rdfarchitect.services;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.Query;
import org.apache.jena.query.ReadWrite;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemorySparqlExecutor;
import org.rdfarchitect.models.cim.queries.templates.SparqlTemplateLoader;
import org.rdfarchitect.models.search.SearchFilter;
import org.rdfarchitect.models.search.SearchResultObjectFactory;
import org.rdfarchitect.models.search.data.SearchResult;
import org.rdfarchitect.models.search.data.SearchResults;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SearchService implements SearchUseCase {

    private final DatabasePort databasePort;

    /** Package UUID in a {@link SearchFilter} that selects resources without a package. */
    private static final String WITHOUT_PACKAGE = "default";

    private static final String INTERNAL_SEARCH_TEMPLATE = "search/internal-search";
    private static final String EXTERNAL_SEARCH_TEMPLATE = "search/external-search";

    /** The parsed queries of one search. Parsing is slow, so all schemas share them. */
    private record SearchQueries(Query internal, Query external) {}

    @Override
    public SearchResults search(String query, SearchFilter filter) {
        var queries =
                new SearchQueries(
                        createQuery(INTERNAL_SEARCH_TEMPLATE, query, filter),
                        createQuery(EXTERNAL_SEARCH_TEMPLATE, query, filter));
        var results = new SearchResults(new ArrayList<>(), new ArrayList<>());

        if (filter.getWorkspaceName() != null) {
            searchDataset(filter.getWorkspaceName(), filter.getSchemaName(), queries, results);
        } else {
            for (var workspaceName : databasePort.listDatasets()) {
                searchDataset(workspaceName, filter.getSchemaName(), queries, results);
            }
        }

        return results;
    }

    private void searchDataset(
            String workspaceName,
            String schemaNameFilter,
            SearchQueries queries,
            SearchResults results) {
        if (schemaNameFilter != null) {
            searchGraph(new GraphIdentifier(workspaceName, schemaNameFilter), queries, results);
            return;
        }

        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (String schemaName : transaction.schemaNames()) {
                searchGraph(new GraphIdentifier(workspaceName, schemaName), queries, results);
            }
        }
    }

    private void searchGraph(
            GraphIdentifier graphIdentifier, SearchQueries queries, SearchResults results) {
        results.internalSearchResults().addAll(runSearch(queries.internal(), graphIdentifier));
        results.externalSearchResults().addAll(runSearch(queries.external(), graphIdentifier));
    }

    private List<SearchResult> runSearch(Query query, GraphIdentifier graphIdentifier) {
        var resultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, query, null);
        return SearchResultObjectFactory.createSearchResultObjectList(graphIdentifier, resultSet);
    }

    private static Query createQuery(String template, String searchTerm, SearchFilter filter) {
        var query = SparqlTemplateLoader.loadTemplate(template);
        query.setLiteral("searchTerm", searchTerm);
        var packageUUID = filter.getPackageUUID();
        query.setLiteral("packageFilterMode", packageFilterMode(packageUUID));
        query.setLiteral("filterPackageUUID", Objects.requireNonNullElse(packageUUID, ""));
        return query.asQuery();
    }

    private static String packageFilterMode(String packageUUID) {
        if (packageUUID == null) {
            return "any";
        }
        return WITHOUT_PACKAGE.equals(packageUUID) ? "none" : "uuid";
    }
}
