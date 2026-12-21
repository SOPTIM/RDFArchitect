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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import static utils.TestUtils.readMultipartFileFromFile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.models.search.SearchFilter;
import org.rdfarchitect.models.search.data.ResultType;
import org.rdfarchitect.models.search.data.SearchResult;
import org.rdfarchitect.models.search.data.SearchResults;
import org.rdfarchitect.rdf.graph.source.builder.implementations.GraphFileSourceBuilderImpl;

import utils.TestWorkspaces;

import java.util.List;
import java.util.UUID;

class SearchServiceTest {

    private static final String PATH = "src/test/java/org/rdfarchitect/services/";
    private static final String CORE_PACKAGE_UUID = "0c8e1a52-2f6b-4b8e-9a51-3e7d6c5b4a01";
    private final GraphIdentifier graphIdentifier =
            new GraphIdentifier("default", "http://example.org/search");

    private DatabasePort databasePort;
    private SearchService searchService;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        loadFixture(graphIdentifier);
        searchService = new SearchService(databasePort);
    }

    @Test
    void search_classWithTwoStereotypes_returnsClassOnce() {
        var results = search("Terminal", null);

        assertThat(results)
                .filteredOn(result -> result.getLabel().getValue().equals("Terminal"))
                .hasSize(1);
    }

    @Test
    void search_attributeWithTwoStereotypes_returnsAttributeOnce() {
        var results = search("terminalNumber", null);

        assertThat(results).extracting(SearchResult::getType).containsExactly(ResultType.ATTRIBUTE);
    }

    @Test
    void search_propertyWithoutDomain_skipsProperty() {
        var results = search("Number", null);

        assertThat(results)
                .extracting(result -> result.getLabel().getValue())
                .containsExactly("terminalNumber");
    }

    @Test
    void search_defaultPackageFilter_returnsOnlyResourcesWithoutPackage() {
        var results = search("Terminal", "default");

        assertThat(results)
                .extracting(result -> result.getLabel().getValue())
                .containsExactly("LooseTerminal");
    }

    @Test
    void search_packageUuidFilter_returnsOnlyResourcesInPackage() {
        var results = search("Terminal", CORE_PACKAGE_UUID);

        assertThat(results)
                .extracting(result -> result.getLabel().getValue())
                .containsExactlyInAnyOrder("Terminal", "terminalNumber");
    }

    @Test
    void search_externalResourcesWithTwoStereotypes_returnsEachOnce() {
        var results = searchAll("switch", null).externalSearchResults();

        assertThat(results)
                .extracting(result -> result.getLabel().getValue(), SearchResult::getType)
                .containsExactlyInAnyOrder(
                        tuple("Switch", ResultType.CLASS),
                        tuple("switchOpen", ResultType.ATTRIBUTE));
    }

    @Test
    void search_sameSchemaInTwoWorkspaces_returnsOneResultPerWorkspace() {
        loadFixture(new GraphIdentifier("other", graphIdentifier.schemaName()));
        var filter = new SearchFilter();
        filter.setSchemaName(graphIdentifier.schemaName());

        var results = searchService.search("LooseTerminal", filter).internalSearchResults();

        assertThat(results)
                .extracting(SearchResult::getWorkspaceName)
                .containsExactlyInAnyOrder(graphIdentifier.workspaceName(), "other");
    }

    private List<SearchResult> search(String term, String packageUUID) {
        return searchAll(term, packageUUID).internalSearchResults();
    }

    private SearchResults searchAll(String term, String packageUUID) {
        var filter = new SearchFilter();
        filter.setWorkspaceName(graphIdentifier.workspaceName());
        filter.setSchemaName(graphIdentifier.schemaName());
        filter.setPackageUUID(packageUUID);
        return searchService.search(term, filter);
    }

    private void loadFixture(GraphIdentifier target) {
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(readMultipartFileFromFile(PATH, "search.ttl"))
                        .setGraphName(target.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, target, graphSource.graph());
    }
}
