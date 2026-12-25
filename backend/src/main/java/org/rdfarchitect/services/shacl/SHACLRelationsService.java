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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.riot.Lang;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.api.dto.shacl.ClassSHACLDTO;
import org.rdfarchitect.api.dto.shacl.FileClassRelationsDTO;
import org.rdfarchitect.api.dto.shacl.FilePropertyShapesDTO;
import org.rdfarchitect.api.dto.shacl.PropertySHACLDTO;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.services.shacl.profiles.WorkspaceProfiles;
import org.rdfarchitect.shacl.ClassShapeTargets;
import org.rdfarchitect.shacl.PropertyShapeToClassAssigner;
import org.rdfarchitect.shacl.SHACLFromCIMGenerator;
import org.rdfarchitect.shacl.SHACLShapesFetcher;
import org.rdfarchitect.shacl.dto.PropertyShape;
import org.rdfarchitect.shacl.dto.PropertyShapesWrapper;
import org.rdfarchitect.shacl.dto.SHACLToClassRelations;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Finds the SHACL shapes that mention a class or property, in each constraints file on its own and
 * in the shapes generated from the schema. Files are never merged, because shape IRIs of different
 * files may collide.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SHACLRelationsService implements SHACLGetClassRelationsUseCase, SHACLGetShapeUseCase {

    private final DatabasePort databasePort;

    /**
     * A constraints file that parses, with its graph as a model and the tokens of the schema's
     * profiles that name it.
     */
    private record ParsedFile(ConstraintsFile file, Model model, List<String> appliesVia) {

        String namespaces() {
            return prefixesAsTurtle(model);
        }

        Map<String, Integer> lines() {
            return TurtleSubjectLines.linesBySubject(file.text());
        }
    }

    @Override
    public ClassSHACLDTO getSHACLToClassRelations(GraphIdentifier graphIdentifier, UUID classUUID) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ontology = ontology(transaction, graphIdentifier);
            ontology.setNsPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()));
            var targets = ClassShapeTargets.of(ontology, classUUID);
            var custom =
                    parsedFiles(transaction, graphIdentifier.schemaName())
                            .map(
                                    parsed ->
                                            skipOnFailure(
                                                    parsed, () -> fileRelations(parsed, targets)))
                            .filter(Objects::nonNull)
                            .toList();
            var generated =
                    new SHACLFromCIMGenerator(ontology, SHACLExportService.SHACL_NAMESPACE, true)
                            .generateForClassOnly(classUUID);
            return new ClassSHACLDTO(custom, relations(generated, targets));
        }
    }

    @Override
    public PropertySHACLDTO getPropertySHACL(GraphIdentifier graphIdentifier, UUID propertyUUID) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ontology = ontology(transaction, graphIdentifier);
            var property = resourceOf(ontology, propertyUUID);
            var classUUID =
                    property.getPropertyResourceValue(RDFS.domain)
                            .getProperty(RDFA.uuid)
                            .getString();
            var inverseProperties =
                    ClassShapeTargets.inversePropertiesOf(ontology, property.getURI());
            var custom =
                    parsedFiles(transaction, graphIdentifier.schemaName())
                            .map(
                                    parsed ->
                                            skipOnFailure(
                                                    parsed,
                                                    () ->
                                                            filePropertyShapes(
                                                                    parsed,
                                                                    property.getURI(),
                                                                    inverseProperties)))
                            .filter(Objects::nonNull)
                            .toList();
            var generated =
                    new SHACLFromCIMGenerator(ontology, SHACLExportService.SHACL_NAMESPACE, true)
                            .generateForClassOnly(UUID.fromString(classUUID));
            return new PropertySHACLDTO(
                    custom,
                    new SHACLShapesFetcher(generated)
                            .getPropertyShapesOfProperty(property.getURI(), inverseProperties));
        }
    }

    /** Returns the file's shapes that mention the property, {@code null} if there are none. */
    private static FilePropertyShapesDTO filePropertyShapes(
            ParsedFile parsed, String propertyUri, Set<String> inverseProperties) {
        var shapes =
                new SHACLShapesFetcher(parsed.model())
                        .getPropertyShapesOfProperty(propertyUri, inverseProperties);
        if (shapes.isEmpty()) {
            return null;
        }
        setLines(shapes, parsed.lines());
        return new FilePropertyShapesDTO(
                parsed.file().getId(),
                parsed.file().getName(),
                parsed.namespaces(),
                shapes,
                parsed.appliesVia());
    }

    /** Returns the file's shapes that mention the class, {@code null} if there are none. */
    private static FileClassRelationsDTO fileRelations(
            ParsedFile parsed, ClassShapeTargets targets) {
        var relations = relations(parsed.model(), targets);
        if (relations.getNodeShapes().isEmpty()
                && relations.getPropertyShapes().isEmpty()
                && relations.getDerivedPropertyShapes().isEmpty()) {
            return null;
        }
        var lines = parsed.lines();
        relations.getNodeShapes().forEach(shape -> shape.setLine(lines.get(shape.getId())));
        Stream.of(relations.getPropertyShapes(), relations.getDerivedPropertyShapes())
                .flatMap(List::stream)
                .map(PropertyShapesWrapper::getPropertyShapes)
                .forEach(shapes -> setLines(shapes, lines));
        return new FileClassRelationsDTO(
                parsed.file().getId(),
                parsed.file().getName(),
                relations.getNamespaces(),
                relations.getNodeShapes(),
                relations.getPropertyShapes(),
                relations.getDerivedPropertyShapes(),
                parsed.appliesVia());
    }

    /**
     * Returns what {@code read} finds in one file, or {@code null} if it fails on that file, so
     * that one file the dialog code cannot handle does not hide the other files and the generated
     * shapes.
     */
    private static <T> T skipOnFailure(ParsedFile parsed, Supplier<T> read) {
        try {
            return read.get();
        } catch (RuntimeException e) {
            log.warn("Skipped the constraints file '{}' in a dialog.", parsed.file().getName(), e);
            return null;
        }
    }

    private static SHACLToClassRelations relations(Model shacl, ClassShapeTargets targets) {
        var assigner = new PropertyShapeToClassAssigner(shacl, targets);
        return SHACLToClassRelations.builder()
                .namespaces(prefixesAsTurtle(shacl))
                .nodeShapes(
                        new SHACLShapesFetcher(shacl).getNodeShapesOfClass(targets.target().uri()))
                .propertyShapes(assigner.getPropertyShapes())
                .derivedPropertyShapes(assigner.getDerivedPropertyShapes())
                .build();
    }

    private static String prefixesAsTurtle(Model model) {
        var prefixes = ModelFactory.createDefaultModel().setNsPrefixes(model);
        var out = new ByteArrayOutputStream();
        prefixes.write(out, Lang.TTL.getName());
        return out.toString(StandardCharsets.UTF_8);
    }

    private static void setLines(List<PropertyShape> shapes, Map<String, Integer> lines) {
        shapes.forEach(shape -> shape.setLine(lines.get(shape.getId())));
    }

    /** The files that parse, those that apply to the schema first, then ordered by name. */
    private static Stream<ParsedFile> parsedFiles(
            WorkspaceTransaction transaction, String schemaName) {
        var tokensByFile = WorkspaceProfiles.tokensByFile(transaction, schemaName);
        return transaction.constraintsFiles().values().stream()
                .sorted(
                        Comparator.comparing(
                                        (ConstraintsFile file) ->
                                                !tokensByFile.containsKey(file.getId()))
                                .thenComparing(ConstraintsFile::getName))
                .map(
                        file ->
                                new ParsedFile(
                                        file,
                                        modelOf(transaction, file),
                                        tokensByFile.getOrDefault(file.getId(), List.of())))
                .filter(parsed -> parsed.model() != null);
    }

    private static Model modelOf(WorkspaceTransaction transaction, ConstraintsFile file) {
        var graph = transaction.constraintsGraph(file);
        return graph == null ? null : ModelFactory.createModelForGraph(graph);
    }

    private static Model ontology(
            WorkspaceTransaction transaction, GraphIdentifier graphIdentifier) {
        return ModelFactory.createModelForGraph(
                transaction.graph(graphIdentifier.schemaName()).getRdfGraph());
    }

    private static Resource resourceOf(Model ontology, UUID uuid) {
        return ontology.listSubjectsWithProperty(RDFA.uuid, uuid.toString()).next();
    }
}
