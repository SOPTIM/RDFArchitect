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

package org.rdfarchitect.services.shacl;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.rdfarchitect.database.ConstraintsFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class TurtleSubjectLinesTest {

    private static final String EX = "http://example.org/";
    private static final String PREFIXES =
            "@prefix sh: <http://www.w3.org/ns/shacl#> .\n@prefix ex: <http://example.org/> .\n";
    private static final Path LIBRARY = Path.of("../external/entsoe-application-profiles-library");

    static Stream<Arguments> texts() {
        return Stream.of(
                Arguments.of(
                        "subjects after multi-line literals, comments and nested brackets",
                        PREFIXES
                                + "# ex:NotASubject a sh:NodeShape .\n"
                                + "ex:First sh:select \"\"\"\n  SELECT ?this { ?this ex:p \"a.\" . }\n\"\"\" .\n"
                                + "ex:Second sh:property [ sh:in ( \"a\" [ ex:r \"].\" ] ) ] .\n",
                        Map.of(EX + "First", 4, EX + "Second", 7)),
                Arguments.of(
                        "the first statement of a subject written twice",
                        PREFIXES + "ex:S a sh:NodeShape .\nex:T a sh:NodeShape .\nex:S ex:p 1 .\n",
                        Map.of(EX + "S", 3, EX + "T", 4)),
                Arguments.of(
                        "no blank nodes, no directives",
                        "PREFIX ex: <http://example.org/>\n_:b ex:p 1 .\n[ ex:p 2 ] .\nex:U ex:p 3 .\n",
                        Map.of(EX + "U", 4)),
                Arguments.of(
                        "full stops inside names and numbers",
                        PREFIXES + "ex:S sh:path ex:A.length ; ex:q 1.5 .\nex:T ex:p 1 .\n",
                        Map.of(EX + "S", 3, EX + "T", 4)),
                Arguments.of(
                        "a prefix bound again where it is used, a relative IRI as written, then against the base",
                        "@prefix ex: <http://a.example/> .\nex:S ex:p 1 .\n"
                                + "@prefix ex: <http://b.example/> .\nex:S ex:p 1 .\n<S> ex:p 1 .\n"
                                + "@base <http://c.example/> .\n<S> ex:p 1 .\n",
                        Map.of(
                                "http://a.example/S", 2,
                                "http://b.example/S", 4,
                                "S", 5,
                                "http://c.example/S", 7)),
                Arguments.of(
                        "lone carriage returns",
                        "@prefix ex: <http://example.org/> .\r# c\rex:S ex:p 1 .\r",
                        Map.of(EX + "S", 3)),
                Arguments.of(
                        "a leading byte order mark",
                        "\uFEFF<http://example.org/R> a <http://example.org/T> .\n"
                                + "PREFIX ex: <http://example.org/>\nex:S a ex:T .\n",
                        Map.of(EX + "R", 1, EX + "S", 3)),
                Arguments.of(
                        "nothing after a lexical error",
                        PREFIXES
                                + "ex:Before ex:p 1 .\nex:Broken ex:p \"no end\nex:After ex:p 1 .\n",
                        Map.of(EX + "Before", 3, EX + "Broken", 4)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("texts")
    void linesBySubject_turtle_returnsTheLineEachNamedSubjectStartsOn(
            String description, String turtle, Map<String, Integer> expected) {
        assertThat(TurtleSubjectLines.linesBySubject(turtle))
                .containsExactlyInAnyOrderEntriesOf(expected);
    }

    @Test
    void linesBySubject_officialFiles_giveEverySubjectTheLineWhereItIsWritten() throws IOException {
        var mismatches = new ArrayList<String>();
        try (var files = Files.walk(LIBRARY)) {
            for (var file : files.filter(path -> path.toString().endsWith(".ttl")).toList()) {
                var text = Files.readString(file, StandardCharsets.UTF_8);
                var model = ModelFactory.createDefaultModel();
                RDFParser.fromString(text, Lang.TURTLE)
                        .resolver(ConstraintsFile.iriResolver())
                        .parse(model);
                var subjects =
                        model.listSubjects().filterKeep(RDFNode::isURIResource).toList().stream()
                                .map(subject -> subject.getURI())
                                .collect(Collectors.toSet());
                var lines = TurtleSubjectLines.linesBySubject(text);
                var sourceLines = text.lines().toList();
                if (!lines.keySet().equals(subjects)) {
                    mismatches.add(file + ": not every subject has a line");
                }
                lines.forEach(
                        (subject, line) -> {
                            var localName =
                                    subject.substring(
                                            Math.max(
                                                            subject.lastIndexOf('#'),
                                                            subject.lastIndexOf('/'))
                                                    + 1);
                            if (!sourceLines.get(line - 1).contains(localName)) {
                                mismatches.add(file + ":" + line + " is not " + subject);
                            }
                        });
            }
        }

        assertThat(mismatches).isEmpty();
    }
}
