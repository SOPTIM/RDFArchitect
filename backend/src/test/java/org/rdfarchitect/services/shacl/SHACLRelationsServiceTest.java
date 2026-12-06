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

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.shacl.FilePropertyShapesDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.services.update.graph.GraphImportListener;
import org.rdfarchitect.services.update.graph.ImportGraphsService;
import org.rdfarchitect.shacl.dto.PropertyShape;
import org.rdfarchitect.shacl.dto.PropertyShapesWrapper;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

class SHACLRelationsServiceTest {

    private static final Path CGMES =
            Path.of("../external/entsoe-application-profiles-library/CGMES/CurrentRelease");
    private static final String SHAPES = "Topology-SHACL.ttl";

    private DatabasePort databasePort;
    private SHACLRelationsService service;
    private GraphIdentifier schema;
    private String shapesText;

    @BeforeEach
    void setUp() throws IOException {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset("ws");
        var rdfs =
                new MockMultipartFile(
                        "files",
                        "Topology.rdf",
                        "application/rdf+xml",
                        Files.readAllBytes(
                                CGMES.resolve("RDFS/61970-600-2_Topology-AP-Voc-RDFS2020.rdf")));
        var schemaName =
                new ImportGraphsService(databasePort)
                        .importGraphs("ws", List.of(rdfs), null, GraphImportListener.NOOP)
                        .importedSchemaNames()
                        .getFirst();
        schema = new GraphIdentifier("ws", schemaName);
        shapesText =
                Files.readString(
                        CGMES.resolve("SHACL/TTL/61970-600-2_Topology-AP-Con-Simple-SHACL.ttl"),
                        StandardCharsets.UTF_8);
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            for (var file :
                    List.of(
                            new ConstraintsFile(UUID.randomUUID(), SHAPES, shapesText),
                            new ConstraintsFile(UUID.randomUUID(), "broken.ttl", "<urn:a> <urn:b>"),
                            new ConstraintsFile(
                                    UUID.randomUUID(), "other.ttl", "<urn:a> <urn:b> <urn:c> ."))) {
                transaction.constraintsFiles().put(file.getId(), file);
            }
            transaction.commit("Added the files");
        }
        service = new SHACLRelationsService(databasePort);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void getSHACLToClassRelations_listsOnlyTheFilesThatMentionTheClass_withLines() {
        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.custom())
                .singleElement()
                .satisfies(
                        file -> {
                            assertThat(file.fileName()).isEqualTo(SHAPES);
                            assertThat(file.namespaces()).contains("http://www.w3.org/ns/shacl#");
                            assertLinesPointAtTheShapes(
                                    file.propertyShapes().stream()
                                            .map(PropertyShapesWrapper::getPropertyShapes)
                                            .flatMap(List::stream));
                        });
        assertThat(result.generated().getPropertyShapes()).isNotEmpty();
    }

    @Test
    void getPropertySHACL_listsOnlyTheFilesThatMentionTheProperty_withLines() {
        var groups =
                propertiesOf("TopologicalNode").stream()
                        .flatMap(
                                property ->
                                        service
                                                .getPropertySHACL(schema, property)
                                                .custom()
                                                .stream())
                        .toList();

        assertThat(groups)
                .isNotEmpty()
                .allSatisfy(group -> assertThat(group.fileName()).isEqualTo(SHAPES));
        assertLinesPointAtTheShapes(
                groups.stream().map(FilePropertyShapesDTO::propertyShapes).flatMap(List::stream));
    }

    private void assertLinesPointAtTheShapes(Stream<PropertyShape> shapes) {
        var lines = shapesText.lines().toList();
        var named = shapes.filter(shape -> !shape.getId().startsWith("_:")).toList();
        assertThat(named)
                .isNotEmpty()
                .allSatisfy(
                        shape -> {
                            var localName =
                                    shape.getId().substring(shape.getId().lastIndexOf('#') + 1);
                            assertThat(lines.get(shape.getLine() - 1))
                                    .doesNotStartWith(" ")
                                    .contains(localName);
                        });
    }

    private UUID uuidOf(String className) {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.READ)) {
            var model =
                    ModelFactory.createModelForGraph(
                            transaction.graph(schema.schemaName()).getRdfGraph());
            return UUID.fromString(
                    model.listSubjects()
                            .filterKeep(
                                    subject ->
                                            subject.isURIResource()
                                                    && subject.getURI().endsWith("#" + className))
                            .next()
                            .getProperty(RDFA.uuid)
                            .getString());
        }
    }

    private List<UUID> propertiesOf(String className) {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.READ)) {
            var model =
                    ModelFactory.createModelForGraph(
                            transaction.graph(schema.schemaName()).getRdfGraph());
            return model.listSubjectsWithProperty(RDFS.domain).toList().stream()
                    .filter(
                            property ->
                                    property.getPropertyResourceValue(RDFS.domain)
                                            .getURI()
                                            .endsWith("#" + className))
                    .map(property -> UUID.fromString(property.getProperty(RDFA.uuid).getString()))
                    .toList();
        }
    }
}
