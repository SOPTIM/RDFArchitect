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

package org.rdfarchitect.services.update.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.services.update.graph.PrefixScanner.Content;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

class PrefixScannerTest {

    private static final Path ENTSOE = Path.of("../external/entsoe");

    @ParameterizedTest
    @ValueSource(
            strings = {
                "CGMES-AP/CGMES/RDFS",
                "CGMES-AP/CGMES/RDFS_Beta_501_Ed2_CD",
                "CGMES-AP/CGMES/SHACL",
                "CGMES-AP/CGMES/PROF",
                "NC-AP/NCP/RDFS",
                "NC-AP/NCP/SHACL",
                "NC-AP/NCP/PROF",
                "cgmes-v2-4/CGMES/Original/RDFS",
                "cgmes-v2-4/CGMES/Enhanced/SHACL"
            })
    void scan_officialFiles_tellsSchemasFromConstraints(String folder) throws IOException {
        try (var paths = Files.walk(ENTSOE.resolve(folder))) {
            var files = paths.filter(path -> RDFFileLanguages.of(path.toString()) != null).toList();

            assertThat(files)
                    .isNotEmpty()
                    .allSatisfy(
                            path -> {
                                var name = path.getFileName().toString();
                                var file =
                                        new MockMultipartFile(
                                                "files", name, null, Files.readAllBytes(path));
                                var scanned = PrefixScanner.scan(name, file);
                                assertThat(scanned.readable()).isTrue();
                                assertThat(scanned.content())
                                        .isEqualTo(
                                                path.toString().matches(".*(SHACL|PROF).*")
                                                        ? Content.CONSTRAINTS
                                                        : Content.SCHEMA);
                            });
        }
    }

    @ParameterizedTest
    @CsvSource({
        "ex:o a prof:Profile ; prof:hasToken 'EQ' ., CONSTRAINTS",
        "ex:o a prof:Profile . ex:A a rdfs:Class ., SCHEMA",
        "ex:o a prof:Profile . ex:p a rdf:Property ., SCHEMA",
        "ex:o a prof:Profile . ex:Package a cims:ClassCategory ., SCHEMA",
        "ex:Package a cims:ClassCategory ., SCHEMA",
        "ex:o a owl:Ontology ., CONSTRAINTS"
    })
    void scan_profileTypeAndShaclPrefix_countOnlyWithoutSchemaStatements(
            String statements, Content expected) {
        var turtle =
                """
                @prefix rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix owl:  <http://www.w3.org/2002/07/owl#> .
                @prefix cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
                @prefix prof: <http://www.w3.org/ns/dx/prof/> .
                @prefix sh:   <http://www.w3.org/ns/shacl#> .
                @prefix ex:   <http://example.com/> .
                %s
                """
                        .formatted(statements);

        assertThat(PrefixScanner.scan("file.ttl", file("file.ttl", turtle)).content())
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "rdfs:Datatype",
                "owl:AnnotationProperty",
                "owl:FunctionalProperty",
                "owl:DeprecatedClass"
            })
    void scan_schemaTypeNextToAShape_holdsBoth(String type) {
        var turtle =
                """
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix owl:  <http://www.w3.org/2002/07/owl#> .
                @prefix sh:   <http://www.w3.org/ns/shacl#> .
                @prefix ex:   <http://example.com/> .
                ex:o a owl:Ontology .
                ex:S a sh:NodeShape .
                ex:x a %s .
                """
                        .formatted(type);

        assertThat(PrefixScanner.scan("file.ttl", file("file.ttl", turtle)).content())
                .isEqualTo(Content.SCHEMA_AND_CONSTRAINTS);
    }

    @ParameterizedTest
    @CsvSource({
        "ex:A a rdfs:Class ., SCHEMA",
        "{ ex:A a rdfs:Class . }, SCHEMA",
        "ex:S a sh:NodeShape ., CONSTRAINTS"
    })
    void scan_trigWithShaclPrefix_countsTheStatementsOfTheDefaultGraph(
            String statements, Content expected) {
        var trig =
                """
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix sh:   <http://www.w3.org/ns/shacl#> .
                @prefix ex:   <http://example.com/> .
                %s
                """
                        .formatted(statements);

        assertThat(PrefixScanner.scan("file.trig", file("file.trig", trig)).content())
                .isEqualTo(expected);
    }

    @Test
    void scan_turtle_readsEveryPrefixDeclaration() {
        var turtle =
                """
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix cim:  <http://iec.ch/TC57/2013/CIM-schema-cim16#> .

                cim:Gadget a rdfs:Class .
                """;

        var scanned = PrefixScanner.scan("schema.ttl", file("schema.ttl", turtle));

        assertThat(scanned.fileName()).isEqualTo("schema.ttl");
        assertThat(scanned.prefixes())
                .contains(entry("cim", "http://iec.ch/TC57/2013/CIM-schema-cim16#"));
    }

    @Test
    void scan_rdfXml_readsTheNamespaceDeclarationsOfTheDocument() {
        var rdfXml =
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                         xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
                         xmlns:cim="http://iec.ch/TC57/2013/CIM-schema-cim16#">
                  <rdfs:Class rdf:about="http://iec.ch/TC57/2013/CIM-schema-cim16#Gadget"/>
                </rdf:RDF>
                """;

        var scanned = PrefixScanner.scan("schema.rdf", file("schema.rdf", rdfXml));

        assertThat(scanned.prefixes())
                .contains(entry("cim", "http://iec.ch/TC57/2013/CIM-schema-cim16#"));
    }

    @Test
    void scan_fileBreakingHalfWay_isUnreadableAndBringsNoPrefixes() {
        var broken =
                """
                @prefix cim: <http://iec.ch/TC57/2013/CIM-schema-cim16#> .
                this is not turtle
                """;

        var scanned = PrefixScanner.scan("broken.ttl", file("broken.ttl", broken));

        assertThat(scanned.readable()).isFalse();
        assertThat(scanned.prefixes()).isEmpty();
    }

    @Test
    void scan_fileWithoutPrefixes_isEmpty() {
        var turtle =
                """
                <http://example.com#Gadget> a <http://www.w3.org/2000/01/rdf-schema#Class> .
                """;

        var scanned = PrefixScanner.scan("plain.ttl", file("plain.ttl", turtle));

        assertThat(scanned.prefixes()).isEmpty();
    }

    private MockMultipartFile file(String fileName, String content) {
        return new MockMultipartFile(
                "files", fileName, "text/turtle", content.getBytes(StandardCharsets.UTF_8));
    }
}
