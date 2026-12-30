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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.soptim.opencgmes.cimvocabcheck.core.CgmesSchemaLoader;
import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationApi;
import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationCode;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO.ConstraintsFileFindingDTO;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO.FindingKind;
import org.rdfarchitect.api.dto.validation.ValidationSeverity;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.rdf.graph.GraphUtils;

import java.util.List;
import java.util.UUID;

class ConstraintsFileFindingsServiceTest {

    private static final String SCHEMA =
            """
            @prefix cim: <http://iec.ch/TC57/CIM100#> .
            @prefix dcat: <http://www.w3.org/ns/dcat#> .
            @prefix owl: <http://www.w3.org/2002/07/owl#> .
            @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            <http://example.org/Test> a owl:Ontology ;
                owl:versionIRI <http://example.org/Test/1.0> ;
                dcat:keyword "TST" .
            cim:Thing a rdfs:Class ; rdfs:label "Thing"@en .
            cim:Thing.name a rdf:Property ; rdfs:label "name"@en ; rdfs:domain cim:Thing .
            """;

    private static final String HEAD =
            """
            @prefix cim: <http://iec.ch/TC57/CIM100#> .
            @prefix ex: <http://example.org/> .
            @prefix sh: <http://www.w3.org/ns/shacl#> .
            @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .
            """;

    private static final String PREFIXES =
            HEAD
                    + """
                    ex:prefixes sh:declare [ sh:prefix "cim" ; sh:namespace "%s"^^xsd:anyURI ] .
                    """;

    /**
     * A SPARQL constraint whose prefixes are declared on ex:prefixes, which it leaves to others.
     */
    private static final String SPARQL_SHAPE =
            HEAD
                    + """
                    ex:ThingShape a sh:NodeShape ;
                        sh:targetClass cim:Thing ;
                        sh:sparql [
                            sh:prefixes ex:prefixes ;
                            sh:select "SELECT $this ?name WHERE { $this cim:Thing.name ?name }"
                        ] .
                    """;

    private DatabasePort databasePort;
    private ConstraintsFileFindingsService service;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset("ws");
        service = new ConstraintsFileFindingsService(databasePort, new SchemaIndexCache());
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void getConstraintsFileFindings_termsNoSchemaDeclares_reportsThemAtTheirShapes() {
        addSchema();
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:KnownShape a sh:NodeShape ; sh:targetClass cim:Thing .

                                ex:UnknownShape a sh:NodeShape ;
                                    sh:targetClass cim:Missing ;
                                    sh:property [ sh:path cim:Thing.missing ] .
                                """);

        var result = service.getConstraintsFileFindings("ws", file);

        assertThat(result.schemasChecked()).isTrue();
        assertThat(result.findings())
                .extracting(
                        ConstraintsFileFindingDTO::kind,
                        ConstraintsFileFindingDTO::code,
                        ConstraintsFileFindingDTO::severity,
                        ConstraintsFileFindingDTO::term,
                        ConstraintsFileFindingDTO::line)
                .containsExactlyInAnyOrder(
                        tuple(
                                FindingKind.SCHEMA,
                                "UNKNOWN_CLASS",
                                ValidationSeverity.ERROR,
                                "http://iec.ch/TC57/CIM100#Missing",
                                7),
                        tuple(
                                FindingKind.SCHEMA,
                                "UNKNOWN_PROPERTY",
                                ValidationSeverity.ERROR,
                                "http://iec.ch/TC57/CIM100#Thing.missing",
                                7));
    }

    @Test
    void getConstraintsFileFindings_shapeJenaRejects_reportsOneErrorAtTheNamedShape() {
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:First a sh:NodeShape ; sh:property ex:MissingOne .
                                ex:Second a sh:NodeShape ; sh:property ex:MissingTwo .
                                """);

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(findings)
                .singleElement()
                .satisfies(
                        finding -> {
                            assertThat(finding.code()).isEqualTo("SHACL_PARSE");
                            assertThat(finding.severity()).isEqualTo(ValidationSeverity.ERROR);
                            assertThat(finding.line()).isIn(5, 6);
                        });
    }

    @Test
    void getConstraintsFileFindings_prefixesDeclaredInAnotherFile_usesThem() {
        var shapes = addFile("shapes.ttl", SPARQL_SHAPE);
        var withoutDeclarations = service.getConstraintsFileFindings("ws", shapes).findings();
        addFile("prefixes.ttl", PREFIXES.formatted("http://iec.ch/TC57/CIM100#"));

        var withDeclarations = service.getConstraintsFileFindings("ws", shapes).findings();

        assertThat(withoutDeclarations)
                .extracting(ConstraintsFileFindingDTO::code)
                .contains("SHACL_PARSE");
        assertThat(withDeclarations).isEmpty();
    }

    @Test
    void listConstraintsFileFindings_twoFilesDeclareAPrefixDifferently_reportsBothAndUsesNeither() {
        addFile("shapes.ttl", SPARQL_SHAPE);
        addFile("a.ttl", PREFIXES.formatted("http://iec.ch/TC57/CIM100#"));
        addFile("b.ttl", PREFIXES.formatted("http://example.org/other#"));

        var results = service.listConstraintsFileFindings("ws");

        assertThat(results)
                .extracting(result -> result.findings().stream().map(this::summary).toList())
                .containsExactly(
                        List.of("PREFIX_CONFLICT b.ttl 5"),
                        List.of("PREFIX_CONFLICT a.ttl 5"),
                        List.of("SHACL_PARSE"));
    }

    @Test
    void getConstraintsFileFindings_noSchema_checksTheEmbeddedSparqlOnly() {
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:prefixes sh:declare [ sh:prefix "cim" ;
                                    sh:namespace "http://iec.ch/TC57/CIM100#"^^xsd:anyURI ] .
                                ex:Shape a sh:NodeShape ;
                                    sh:targetClass cim:Missing ;
                                    sh:sparql [
                                        sh:prefixes ex:prefixes ;
                                        sh:select \"""
                                            SELECT $this
                                            WHERE { $this cim:Thing.name ?name
                                        \"""
                                    ] .
                                """);

        var result = service.getConstraintsFileFindings("ws", file);

        assertThat(result.schemasChecked()).isFalse();
        assertThat(result.findings())
                .filteredOn(finding -> finding.kind() == FindingKind.SCHEMA)
                .singleElement()
                .satisfies(
                        finding -> {
                            assertThat(finding.code()).isEqualTo("SYNTAX_ERROR");
                            assertThat(finding.line()).isEqualTo(14);
                        });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "sh:sparql [ sh:select \"\\n%1$s\" ]",
                "sh:sparql [\n    # %1$s\n    sh:select \"%1$s\" ]",
                "sh:message \"test\" .\n# %1$s\nex:Shape sh:sparql [ sh:select \"%1$s\" ]"
            })
    void getConstraintsFileFindings_uncertainQueryPosition_usesShapeLineWithoutColumn(
            String constraint) {
        addSchema();
        var query = "SELECT $this WHERE { $this <http://iec.ch/TC57/CIM100#Thing.missing> ?value }";
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + "ex:Shape a sh:NodeShape ; sh:targetClass cim:Thing ; "
                                + constraint.formatted(query)
                                + " .");

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(findings)
                .extracting(
                        ConstraintsFileFindingDTO::code,
                        ConstraintsFileFindingDTO::line,
                        ConstraintsFileFindingDTO::column)
                .containsExactly(tuple("UNKNOWN_PROPERTY", 5, null));
    }

    @Test
    void getConstraintsFileFindings_twoShapesShareOneQuery_placesEachFindingInItsOwnShape() {
        addSchema();
        var query =
                "SELECT $this ?value WHERE { $this <http://iec.ch/TC57/CIM100#Thing.missing> ?value }";
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:FirstSparql a sh:SPARQLConstraint ;
                                    sh:select "%1$s" .
                                ex:First a sh:NodeShape ; sh:targetClass cim:Thing ; sh:sparql ex:FirstSparql .

                                ex:Second a sh:NodeShape ;
                                    sh:targetClass cim:Thing ;
                                    sh:sparql [ sh:select "%1$s" ] .
                                """
                                        .formatted(query));

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(findings)
                .extracting(ConstraintsFileFindingDTO::code, ConstraintsFileFindingDTO::line)
                .containsExactly(tuple("UNKNOWN_PROPERTY", 6), tuple("UNKNOWN_PROPERTY", 11));
    }

    @Test
    void
            getConstraintsFileFindings_shapeDeclaredInTwoPlacesSharesAQuery_placesTheFindingAtTheQuery() {
        addSchema();
        var query =
                "SELECT $this ?value WHERE { $this <http://iec.ch/TC57/CIM100#Thing.missing> ?value }";
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:Split a sh:NodeShape .
                                ex:Other a sh:NodeShape ;
                                    sh:targetClass cim:Thing ;
                                    sh:sparql [ sh:select "%1$s" ] .
                                ex:Split sh:targetClass cim:Thing ;
                                    sh:sparql [ sh:select "%1$s" ] .
                                """
                                        .formatted(query));

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(findings)
                .extracting(ConstraintsFileFindingDTO::code, ConstraintsFileFindingDTO::line)
                .containsExactly(tuple("UNKNOWN_PROPERTY", 8), tuple("UNKNOWN_PROPERTY", 10));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "sh:inversePath _:path",
                "sh:zeroOrMorePath _:path",
                "sh:alternativePath ( cim:Thing.name _:path )"
            })
    void listConstraintsFileFindings_pathRefersToItself_reportsItAndChecksTheOtherFiles(
            String path) {
        addSchema();
        addFile(
                "a.ttl",
                HEAD
                        + """
                        ex:Good a sh:NodeShape .
                        ex:Cyclic a sh:NodeShape ; sh:property [ sh:path _:path ] .
                        _:path %s .
                        """
                                .formatted(path));
        addFile("b.ttl", HEAD + "ex:Shape a sh:NodeShape ; sh:targetClass cim:Missing .\n");

        var results = service.listConstraintsFileFindings("ws");

        assertThat(results.getFirst().findings())
                .extracting(
                        ConstraintsFileFindingDTO::code,
                        ConstraintsFileFindingDTO::severity,
                        ConstraintsFileFindingDTO::line)
                .contains(tuple("SHACL_PARSE", ValidationSeverity.ERROR, 6));
        assertThat(results.getLast().findings())
                .extracting(ConstraintsFileFindingDTO::code)
                .containsExactly("UNKNOWN_CLASS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"sh:pattern \"[\"", "sh:minCount \"a\""})
    void getConstraintsFileFindings_constraintValueJenaCannotRead_reportsAnErrorAtItsShape(
            String constraint) {
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:Shape a sh:NodeShape ; sh:property ex:Good , ex:Bad .
                                ex:Good a sh:PropertyShape ; sh:path cim:Thing.name .
                                ex:Bad a sh:PropertyShape ; sh:path cim:Thing.name ; %s .
                                """
                                        .formatted(constraint));

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(findings)
                .extracting(
                        ConstraintsFileFindingDTO::code,
                        ConstraintsFileFindingDTO::severity,
                        ConstraintsFileFindingDTO::line)
                .containsExactly(tuple("SHACL_PARSE", ValidationSeverity.ERROR, 7));
    }

    @Test
    void getConstraintsFileFindings_libraryWarning_isReportedAsWarning() {
        addSchema();
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:Shape a sh:NodeShape ;
                                    sh:targetClass cim:Thing ;
                                    sh:sparql [ sh:select "SELECT $this WHERE { $this <http://iec.ch/TC57/CIM100#Thing.name> ?unused }" ] .
                                """);

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(findings)
                .extracting(
                        ConstraintsFileFindingDTO::code,
                        ConstraintsFileFindingDTO::severity,
                        ConstraintsFileFindingDTO::line)
                .containsExactly(tuple("UNUSED_VARIABLE", ValidationSeverity.WARNING, 7));
    }

    @Test
    void getConstraintsFileFindings_cardinalityAgainstMultiplicity_isNotShown() throws Exception {
        addSchema(
                SCHEMA
                        + """
                        cim:Thing.name <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#multiplicity>
                            <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#M:1..1> .
                        """);
        var shapes =
                HEAD
                        + """
                        ex:NameShape a sh:PropertyShape ; sh:path cim:Thing.name ; sh:minCount 2 .
                        ex:Shape a sh:NodeShape ; sh:targetClass cim:Thing ; sh:property ex:NameShape .
                        """;
        var file = addFile("shapes.ttl", shapes);
        var library = libraryFindingsOf(shapes);

        var findings = service.getConstraintsFileFindings("ws", file).findings();

        assertThat(library)
                .contains(SparqlValidationCode.CARDINALITY_INCOMPATIBLE_WITH_MULTIPLICITY);
        assertThat(findings)
                .extracting(ConstraintsFileFindingDTO::code)
                .doesNotContain("CARDINALITY_INCOMPATIBLE_WITH_MULTIPLICITY");
    }

    @Test
    void getConstraintsFileFindings_schemaThatIsNoCimProfile_isNamedAsSkipped() {
        addSchema();
        addSchema(
                "Plain",
                """
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                <http://example.org/vocab#Gadget> a rdfs:Class .
                """);
        var file =
                addFile(
                        "shapes.ttl",
                        HEAD
                                + """
                                ex:Shape a sh:NodeShape ; sh:targetClass <http://example.org/vocab#Gadget> .
                                """);

        var result = service.getConstraintsFileFindings("ws", file);

        assertThat(result.schemasChecked()).isTrue();
        assertThat(result.skippedSchemas()).containsExactly("Plain");
        assertThat(result.findings())
                .extracting(ConstraintsFileFindingDTO::code)
                .containsExactly("UNKNOWN_CLASS");
    }

    @Test
    void getConstraintsFileFindings_schemasCannotBeIndexed_reportsCheckFailedAndChecksTheSyntax() {
        var failing =
                new SchemaIndexCache() {
                    @Override
                    IndexedSchemas resolve(Lookup lookup) {
                        return new IndexedSchemas(
                                null, List.of(), new IllegalStateException("no index"));
                    }
                };
        service = new ConstraintsFileFindingsService(databasePort, failing);
        var file = addFile("shapes.ttl", HEAD + "ex:Shape a sh:NodeShape .\n");

        var result = service.getConstraintsFileFindings("ws", file);

        assertThat(result.schemasChecked()).isFalse();
        assertThat(result.findings())
                .extracting(ConstraintsFileFindingDTO::kind, ConstraintsFileFindingDTO::code)
                .containsExactly(tuple(FindingKind.SCHEMA, "CHECK_FAILED"));
    }

    @Test
    void getConstraintsFileFindings_textDoesNotParse_hasNoFindings() {
        var file = addFile("broken.ttl", "<urn:a> <urn:b>");

        var result = service.getConstraintsFileFindings("ws", file);

        assertThat(result.findings()).isEmpty();
    }

    @Test
    void getConstraintsFileFindings_unknownFile_throwsNotFound() {
        var unknown = UUID.randomUUID();

        assertThatThrownBy(() -> service.getConstraintsFileFindings("ws", unknown))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private String summary(ConstraintsFileFindingDTO finding) {
        return finding.code().equals("PREFIX_CONFLICT")
                ? "%s %s %d"
                        .formatted(
                                finding.code(),
                                finding.message().replaceAll(".*\"(.*\\.ttl)\".*", "$1"),
                                finding.line())
                : finding.code();
    }

    private void addSchema() {
        addSchema(SCHEMA);
    }

    private void addSchema(String schema) {
        addSchema("Test", schema);
    }

    private void addSchema(String name, String schema) {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            transaction.createGraph(name, RDFParser.fromString(schema, Lang.TURTLE).toGraph());
            transaction.commit("Added " + name);
        }
    }

    /** Returns the codes the library reports for shapes against the workspace's schemas. */
    private List<SparqlValidationCode> libraryFindingsOf(String shapes) throws Exception {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.READ)) {
            var copies =
                    transaction.schemaNames().stream()
                            .map(name -> GraphUtils.deepCopy(transaction.graph(name).getRdfGraph()))
                            .toList();
            var api = new SparqlValidationApi(CgmesSchemaLoader.indexFromGraphs(copies));
            var result =
                    api.validateShacl(
                            RDFParser.fromString(shapes, Lang.TURTLE).toGraph(),
                            api.schemaIndex().getAllProfiles());
            return result.shapeAnnotations().stream().map(a -> a.code()).toList();
        }
    }

    private UUID addFile(String name, String text) {
        var file = new ConstraintsFile(UUID.randomUUID(), name, text);
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            transaction.constraintsFiles().put(file.getId(), file);
            transaction.commit("Created " + name);
        }
        return file.getId();
    }
}
