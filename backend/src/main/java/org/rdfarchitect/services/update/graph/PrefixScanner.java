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

import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.system.StreamRDFBase;
import org.apache.jena.shacl.vocabulary.SHACL;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.vocabulary.OWL2;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Reads the namespace prefixes a file declares, and whether it holds a schema or constraints,
 * without building a graph from it. The import has to know every prefix of every file before it
 * stores the first one, and holding all parsed graphs until then would cost far more memory than
 * the prefixes do.
 */
final class PrefixScanner {

    private static final Logger logger = LoggerFactory.getLogger(PrefixScanner.class);

    private PrefixScanner() {}

    /** What the import stores a file as. */
    enum Content {
        SCHEMA,
        CONSTRAINTS,
        SCHEMA_AND_CONSTRAINTS;

        boolean hasSchema() {
            return this != CONSTRAINTS;
        }

        boolean hasConstraints() {
            return this != SCHEMA;
        }
    }

    /**
     * The prefixes one file of the import declares.
     *
     * @param fileName the file, for a zip entry the name of the entry
     * @param prefixes prefix (without a trailing colon) to namespace URI, in declaration order
     * @param readable whether the import can store the file: it parses, or it is Turtle that holds
     *     constraints only, which is stored as text with its parse error
     * @param content what the file holds, as far as it could be read
     */
    record ScannedFile(
            String fileName, Map<String, String> prefixes, boolean readable, Content content) {}

    /**
     * Scans a single file. The scan parses the whole file, so a file it cannot read is one the
     * import cannot read either.
     */
    static ScannedFile scan(String fileName, MultipartFile file) {
        var collector = new Collector();
        var lang = languageOf(fileName);
        try (var inputStream = file.getInputStream()) {
            RDFParser.source(inputStream).lang(lang).parse(collector);
        } catch (IOException | RuntimeException exception) {
            logger.warn("Unable to read '{}': {}", fileName, exception.getMessage());
            var content = collector.content();
            var storedAsText = lang.equals(Lang.TURTLE) && !content.hasSchema();
            return new ScannedFile(fileName, Map.of(), storedAsText, content);
        }
        return new ScannedFile(fileName, collector.prefixes, true, collector.content());
    }

    /** Mirrors how the import itself picks the language, which defaults to RDF/XML. */
    static Lang languageOf(String fileName) {
        return Objects.requireNonNullElse(RDFFileLanguages.of(fileName), Lang.RDFXML);
    }

    private static final class Collector extends StreamRDFBase {

        /** The type of a profile in a PROF file, which lists the SHACL files of the profile. */
        private static final String PROFILE_TYPE = "http://www.w3.org/ns/dx/prof/Profile";

        private final Map<String, String> prefixes = new LinkedHashMap<>();
        private boolean schema;
        private boolean constraints;
        private boolean profile;

        /** Lets the last declaration win, as it would when parsing the file into a graph. */
        @Override
        public void prefix(String prefix, String iri) {
            prefixes.put(prefix, iri);
        }

        @Override
        public void triple(Triple triple) {
            constraints |= triple.getPredicate().getURI().startsWith(SHACL.getURI());
            if (triple.getPredicate().equals(RDF.type.asNode()) && triple.getObject().isURI()) {
                var type = triple.getObject().getURI();
                schema |= isSchemaType(type);
                constraints |= type.startsWith(SHACL.getURI());
                profile |= type.equals(PROFILE_TYPE);
            }
        }

        /** Leaves out the type of an ontology header, which SHACL files have too. */
        private static boolean isSchemaType(String type) {
            return type.equals(RDF.Property.getURI())
                    || type.equals(CIMS.classCategory.getURI())
                    || type.startsWith(RDFS.getURI())
                    || (type.startsWith(OWL2.getURI()) && !type.equals(OWL2.Ontology.getURI()));
        }

        /**
         * Counts the default graph of a TriG or N-Quads file, which the parser hands over as quads.
         */
        @Override
        public void quad(Quad quad) {
            if (quad.isDefaultGraph()) {
                triple(quad.asTriple());
            }
        }

        /**
         * A schema may be typed as a profile in its header, and the official RDFS files declare the
         * SHACL prefix. So both count only in a file without any schema statement, such as a PROF
         * file or one that only imports other SHACL files.
         */
        private Content content() {
            if (schema) {
                return constraints ? Content.SCHEMA_AND_CONSTRAINTS : Content.SCHEMA;
            }
            return constraints || profile || prefixes.containsValue(SHACL.getURI())
                    ? Content.CONSTRAINTS
                    : Content.SCHEMA;
        }
    }
}
