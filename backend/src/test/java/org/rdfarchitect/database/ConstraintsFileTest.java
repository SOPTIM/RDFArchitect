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

package org.rdfarchitect.database;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.rdfarchitect.database.ConstraintsFile.ParseError;

import java.util.UUID;
import java.util.stream.Stream;

class ConstraintsFileTest {

    private static final UUID ID = UUID.randomUUID();

    /** What a text gets that ends where Jena fails to format its own message. */
    private static final ParseError CUT_OFF =
            new ParseError(
                    -1,
                    -1,
                    "The parser stopped without a reason. The text may end in the middle of a"
                            + " term.");

    @Test
    void constructor_turtleWithByteOrderMarkAndCrlf_keepsTextHashesItsUtf8BytesAndParses() {
        var text = "\uFEFF@prefix ex: <http://example.org/> .\r\nex:ä ex:b ex:c .\r\n";

        var file = new ConstraintsFile(ID, "EQ.ttl", text);

        assertThat(file.text()).isEqualTo(text);
        assertThat(file.getParseError()).isNull();
        assertThat(file.getRevision())
                .isEqualTo("f9024f376f91b0d5cb90fab1a3f7339a1c0e6a9b2d7647e1485df080bb11a691");
    }

    static Stream<Arguments> texts() {
        return Stream.of(
                Arguments.of("@prefix ex: <http://example.org/> .\nex:a ex:b ex:c .\n", null),
                Arguments.of("<a> <b> <c> .\n@base <http://example.org/> .\n<a> <b> <c> .", null),
                Arguments.of("ex:a ex:b ex:c .", new ParseError(1, 1, "Undefined prefix: ex")),
                Arguments.of(
                        "@prefix ex: <http://example.org/> .\nex:a ex:b .\n",
                        new ParseError(2, 11, "Unrecognized (expected an RDF Term): [DOT]")),
                Arguments.of(
                        "@base <http://example.org:8o80/> .\n<a> <b> <c> .\n",
                        new ParseError(-1, -1, "<http://example.org:8o80/> : Bad port")),
                Arguments.of("<urn:a> <urn:b> \"c\"^^", CUT_OFF),
                Arguments.of("@prefix ex: <http://example.org/> .\nex:a ex:b ex:c%2", CUT_OFF));
    }

    @ParameterizedTest
    @MethodSource("texts")
    void constructor_text_reportsWhereItStopsParsing(String text, ParseError expected) {
        assertThat(new ConstraintsFile(ID, "EQ.ttl", text).getParseError()).isEqualTo(expected);
    }

    @Test
    void withName_newName_sharesTextButDiffersFromTheOriginal() {
        var file = new ConstraintsFile(ID, "a.ttl", "# a");

        var renamed = file.withName("b.ttl");

        assertThat(renamed.getRevision()).isEqualTo(file.getRevision());
        assertThat(renamed.text()).isEqualTo("# a");
        assertThat(renamed).isNotEqualTo(file).isEqualTo(new ConstraintsFile(ID, "b.ttl", "# a"));
    }
}
