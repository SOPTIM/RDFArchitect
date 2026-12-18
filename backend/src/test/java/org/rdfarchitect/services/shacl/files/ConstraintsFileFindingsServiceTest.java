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

import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
                            assertThat(finding.line()).isBetween(11, 14);
                        });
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
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            transaction.createGraph("Test", RDFParser.fromString(SCHEMA, Lang.TURTLE).toGraph());
            transaction.commit("Added Test");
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
