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

import org.apache.jena.query.ReadWrite;
import org.apache.jena.query.ResultSet;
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

    @Override
    public SearchResults search(String query, SearchFilter filter) {
        List<SearchResult> internalSearchResults = new ArrayList<>();
        List<SearchResult> externalSearchResults = new ArrayList<>();

        if (filter.getWorkspaceName() != null) {
            searchDataset(
                    filter.getWorkspaceName(),
                    query,
                    filter,
                    internalSearchResults,
                    externalSearchResults);
        } else {
            for (var workspaceName : databasePort.listDatasets()) {
                searchDataset(
                        workspaceName, query, filter, internalSearchResults, externalSearchResults);
            }
        }

        return new SearchResults(internalSearchResults, externalSearchResults);
    }

    public void searchDataset(
            String workspaceName,
            String query,
            SearchFilter filter,
            List<SearchResult> searchResults,
            List<SearchResult> externalSearchResults) {
        if (filter.getSchemaName() != null) {
            searchGraph(
                    new GraphIdentifier(workspaceName, filter.getSchemaName()),
                    query,
                    filter,
                    searchResults,
                    externalSearchResults);
            return;
        }

        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (String schemaName : transaction.schemaNames()) {
                searchGraph(
                        new GraphIdentifier(workspaceName, schemaName),
                        query,
                        filter,
                        searchResults,
                        externalSearchResults);
            }
        }
    }

    public void searchGraph(
            GraphIdentifier graphIdentifier,
            String query,
            SearchFilter filter,
            List<SearchResult> searchResults,
            List<SearchResult> externalSearchResults) {
        searchResults.addAll(
                SearchResultObjectFactory.createSearchResultObjectList(
                        graphIdentifier,
                        runSearch(INTERNAL_SEARCH_TEMPLATE, graphIdentifier, query, filter)));
        externalSearchResults.addAll(
                SearchResultObjectFactory.createSearchResultObjectList(
                        graphIdentifier,
                        runSearch(EXTERNAL_SEARCH_TEMPLATE, graphIdentifier, query, filter)));
    }

    private ResultSet runSearch(
            String template, GraphIdentifier graphIdentifier, String query, SearchFilter filter) {
        var searchQuery = SparqlTemplateLoader.loadTemplate(template);
        searchQuery.setLiteral("searchTerm", query);
        var packageUUID = filter.getPackageUUID();
        searchQuery.setLiteral("packageFilterMode", packageFilterMode(packageUUID));
        searchQuery.setLiteral("filterPackageUUID", Objects.requireNonNullElse(packageUUID, ""));
        return InMemorySparqlExecutor.executeSingleQuery(
                databasePort, graphIdentifier, searchQuery.asQuery(), null);
    }

    private static String packageFilterMode(String packageUUID) {
        if (packageUUID == null) {
            return "any";
        }
        return WITHOUT_PACKAGE.equals(packageUUID) ? "none" : "uuid";
    }
}
