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

package org.rdfarchitect.services.git.exporting;

import lombok.experimental.UtilityClass;

import org.apache.jena.riot.Lang;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.rdf.RDFFileLanguages;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;

/** The parts of an RDFS file that are not in its graph: the license text and the line layout. */
@UtilityClass
class SchemaFileLayout {

    private static final Pattern BLANK_NODE = Pattern.compile("_:[\\w-]+|rdf:nodeID=\"[^\"]*\"");

    /**
     * Returns the comments before the first statement, with a line break at the end, or an empty
     * text if there are none.
     */
    String licenseText(GitFile file) {
        var lang = RDFFileLanguages.of(file.name());
        if (Lang.RDFXML.equals(lang)) {
            return xmlComments(file.content());
        }
        if (Lang.TURTLE.equals(lang) || Lang.NTRIPLES.equals(lang)) {
            var comments =
                    text(file.content())
                            .lines()
                            .takeWhile(line -> line.isBlank() || line.startsWith("#"))
                            .collect(Collectors.joining("\n"))
                            .strip();
            return comments.isEmpty() ? "" : comments + "\n\n";
        }
        return "";
    }

    /**
     * Returns whether two files have the same lines. Ignores their order and the names of blank
     * nodes, because both can change each time a graph with blank nodes is written.
     */
    boolean hasSameLines(GitFile first, GitFile second) {
        return comparableLines(first).equals(comparableLines(second));
    }

    private List<String> comparableLines(GitFile file) {
        return text(file.content())
                .lines()
                .map(line -> BLANK_NODE.matcher(line).replaceAll("_:"))
                .sorted()
                .toList();
    }

    private String xmlComments(byte[] content) {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        var comments = new StringBuilder();
        try {
            var reader = factory.createXMLStreamReader(new ByteArrayInputStream(content));
            for (var event = reader.next();
                    event != XMLStreamConstants.START_ELEMENT;
                    event = reader.next()) {
                if (event == XMLStreamConstants.COMMENT) {
                    comments.append("<!--").append(reader.getText()).append("-->\n");
                }
            }
        } catch (XMLStreamException _) {
            // The comments before the invalid part are still valid.
        }
        return comments.toString();
    }

    private String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }
}
