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

package org.rdfarchitect.database.inmemory;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.shared.impl.PrefixMappingImpl;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.sparql.graph.PrefixMappingMem;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.rdfarchitect.database.DatabaseConnection;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.SchemaIri;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.rdf.TestRDFUtils;
import org.rdfarchitect.rdf.graph.source.GraphSource;

import utils.TestWorkspaces;

import java.util.List;
import java.util.Map;

class SessionDataStoreImplTest {

    private static final String GRAPH_NAME = "schema";
    private static final String NAME = "a";
    private static final GraphIdentifier GRAPH_IDENTIFIER = new GraphIdentifier(NAME, GRAPH_NAME);

    private List<Graph> exampleGraphs;

    private SessionDataStoreImpl inMemoryDatabase;

    @BeforeEach
    void setUp() {
        inMemoryDatabase = new SessionDataStoreImpl();
        exampleGraphs = List.of();
    }

    @AfterEach
    void tearDown() {
        inMemoryDatabase.listDatasets().forEach(inMemoryDatabase::deleteDataset);
        exampleGraphs.forEach(Graph::close);
    }

    private Graph createExampleGraph() {
        var graph = GraphFactory.createDefaultGraph();
        graph.add(TestRDFUtils.triple("a a a"));
        graph.add(TestRDFUtils.triple("a a b"));
        graph.add(TestRDFUtils.triple("a a c"));
        graph.add(TestRDFUtils.triple("a b a"));
        graph.add(TestRDFUtils.triple("a b b"));
        graph.add(TestRDFUtils.triple("a b c"));
        graph.add(TestRDFUtils.triple("a c a"));
        graph.add(TestRDFUtils.triple("a c b"));
        graph.add(TestRDFUtils.triple("a c c"));
        return graph;
    }

    @Test
    void wrapGraph_unnamedGraph_datasetWithDefaultGraphInDataset() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());

        // Act
        var dataset = SessionDataStore.wrapGraphInDataset(exampleGraphs.getFirst(), null);

        // Assert
        assertThat(dataset.getDefaultModel().getGraph()).isEqualTo(exampleGraphs.getFirst());
    }

    @Test
    void wrapGraph_NamedGraph_datasetWithNamedGraphInDataset() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        var schemaName = "my-profile";

        // Act
        var dataset = SessionDataStore.wrapGraphInDataset(exampleGraphs.getFirst(), schemaName);

        // Assert
        assertThat(dataset.getNamedModel(SchemaIri.of(schemaName)).getGraph())
                .isEqualTo(exampleGraphs.getFirst());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "anyValid", GRAPH_NAME})
    void create_validWorkspaceNameNames_createsEmptyCollections(String name) {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());

        // Act
        TestWorkspaces.createGraph(
                inMemoryDatabase, new GraphIdentifier(name, GRAPH_NAME), exampleGraphs.getFirst());

        // Assert
        assertThat(inMemoryDatabase.listDatasets()).contains(name);
    }

    @Test
    void deleteDataset_validName_removesDataset() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        inMemoryDatabase.deleteDataset(NAME);

        // Assert
        assertThat(inMemoryDatabase.listDatasets()).isEmpty();
    }

    @Test
    void deleteDataset_nonExistingName_doesNothing() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(
                inMemoryDatabase, new GraphIdentifier("any", GRAPH_NAME), exampleGraphs.getFirst());

        // Act
        inMemoryDatabase.deleteDataset("other");

        // Assert
        assertThat(inMemoryDatabase.listDatasets()).containsExactly("any");
    }

    @Test
    void renameDataset_existingName_keepsGraphsUnderNewName() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        var schemaName = "http://example.org/graph1";
        TestWorkspaces.createGraph(
                inMemoryDatabase, new GraphIdentifier(NAME, schemaName), exampleGraphs.getFirst());
        inMemoryDatabase.disableEditing(NAME);
        var gitLink = new GitLink("https://git.example.com/profiles.git", "main", "", "0123abc");
        inMemoryDatabase.setGitLink(NAME, gitLink);

        // Act
        inMemoryDatabase.renameDataset(NAME, "b");

        // Assert
        assertThat(inMemoryDatabase.listDatasets()).containsExactly("b");
        assertThat(inMemoryDatabase.listSchemaNames("b")).containsExactly(schemaName);
        assertThat(inMemoryDatabase.isReadOnly("b")).isTrue();
        assertThat(inMemoryDatabase.getGitLink("b")).isEqualTo(gitLink);
    }

    @Test
    void renameDataset_nonExistingName_throwsException() {
        // Act/Assert
        assertThatExceptionOfType(ResourceNotFoundException.class)
                .isThrownBy(() -> inMemoryDatabase.renameDataset("missing", "b"));
    }

    @Test
    void renameDataset_alreadyTakenName_throwsException() {
        // Arrange
        inMemoryDatabase.createDataset(NAME);
        inMemoryDatabase.createDataset("b");

        // Act/Assert
        assertThatExceptionOfType(ResourceConflictException.class)
                .isThrownBy(() -> inMemoryDatabase.renameDataset(NAME, "b"));
    }

    @Test
    void renameGraph_existingGraph_registersGraphUnderNewUri() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        var graphIdentifier = new GraphIdentifier(NAME, "http://example.org/graph1");
        TestWorkspaces.createGraph(inMemoryDatabase, graphIdentifier, exampleGraphs.getFirst());

        // Act
        renameGraph(graphIdentifier, "http://example.org/graph2");

        // Assert
        assertThat(inMemoryDatabase.listSchemaNames(NAME))
                .containsExactly("http://example.org/graph2");
    }

    @Test
    void renameGraph_nonExistingGraph_throwsException() {
        // Arrange
        inMemoryDatabase.createDataset(NAME);
        var graphIdentifier = new GraphIdentifier(NAME, "http://example.org/missing");

        // Act/Assert
        assertThatExceptionOfType(ResourceNotFoundException.class)
                .isThrownBy(() -> renameGraph(graphIdentifier, "http://example.org/graph2"));
    }

    @Test
    void listDatasets_emptyDatabase_returnsEmptyList() {
        // Arrange

        // Act
        var datasets = inMemoryDatabase.listDatasets();

        // Assert
        assertThat(datasets).isEmpty();
    }

    @Test
    void listDatasets_nonEmptyDatabase_returnsAllDatasets() {
        // Arrange
        exampleGraphs =
                List.of(GraphFactory.createDefaultGraph(), GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());
        TestWorkspaces.createGraph(
                inMemoryDatabase, new GraphIdentifier("b", GRAPH_NAME), exampleGraphs.get(1));

        // Act
        var datasets = inMemoryDatabase.listDatasets();

        // Assert
        assertThat(datasets).containsExactlyInAnyOrder("a", "b");
    }

    @Test
    void beginTransaction_existingDataset_exposesTheGraph() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act/Assert
        try (var transaction =
                inMemoryDatabase.beginTransaction(
                        GRAPH_IDENTIFIER.workspaceName(), ReadWrite.READ)) {
            assertThat(transaction.graph(GRAPH_IDENTIFIER.schemaName())).isNotNull();
        }
    }

    @Test
    void beginTransaction_nonExistingWorkspace_throwsException() {
        assertThatExceptionOfType(ResourceNotFoundException.class)
                .isThrownBy(
                        () ->
                                inMemoryDatabase.beginTransaction(
                                        GRAPH_IDENTIFIER.workspaceName(), ReadWrite.READ));
    }

    @Test
    void deleteGraph_lastGraphOfAWorkspace_keepsTheWorkspace() {
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        deleteGraph(GRAPH_IDENTIFIER);

        assertThat(inMemoryDatabase.listDatasets())
                .containsExactly(GRAPH_IDENTIFIER.workspaceName());
        assertThat(inMemoryDatabase.listSchemaNames(GRAPH_IDENTIFIER.workspaceName())).isEmpty();
    }

    @Test
    void createDataset_withoutGraphs_createsAnEmptyWorkspace() {
        inMemoryDatabase.createDataset("empty");

        assertThat(inMemoryDatabase.listDatasets()).contains("empty");
        assertThat(inMemoryDatabase.listSchemaNames("empty")).isEmpty();
    }

    @Test
    void remove_existingGraphFromExistingDataset_removesGraph() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        deleteGraph(GRAPH_IDENTIFIER);

        // Assert
        assertThat(inMemoryDatabase.containsGraph(GRAPH_IDENTIFIER)).isFalse();
    }

    @Test
    void remove_graphFromNonExistingWorkspace_throwsException() {
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        assertThatExceptionOfType(ResourceNotFoundException.class)
                .isThrownBy(() -> deleteGraph(new GraphIdentifier("b", GRAPH_NAME)));
    }

    @Test
    void remove_nonExistingGraphFromExistingDataset_doesNothing() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        deleteGraph(new GraphIdentifier(NAME, "http://example.com/graph"));

        // Assert
        assertThat(inMemoryDatabase.containsGraph(GRAPH_IDENTIFIER)).isTrue();
    }

    @Test
    void remove_lastExistingGraph_keepsEmptyDataset() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        deleteGraph(GRAPH_IDENTIFIER);

        // Assert
        assertThat(inMemoryDatabase.listDatasets()).containsExactly(NAME);
        assertThat(inMemoryDatabase.listSchemaNames(NAME)).isEmpty();
    }

    @Test
    void createDataset_newName_createsEmptyDataset() {
        // Arrange

        // Act
        inMemoryDatabase.createDataset(NAME);

        // Assert
        assertThat(inMemoryDatabase.listDatasets()).containsExactly(NAME);
        assertThat(inMemoryDatabase.listSchemaNames(NAME)).isEmpty();
    }

    @Test
    void createDataset_existingName_keepsExistingGraphs() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        inMemoryDatabase.createDataset(NAME);

        // Assert
        assertThat(inMemoryDatabase.containsGraph(GRAPH_IDENTIFIER)).isTrue();
    }

    @Test
    void containsGraph_validNameAndGraph_returnsTrue() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        var contains = inMemoryDatabase.containsGraph(GRAPH_IDENTIFIER);

        // Assert
        assertThat(contains).isTrue();
    }

    @Test
    void listSchemaNames_nonEmptyDataset_returnsAllSchemaNames() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph(), createExampleGraph());

        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());
        TestWorkspaces.createGraph(
                inMemoryDatabase,
                new GraphIdentifier(NAME, "http://example.com/graph"),
                exampleGraphs.get(1));

        // Act
        var schemaNames = inMemoryDatabase.listSchemaNames(NAME);

        // Assert
        assertThat(schemaNames).contains(GRAPH_NAME, "http://example.com/graph");
    }

    @Test
    void listSchemaNames_nonExistingDataset_throwsException() {
        // Arrange

        // Act
        assertThatThrownBy(() -> inMemoryDatabase.listSchemaNames("a"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getPrefixMapping_validDataset_returnsPrefixMapping() {
        // Arrange
        exampleGraphs = List.of(createExampleGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        var prefixes =
                Map.of(
                        "rdf", "http://www.w3.org/1999/02/22-rdf-syntax-ns#",
                        "rdfs", "http://www.w3.org/2000/01/rdf-schema#",
                        "xsd", "http://www.w3.org/2001/XMLSchema#",
                        "owl", "http://www.w3.org/2002/07/owl#",
                        "ex", "http://example.com/");

        setPrefixes(NAME, new PrefixMappingImpl().setNsPrefixes(prefixes));

        // Act
        var prefixMapping = inMemoryDatabase.getPrefixMapping(NAME);

        // Assert
        assertThat(prefixMapping.getNsPrefixMap()).containsExactlyInAnyOrderEntriesOf(prefixes);
    }

    @Test
    void getPrefixMapping_nonExistingDataset_emptyPrefixMapping() {
        // Arrange

        // Act
        assertThat(inMemoryDatabase.getPrefixMapping("a").getNsPrefixMap()).isEmpty();
    }

    @Test
    void getPrefixMapping_emptyDataset_returnsEmptyPrefixMapping() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());

        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        var prefixMapping = inMemoryDatabase.getPrefixMapping(NAME);

        // Assert
        assertThat(prefixMapping.getNsPrefixMap()).isEmpty();
    }

    @Test
    void setPrefixMapping_modifyPrefixMapping_hasNoChangeOnCollection() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        var prefixes = new PrefixMappingImpl();
        prefixes.setNsPrefix("ex", "http://example.com/");

        setPrefixes(NAME, prefixes);

        // Act
        prefixes.setNsPrefix("ex2", "http://example2.com/");

        // Assert
        var storedPrefixes = inMemoryDatabase.getPrefixMapping(NAME);
        assertThat(storedPrefixes.getNsPrefixMap())
                .containsExactlyEntriesOf(Map.of("ex", "http://example.com/"));
    }

    @Test
    void setPrefixMapping_emptyPrefixMapping_setsNoPrefixes() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        // Act
        setPrefixes(NAME, new PrefixMappingMem());
        // Assert
        var storedPrefixes = inMemoryDatabase.getPrefixMapping(NAME);
        assertThat(storedPrefixes.getNsPrefixMap()).isEmpty();
    }

    @Test
    void setPrefixMapping_emptyPrefixMappingIntoNonEmptyGraph_deletesPrefixes() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        var prefixes = new PrefixMappingImpl();
        prefixes.setNsPrefix("ex", "http://example.com/");

        setPrefixes(NAME, prefixes);

        // Act
        setPrefixes(NAME, new PrefixMappingMem());

        // Assert
        var storedPrefixes = inMemoryDatabase.getPrefixMapping(NAME);
        assertThat(storedPrefixes.getNsPrefixMap()).isEmpty();
    }

    @Test
    void setPrefixMapping_nonEmptyPrefixMapping_setsPrefixes() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        var prefixes = new PrefixMappingImpl();
        prefixes.setNsPrefix("ex", "http://example.com/");

        // Act
        setPrefixes(NAME, prefixes);

        // Assert
        var storedPrefixes = inMemoryDatabase.getPrefixMapping(NAME);
        assertThat(storedPrefixes.getNsPrefixMap())
                .containsExactlyEntriesOf(Map.of("ex", "http://example.com/"));
    }

    @Test
    void setPrefixMapping_nonEmptyPrefixMappingIntoNonEmptyGraph_overridesPrefixes() {
        // Arrange
        exampleGraphs = List.of(GraphFactory.createDefaultGraph());
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, exampleGraphs.getFirst());

        var prefixes = new PrefixMappingImpl();
        prefixes.setNsPrefix("ex", "http://example.com/");

        setPrefixes(NAME, prefixes);

        var newPrefixes = new PrefixMappingImpl();
        newPrefixes.setNsPrefix("ex2", "http://example2.com/");

        // Act
        setPrefixes(NAME, newPrefixes);

        // Assert
        var storedPrefixes = inMemoryDatabase.getPrefixMapping(NAME);
        assertThat(storedPrefixes.getNsPrefixMap())
                .containsExactlyEntriesOf(Map.of("ex2", "http://example2.com/"));
    }

    private void setPrefixes(String workspaceName, PrefixMapping prefixMapping) {
        try (var transaction = inMemoryDatabase.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            transaction.setPrefixes(prefixMapping);
            transaction.commit("changed the namespace prefixes");
        }
    }

    private void deleteGraph(GraphIdentifier id) {
        try (var transaction =
                inMemoryDatabase.beginTransaction(id.workspaceName(), ReadWrite.WRITE)) {
            transaction.deleteGraph(id.schemaName());
            transaction.commit("deleted graph %s".formatted(id.schemaName()));
        }
    }

    private void renameGraph(GraphIdentifier id, String newSchemaName) {
        try (var transaction =
                inMemoryDatabase.beginTransaction(id.workspaceName(), ReadWrite.WRITE)) {
            transaction.renameGraph(id.schemaName(), newSchemaName);
            transaction.commit("renamed graph %s".formatted(id.schemaName()));
        }
    }

    @Test
    void writeToDatabase_propertyWithDerivedDomain_writesSchemaWithoutIt() {
        var property = NodeFactory.createURI("http://example.org#p");
        var domain = NodeFactory.createURI("http://example.org#C");
        var graph = createExampleGraph();
        graph.add(property, RDFS.domain.asNode(), domain);
        graph.add(property, RDFA.derivedDomain.asNode(), domain);
        exampleGraphs = List.of(graph);
        TestWorkspaces.createGraph(inMemoryDatabase, GRAPH_IDENTIFIER, graph);
        var connection = mock(DatabaseConnection.class);

        inMemoryDatabase.writeToDatabase(connection, GRAPH_IDENTIFIER);

        var written = ArgumentCaptor.forClass(GraphSource.class);
        verify(connection).insertGraph(written.capture(), eq(NAME));
        assertThat(written.getValue().graph().isIsomorphicWith(createExampleGraph())).isTrue();
    }
}
