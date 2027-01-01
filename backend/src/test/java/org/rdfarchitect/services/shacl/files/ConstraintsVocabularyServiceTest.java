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
import static org.assertj.core.api.Assertions.tuple;

import org.apache.jena.shacl.vocabulary.SHACL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO.TermKind;
import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO.VocabularyTermDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.services.update.graph.GraphImportListener;
import org.rdfarchitect.services.update.graph.ImportGraphsService;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

class ConstraintsVocabularyServiceTest {

    private static final String PREFIXES =
            """
            @prefix ex: <http://example.org/schema#> .
            @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
            """;

    private DatabasePort databasePort;
    private ConstraintsVocabularyService service;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset("ws");
        service = new ConstraintsVocabularyService(databasePort);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void getConstraintsVocabulary_schemaWithoutProfile_listsItsTermsByKind() {
        importSchema(
                "Plain",
                """
                ex:Breaker a rdfs:Class ; rdfs:label "Breaker"@en ; rdfs:comment "A <i>switch</i>." .
                ex:Breaker.open a rdf:Property ; rdfs:domain ex:Breaker .
                ex:Phase a rdfs:Class ; cims:stereotype <http://iec.ch/TC57/NonStandard/UML#enumeration> .
                ex:Phase.A a ex:Phase ; rdfs:label "A"@en .
                """);

        var plain = service.getConstraintsVocabulary("ws").schemas().indexOf("Plain");

        assertThat(terms("http://example.org/schema#"))
                .containsExactlyInAnyOrder(
                        term("Breaker", TermKind.CLASS, "Breaker", "A <i>switch</i>.", plain),
                        term("Breaker.open", TermKind.PROPERTY, null, null, plain),
                        term("Phase", TermKind.CLASS, null, null, plain),
                        term("Phase.A", TermKind.ENUM_ENTRY, "A", null, plain));
    }

    @Test
    void getConstraintsVocabulary_termInTwoSchemas_mergesByNameOrder() {
        importSchema("B", "ex:Breaker a rdfs:Class ; rdfs:label \"B\" ; rdfs:comment \"From B\" .");
        importSchema("A", "ex:Breaker a rdfs:Class ; rdfs:label \"A\" .");

        assertThat(service.getConstraintsVocabulary("ws").schemas()).containsExactly("A", "B");
        assertThat(terms("http://example.org/schema#"))
                .containsExactly(term("Breaker", TermKind.CLASS, "A", "From B", 0, 1));
    }

    @Test
    void getConstraintsVocabulary_emptyWorkspace_listsShaclTerms() {
        var shaclTerms = terms(SHACL.getURI());

        assertThat(shaclTerms)
                .extracting(VocabularyTermDTO::iri, VocabularyTermDTO::kind)
                .contains(
                        tuple(SHACL.NodeShape.getURI(), TermKind.CLASS),
                        tuple(SHACL.path.getURI(), TermKind.PROPERTY),
                        tuple(SHACL.Violation.getURI(), TermKind.INDIVIDUAL));
        assertThat(shaclTerms).allSatisfy(term -> assertThat(term.schemas()).isEmpty());
    }

    private List<VocabularyTermDTO> terms(String namespace) {
        return service.getConstraintsVocabulary("ws").terms().stream()
                .filter(term -> term.iri().startsWith(namespace))
                .toList();
    }

    private static VocabularyTermDTO term(
            String name, TermKind kind, String label, String comment, Integer... schemas) {
        return new VocabularyTermDTO(
                "http://example.org/schema#" + name, kind, label, comment, List.of(schemas));
    }

    private void importSchema(String name, String turtle) {
        var file =
                new MockMultipartFile(
                        "files",
                        name + ".ttl",
                        "text/turtle",
                        (PREFIXES + turtle).getBytes(StandardCharsets.UTF_8));
        new ImportGraphsService(databasePort)
                .importGraphs("ws", List.of(file), List.of(name), GraphImportListener.NOOP);
    }
}
