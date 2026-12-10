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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.sparql.graph.GraphFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.workspace.AvailableNamespaceDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.database.ResourceNotFoundException;

import utils.TestWorkspaces;

import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

class AvailableNamespacesServiceTest {

    private static final String WORKSPACE = "namespaces-ws";
    private static final String CONFIGURED_NAMESPACE = "http://example.org/configured#";

    /**
     * The literal datatype, the URN, the blank node and the uuid statement contribute no namespace.
     */
    private static final String SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .

            <http://example.org/subject#Breaker>
                <http://example.org/predicate/label> "Breaker" ;
                rdfs:subClassOf <http://example.org/object/Switch> ;
                rdfs:comment "typed"^^<http://example.org/datatype#text> ;
                rdfs:seeAlso <urn:uuid:3e1f0c4a-0000-4000-8000-000000000000> ;
                rdfs:domain [ rdfs:label "blank" ] ;
                <http://example.org#uuid> "4b0e5c1a-0000-4000-8000-000000000000" .
            """;

    private static final String SECOND_SCHEMA =
            """
            <http://example.org/second#Line> <http://example.org/predicate/label> "Line" .
            """;

    private static final String SHACL =
            """
            <http://example.org/shacl#Shape> <http://example.org/shacl#path> "x" .
            """;

    private DatabasePort databasePort;
    private AvailableNamespacesService service;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        useConfiguredNamespaces(Map.of("cfg", CONFIGURED_NAMESPACE));
    }

    private void useConfiguredNamespaces(Map<String, String> namespaces) {
        var schemaConfig = new SchemaConfig();
        schemaConfig.setNamespaces(namespaces);
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(schemaConfig));
        service = new AvailableNamespacesService(databasePort, schemaConfig);
    }

    @Test
    void listAvailableNamespaces_schema_returnsUsedAndConfiguredNamespacesSortedByIri() {
        createGraph("http://example.org/schema", SCHEMA);

        var namespaces = service.listAvailableNamespaces(WORKSPACE, null);

        assertThat(namespaces)
                .containsExactly(
                        new AvailableNamespaceDTO(CONFIGURED_NAMESPACE, "cfg", false, false, false),
                        new AvailableNamespaceDTO(
                                "http://example.org/object/", null, false, true, false),
                        new AvailableNamespaceDTO(
                                "http://example.org/predicate/", null, true, false, true),
                        new AvailableNamespaceDTO(
                                "http://example.org/subject#", null, false, true, false),
                        new AvailableNamespaceDTO(
                                "http://www.w3.org/2000/01/rdf-schema#", null, true, false, false));
    }

    @Test
    void listAvailableNamespaces_severalSchemas_returnsNamespacesOfAll() {
        createGraph("http://example.org/schema", SCHEMA);
        createGraph("http://example.org/second", SECOND_SCHEMA);

        var iris = iris(service.listAvailableNamespaces(WORKSPACE, null));

        assertThat(iris).contains("http://example.org/subject#", "http://example.org/second#");
    }

    @Test
    void listAvailableNamespaces_customShacl_ignoresIt() {
        createGraph("http://example.org/schema", SCHEMA);
        try (var transaction = databasePort.beginTransaction(WORKSPACE, ReadWrite.WRITE)) {
            var shacl = transaction.graph("http://example.org/schema").getCustomSHACL();
            parse(SHACL).find().forEachRemaining(shacl::add);
            transaction.commit("added shacl");
        }
        // The check below is negative, so it only means something if the shapes were stored.
        try (var transaction = databasePort.beginTransaction(WORKSPACE, ReadWrite.READ)) {
            assertThat(transaction.graph("http://example.org/schema").getCustomSHACL().size())
                    .isEqualTo(1);
        }

        var iris = iris(service.listAvailableNamespaces(WORKSPACE, null));

        assertThat(iris).doesNotContain("http://example.org/shacl#");
    }

    @Test
    void listAvailableNamespaces_configuredNamespaceUsedInSchema_returnsOneEntryWithItsPrefix() {
        useConfiguredNamespaces(Map.of("subj", "http://example.org/subject#"));
        createGraph("http://example.org/schema", SCHEMA);

        var namespaces = service.listAvailableNamespaces(WORKSPACE, null);

        assertThat(namespaces)
                .filteredOn(namespace -> namespace.iri().equals("http://example.org/subject#"))
                .containsExactly(
                        new AvailableNamespaceDTO(
                                "http://example.org/subject#", "subj", false, true, false));
    }

    @Test
    void listAvailableNamespaces_emptyWorkspace_returnsConfiguredNamespacesOnly() {
        databasePort.createWorkspaceIfAbsent(WORKSPACE);

        var namespaces = service.listAvailableNamespaces(WORKSPACE, null);

        assertThat(namespaces)
                .containsExactly(
                        new AvailableNamespaceDTO(
                                CONFIGURED_NAMESPACE, "cfg", false, false, false));
    }

    @Test
    void listAvailableNamespaces_schemaName_returnsNamespacesOfThatSchemaOnly() {
        createGraph("http://example.org/schema", SCHEMA);
        createGraph("http://example.org/second", SECOND_SCHEMA);

        var iris = iris(service.listAvailableNamespaces(WORKSPACE, "http://example.org/second"));

        assertThat(iris)
                .containsExactlyInAnyOrder(
                        CONFIGURED_NAMESPACE,
                        "http://example.org/predicate/",
                        "http://example.org/second#");
    }

    @Test
    void listAvailableNamespaces_unknownSchemaName_throwsResourceNotFoundException() {
        createGraph("http://example.org/schema", SCHEMA);

        assertThatThrownBy(
                        () ->
                                service.listAvailableNamespaces(
                                        WORKSPACE, "http://example.org/missing"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    /** The RDF/XML writer cannot start a local name with a digit, so it splits before "1abc". */
    @Test
    void
            listAvailableNamespaces_predicateLocalNameStartsWithDigit_returnsNamespaceOfRdfXmlWriter() {
        createGraph(
                "http://example.org/schema",
                """
                <http://example.org/subject#Breaker> <http://example.org/digits/1abc> "x" .
                <http://example.org/subject#Breaker> <http://example.org/digits/1/abc> "y" .
                """);

        var namespaces = service.listAvailableNamespaces(WORKSPACE, null);

        assertThat(namespaces)
                .filteredOn(AvailableNamespaceDTO::usedAsPredicate)
                .extracting(AvailableNamespaceDTO::iri)
                .containsExactly("http://example.org/digits/1/");
    }

    @Test
    void
            listAvailableNamespaces_namespaceUsedAsResourceAndPredicate_returnsOneEntryUsedAsPredicate() {
        createGraph(
                "http://example.org/schema",
                """
                <http://example.org/both#a> <http://example.org/both#b> "x" .
                """);

        var namespaces = service.listAvailableNamespaces(WORKSPACE, null);

        assertThat(namespaces)
                .filteredOn(namespace -> namespace.iri().equals("http://example.org/both#"))
                .containsExactly(
                        new AvailableNamespaceDTO(
                                "http://example.org/both#", null, true, true, true));
    }

    @Test
    void
            listAvailableNamespaces_predicateNamespaceWithWorkspacePrefix_doesNotGenerateRdfXmlPrefix() {
        createGraph("http://example.org/schema", SCHEMA);
        setWorkspacePrefix("pred", "http://example.org/predicate/");

        assertThat(namespace("http://example.org/predicate/").generatesRdfXmlPrefix()).isFalse();
    }

    @Test
    void listAvailableNamespaces_configuredPredicateNamespaceWithoutPrefix_generatesRdfXmlPrefix() {
        useConfiguredNamespaces(Map.of("pred", "http://example.org/predicate/"));
        createGraph("http://example.org/schema", SCHEMA);
        removeWorkspacePrefix("pred");

        assertThat(namespace("http://example.org/predicate/").generatesRdfXmlPrefix()).isTrue();
    }

    @Test
    void
            listAvailableNamespaces_standardNamespaceWithoutWorkspacePrefix_doesNotGenerateRdfXmlPrefix() {
        createGraph("http://example.org/schema", SCHEMA);
        removeWorkspacePrefix("rdfs");

        assertThat(namespace("http://www.w3.org/2000/01/rdf-schema#").generatesRdfXmlPrefix())
                .isFalse();
    }

    private AvailableNamespaceDTO namespace(String iri) {
        return service.listAvailableNamespaces(WORKSPACE, null).stream()
                .filter(namespace -> namespace.iri().equals(iri))
                .findFirst()
                .orElseThrow();
    }

    private void setWorkspacePrefix(String prefix, String namespace) {
        updateWorkspacePrefixes(prefixes -> prefixes.setNsPrefix(prefix, namespace));
    }

    private void removeWorkspacePrefix(String prefix) {
        updateWorkspacePrefixes(prefixes -> prefixes.removeNsPrefix(prefix));
    }

    private void updateWorkspacePrefixes(Consumer<PrefixMapping> update) {
        try (var transaction = databasePort.beginTransaction(WORKSPACE, ReadWrite.WRITE)) {
            var prefixes = PrefixMapping.Factory.create().setNsPrefixes(transaction.prefixes());
            update.accept(prefixes);
            transaction.setPrefixes(prefixes);
            transaction.commit("changed prefixes");
        }
    }

    private void createGraph(String schemaName, String turtle) {
        TestWorkspaces.createGraph(
                databasePort, new GraphIdentifier(WORKSPACE, schemaName), parse(turtle));
    }

    private static Graph parse(String turtle) {
        var graph = GraphFactory.createDefaultGraph();
        RDFParser.create().source(new StringReader(turtle)).lang(Lang.TURTLE).parse(graph);
        return graph;
    }

    private static List<String> iris(List<AvailableNamespaceDTO> namespaces) {
        return namespaces.stream().map(AvailableNamespaceDTO::iri).toList();
    }
}
