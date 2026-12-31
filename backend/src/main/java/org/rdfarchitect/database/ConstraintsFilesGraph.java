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

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The reserved graph a stored dataset keeps its constraints files in, so that a share link carries
 * them. Each file is the resource {@code <urn:uuid:{id}>} with its name and text as {@code
 * xsd:string} literals. The graph is never a schema.
 */
@Slf4j
@UtilityClass
public class ConstraintsFilesGraph {

    public static final String IRI = "urn:rdfarchitect:shacl-files";

    private static final Property NAME = ResourceFactory.createProperty(IRI + "#name");

    private static final Property TEXT = ResourceFactory.createProperty(IRI + "#text");

    private static final String FILE_PREFIX = "urn:uuid:";

    /**
     * Returns the reserved graph holding the given files.
     *
     * @param files the files to write
     * @return a model with one resource per file
     */
    public static Model write(Collection<ConstraintsFile> files) {
        var model = ModelFactory.createDefaultModel();
        for (var file : files) {
            model.createResource(FILE_PREFIX + file.getId())
                    .addProperty(NAME, file.getName(), XSDDatatype.XSDstring)
                    .addProperty(TEXT, file.text(), XSDDatatype.XSDstring);
        }
        return model;
    }

    /**
     * Reads the files of a reserved graph. A resource that does not make one valid file is skipped
     * and logged: a subject that is no {@code urn:uuid:} IRI in either case, not exactly one name
     * and one text, a literal that is no {@code xsd:string}, an invalid name, or an id or a name
     * already taken. A text that does not parse is read with its parse error.
     *
     * @param model the reserved graph
     * @return the files, ordered by name
     */
    public static List<ConstraintsFile> read(Model model) {
        var files = new ArrayList<ConstraintsFile>();
        var ids = new HashSet<UUID>();
        var names = new HashSet<String>();
        model.listSubjects().toList().stream()
                .sorted(Comparator.comparing(Resource::toString))
                .forEach(
                        subject ->
                                readFile(subject)
                                        .filter(file -> isFirstWithItsIdAndName(file, ids, names))
                                        .ifPresent(files::add));
        files.sort(Comparator.comparing(ConstraintsFile::getName));
        return files;
    }

    private static Optional<ConstraintsFile> readFile(Resource subject) {
        var id = idOf(subject);
        var name = onlyString(subject, NAME);
        var text = onlyString(subject, TEXT);
        if (id == null || name == null || text == null || !SchemaNames.isValid(name)) {
            log.warn(
                    "Skipped the constraints file {} of a stored dataset: not a valid file.",
                    subject);
            return Optional.empty();
        }
        return Optional.of(new ConstraintsFile(id, name, text));
    }

    private static boolean isFirstWithItsIdAndName(
            ConstraintsFile file, Set<UUID> ids, Set<String> names) {
        if (ids.contains(file.getId())) {
            log.warn(
                    "Skipped the constraints file '{}' of a stored dataset: the id {} is taken.",
                    file.getName(),
                    file.getId());
            return false;
        }
        if (names.contains(file.getName())) {
            log.warn(
                    "Skipped the constraints file {} of a stored dataset: the name '{}' is taken.",
                    file.getId(),
                    file.getName());
            return false;
        }
        ids.add(file.getId());
        names.add(file.getName());
        return true;
    }

    /**
     * Returns the id of a {@code urn:uuid:} subject, whose scheme and hex digits may be upper case.
     */
    private static UUID idOf(Resource subject) {
        if (!subject.isURIResource()
                || !subject.getURI().regionMatches(true, 0, FILE_PREFIX, 0, FILE_PREFIX.length())) {
            return null;
        }
        var text = subject.getURI().substring(FILE_PREFIX.length());
        try {
            var id = UUID.fromString(text);
            return id.toString().equalsIgnoreCase(text) ? id : null;
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    private static String onlyString(Resource subject, Property property) {
        var values = subject.listProperties(property).mapWith(Statement::getObject).toList();
        if (values.size() != 1
                || !values.getFirst().isLiteral()
                || !XSDDatatype.XSDstring.getURI()
                        .equals(values.getFirst().asLiteral().getDatatypeURI())) {
            return null;
        }
        return values.getFirst().asLiteral().getString();
    }
}
