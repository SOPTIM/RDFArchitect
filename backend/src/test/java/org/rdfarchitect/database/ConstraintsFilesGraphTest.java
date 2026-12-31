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
import static org.assertj.core.api.Assertions.tuple;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.StringWriter;
import java.util.List;
import java.util.UUID;

class ConstraintsFilesGraphTest {

    private static final String VALID =
            "<urn:uuid:00000000-0000-0000-0000-000000000001> f:name \"valid.ttl\" ; f:text \"\" .";

    @Test
    void read_writtenAndTransferredFiles_returnsTheSameFiles() {
        var files =
                List.of(
                        new ConstraintsFile(
                                UUID.randomUUID(),
                                "crlf.ttl",
                                "@prefix ex: <http://example.org/> .\r\nex:a ex:b ex:c .\r\n"),
                        new ConstraintsFile(UUID.randomUUID(), "broken.ttl", "ex:a ex:b"));

        var transferred = transfer(ConstraintsFilesGraph.write(files));
        var read = ConstraintsFilesGraph.read(transferred);

        assertThat(read).containsExactlyInAnyOrderElementsOf(files);
        assertThat(read)
                .filteredOn(file -> file.getName().equals("crlf.ttl"))
                .singleElement()
                .satisfies(file -> assertThat(file.text()).isEqualTo(files.getFirst().text()));
        assertThat(read)
                .filteredOn(file -> file.getName().equals("broken.ttl"))
                .singleElement()
                .satisfies(file -> assertThat(file.getParseError()).isNotNull());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "no urn:uuid subject | <urn:x:2> f:name \"other.ttl\" ; f:text \"\" .",
                "two names | <urn:uuid:00000000-0000-0000-0000-000000000002> f:name \"a.ttl\", \"b.ttl\" ; f:text \"\" .",
                "no text | <urn:uuid:00000000-0000-0000-0000-000000000002> f:name \"other.ttl\" .",
                "language-tagged name | <urn:uuid:00000000-0000-0000-0000-000000000002> f:name \"other.ttl\"@en ; f:text \"\" .",
                "invalid name | <urn:uuid:00000000-0000-0000-0000-000000000002> f:name \"a/b.ttl\" ; f:text \"\" .",
                "name taken | <urn:uuid:00000000-0000-0000-0000-000000000002> f:name \"valid.ttl\" ; f:text \"\" .",
            })
    void read_invalidEntry_skipsItAndReadsTheOthers(String description, String entry) {
        var model = turtle(VALID + "\n" + entry);

        var read = ConstraintsFilesGraph.read(model);

        assertThat(read)
                .extracting(file -> file.getId().toString(), ConstraintsFile::getName)
                .containsExactly(tuple("00000000-0000-0000-0000-000000000001", "valid.ttl"));
    }

    @Test
    void read_upperCaseUrnUuid_readsTheFile() {
        var model =
                turtle(
                        "<URN:UUID:0000000A-0000-0000-0000-00000000000B> f:name \"upper.ttl\" ;"
                                + " f:text \"\" .");

        var read = ConstraintsFilesGraph.read(model);

        assertThat(read)
                .extracting(file -> file.getId().toString(), ConstraintsFile::getName)
                .containsExactly(tuple("0000000a-0000-0000-0000-00000000000b", "upper.ttl"));
    }

    @Test
    void read_oneIdInTwoSpellings_readsOneFile() {
        var model =
                turtle(
                        "<urn:uuid:0000000a-0000-0000-0000-00000000000b> f:name \"lower.ttl\" ;"
                                + " f:text \"\" .\n"
                                + "<urn:uuid:0000000A-0000-0000-0000-00000000000B> f:name"
                                + " \"upper.ttl\" ; f:text \"\" .");

        var read = ConstraintsFilesGraph.read(model);

        assertThat(read).hasSize(1);
    }

    private static Model transfer(Model model) {
        var out = new StringWriter();
        RDFDataMgr.write(out, model, Lang.NTRIPLES);
        return turtle(out.toString());
    }

    private static Model turtle(String text) {
        var model = ModelFactory.createDefaultModel();
        RDFParser.fromString(
                        "@prefix f: <" + ConstraintsFilesGraph.IRI + "#> .\n" + text, Lang.TURTLE)
                .parse(model);
        return model;
    }
}
