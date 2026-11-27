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

package org.rdfarchitect.shacl;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

class XSDDatatypeMapperAgainstEntsoeProfilesTest {

    private static final Path LIBRARY = Path.of("../external/entsoe-application-profiles-library");

    @Test
    void findMappedDatatype_everyOfficialPrimitive_returnsDatatype() throws IOException {
        var labels = new TreeSet<String>();
        try (var walk = Files.walk(LIBRARY)) {
            walk.filter(path -> path.toString().contains("RDFS"))
                    .filter(path -> path.toString().endsWith(".rdf"))
                    .forEach(path -> labels.addAll(primitiveLabels(path)));
        }

        // Fails if the walk or the stereotype filter finds nothing.
        assertThat(labels).contains("Float", "String");
        var unmapped =
                labels.stream()
                        .filter(label -> XSDDatatypeMapper.findMappedDatatype(label).isEmpty())
                        .toList();
        assertThat(unmapped).isEmpty();
    }

    private static Set<String> primitiveLabels(Path file) {
        var schema = RDFParser.source(file).lang(Lang.RDFXML).toModel();
        var labels = new TreeSet<String>();
        schema.listStatements(null, CIMS.stereotype, (RDFNode) null)
                .filterKeep(statement -> statement.getObject().toString().endsWith("Primitive"))
                .forEach(
                        statement -> {
                            var label = statement.getSubject().getProperty(RDFS.label);
                            if (label != null) {
                                labels.add(label.getString());
                            }
                        });
        return labels;
    }
}
