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

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.sparql.graph.GraphWrapper;
import org.apache.jena.util.iterator.ExtendedIterator;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.rdfarchitect.api.dto.shacl.FileClassRelationsDTO;
import org.rdfarchitect.api.dto.shacl.FilePropertyShapesDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphContext;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.services.update.graph.GraphImportListener;
import org.rdfarchitect.services.update.graph.ImportGraphsService;
import org.rdfarchitect.shacl.dto.PropertyShape;
import org.rdfarchitect.shacl.dto.PropertyShapesWrapper;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.stream.Stream;

class SHACLRelationsServiceTest {

    private static final Path CGMES = Path.of("../external/entsoe/CGMES-AP/CGMES");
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
        schema = importSchema("61970-600-2_Topology-AP-Voc-RDFS2020.rdf");
        shapesText =
                Files.readString(
                        CGMES.resolve("SHACL/61970-600-2_Topology-AP-Con-Simple-SHACL.ttl"),
                        StandardCharsets.UTF_8);
        addFile(SHAPES, shapesText);
        addFile("broken.ttl", "<urn:a> <urn:b>");
        addFile("other.ttl", "<urn:a> <urn:b> <urn:c> .");
        service = new SHACLRelationsService(databasePort);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void getSHACLToClassRelations_listsOnlyTheFilesThatMentionTheClass_withLines() {
        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.files())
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
    void dialogs_compoundClass_showGeneratedConstraints() throws IOException {
        schema = importSchema("61970-600-2_GeographicalLocation-AP-Voc-RDFS2020.rdf");

        var classView = service.getSHACLToClassRelations(schema, uuidOf("StreetAddress"));
        var attributeView = service.getPropertySHACL(schema, uuidOf("StreetAddress.postalCode"));

        assertThat(classView.generated().getNodeShapes()).hasSize(1);
        assertThat(classView.generated().getPropertyShapes())
                .extracting(PropertyShapesWrapper::getLabel)
                .contains("StreetAddress.postalCode", "StreetAddress.streetDetail");
        assertThat(attributeView.generated())
                .extracting(PropertyShape::getId)
                .anyMatch(id -> id.endsWith("#StreetAddress.postalCode-datatype"));
    }

    @Test
    void getPropertySHACL_listsOnlyTheFilesThatMentionTheProperty_withLines() {
        var groups =
                propertiesOf("TopologicalNode").stream()
                        .flatMap(
                                property ->
                                        service.getPropertySHACL(schema, property).files().stream())
                        .toList();

        assertThat(groups)
                .isNotEmpty()
                .allSatisfy(group -> assertThat(group.fileName()).isEqualTo(SHAPES));
        assertLinesPointAtTheShapes(
                groups.stream().map(FilePropertyShapesDTO::propertyShapes).flatMap(List::stream));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "[ sh:path cim:TopologicalNode.ConnectivityNodeContainer ; sh:minCount 1 ]"
                        + " | TopologicalNode.ConnectivityNodeContainer",
                "[ a sh:PropertyShape ; sh:path cim:TopologicalNode.BaseVoltage ],"
                        + " [ sh:path cim:TopologicalNode.ConnectivityNodeContainer ; sh:minCount 1 ]"
                        + " | TopologicalNode.BaseVoltage, TopologicalNode.ConnectivityNodeContainer",
            })
    void getSHACLToClassRelations_blankNodePropertyShapes_showsThemWithoutLines(
            String propertyShapes, String labels) {
        addFile(
                "inline.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:inline> a sh:NodeShape ;
                    sh:targetClass cim:TopologicalNode ;
                    sh:property %s .
                """
                        .formatted(propertyShapes));

        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.files())
                .extracting(FileClassRelationsDTO::fileName)
                .containsExactly(SHAPES, "inline.ttl");
        assertThat(result.files().getLast().propertyShapes())
                .extracting(PropertyShapesWrapper::getLabel)
                .containsExactlyInAnyOrder(labels.split(", "));
        assertThat(result.files().getLast().propertyShapes())
                .flatExtracting(PropertyShapesWrapper::getPropertyShapes)
                .allSatisfy(
                        shape -> {
                            assertThat(shape.getLine()).isNull();
                            assertThat(shape.getTriples()).contains("sh:path");
                        });
    }

    @ParameterizedTest
    @CsvSource({
        "cim:TopologicalNode.ConnectivityNodeContainer, false",
        "cim:IdentifiedObject.name, true",
    })
    void getSHACLToClassRelations_untypedPropertyShapeWithoutTargetClass_listsItLikeThePropertyView(
            String path, boolean inherited) {
        addFile(
                "subjects.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:required> a sh:NodeShape ;
                    sh:targetSubjectsOf cim:TopologicalNode.BaseVoltage ;
                    sh:property [ sh:path %s ; sh:minCount 1 ] .
                """
                        .formatted(path));

        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.files())
                .filteredOn(file -> file.fileName().equals("subjects.ttl"))
                .singleElement()
                .satisfies(
                        file ->
                                assertThat(
                                                inherited
                                                        ? file.derivedPropertyShapes()
                                                        : file.propertyShapes())
                                        .extracting(PropertyShapesWrapper::getLabel)
                                        .containsExactly(path.substring("cim:".length())));
    }

    @Test
    void getSHACLToClassRelations_closedShapeListingAllowedProperties_leavesOutTheBarePaths() {
        addFile(
                "closed.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:allowed> a sh:NodeShape ;
                    sh:targetClass cim:TopologicalNode ;
                    sh:closed true ;
                    sh:property [ sh:path cim:TopologicalNode.BaseVoltage ],
                                [ sh:path cim:IdentifiedObject.name ],
                                [ sh:path cim:TopologicalNode.BaseVoltage ; sh:minCount 1 ] .
                """);

        var classView = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));
        var nameView = service.getPropertySHACL(schema, uuidOf("IdentifiedObject.name"));

        assertThat(classView.files())
                .filteredOn(file -> file.fileName().equals("closed.ttl"))
                .singleElement()
                .satisfies(
                        file -> {
                            assertThat(file.nodeShapes())
                                    .singleElement()
                                    .satisfies(
                                            shape ->
                                                    assertThat(shape.getTriples())
                                                            .contains("cim:IdentifiedObject.name"));
                            assertThat(file.propertyShapes())
                                    .flatExtracting(PropertyShapesWrapper::getPropertyShapes)
                                    .singleElement()
                                    .satisfies(
                                            shape ->
                                                    assertThat(shape.getTriples())
                                                            .contains("sh:minCount"));
                            assertThat(file.derivedPropertyShapes()).isEmpty();
                        });
        assertThat(nameView.files())
                .extracting(FilePropertyShapesDTO::fileName)
                .doesNotContain("closed.ttl");
    }

    @Test
    void getSHACLToClassRelations_nodeShapeTargetingSubjectsOfAProperty_listsItWithItsLine() {
        addFile(
                "subjects.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:own> a sh:NodeShape ; sh:targetSubjectsOf cim:TopologicalNode.BaseVoltage .
                <urn:other> a sh:NodeShape ; sh:targetSubjectsOf cim:IdentifiedObject.name .
                """);

        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.files())
                .filteredOn(file -> file.fileName().equals("subjects.ttl"))
                .singleElement()
                .satisfies(
                        file ->
                                assertThat(file.nodeShapes())
                                        .singleElement()
                                        .satisfies(
                                                shape -> {
                                                    assertThat(shape.getId()).isEqualTo("urn:own");
                                                    assertThat(shape.getLine()).isEqualTo(3);
                                                }));
    }

    @Test
    void getSHACLToClassRelations_shapesWithOrder_sortsGroupsByTheLowestAndShapesWithinAGroup() {
        addFile(
                "ordered.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:1> sh:path cim:TopologicalNode.BaseVoltage ; sh:order 9 .
                <urn:2> sh:path cim:TopologicalNode.BaseVoltage ; sh:order 3 .
                <urn:3> sh:path cim:TopologicalNode.ConnectivityNodeContainer ; sh:order 7 .
                <urn:4> sh:path cim:TopologicalNode.ConnectivityNodeContainer ; sh:order 1 .
                """);

        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.files())
                .filteredOn(file -> file.fileName().equals("ordered.ttl"))
                .flatExtracting(FileClassRelationsDTO::propertyShapes)
                .flatExtracting(PropertyShapesWrapper::getPropertyShapes)
                .extracting(PropertyShape::getId)
                .containsExactly("urn:4", "urn:3", "urn:2", "urn:1");
    }

    @Test
    void getSHACLToClassRelations_shapesNamedAfterASuperclass_listsEachOnce() {
        addFile(
                "named.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:Node> a sh:NodeShape ; sh:targetClass cim:TopologicalNode ;
                    sh:property <urn:x#IdentifiedObject.own>, <urn:x#IdentifiedObject.both>,
                                <urn:x#IdentifiedObject.name-sparql> .
                <urn:Object> a sh:NodeShape ; sh:targetClass cim:IdentifiedObject ;
                    sh:property <urn:x#IdentifiedObject.both> .
                <urn:x#IdentifiedObject.own> sh:path cim:IdentifiedObject.unknown ; sh:minCount 1 .
                <urn:x#IdentifiedObject.both> sh:path cim:IdentifiedObject.unknown ; sh:maxCount 1 .
                <urn:x#IdentifiedObject.name-sparql> a sh:PropertyShape ;
                    sh:path cim:IdentifiedObject.name ;
                    sh:sparql [ sh:select "SELECT $this WHERE { $this $PATH ?value }" ] .
                """);

        var result = service.getSHACLToClassRelations(schema, uuidOf("TopologicalNode"));

        assertThat(result.files())
                .filteredOn(file -> file.fileName().equals("named.ttl"))
                .singleElement()
                .satisfies(
                        file -> {
                            assertThat(file.propertyShapes())
                                    .flatExtracting(PropertyShapesWrapper::getPropertyShapes)
                                    .extracting(PropertyShape::getId)
                                    .containsExactly("urn:x#IdentifiedObject.own");
                            assertThat(file.derivedPropertyShapes())
                                    .flatExtracting(PropertyShapesWrapper::getPropertyShapes)
                                    .extracting(PropertyShape::getId)
                                    .containsExactlyInAnyOrder(
                                            "urn:x#IdentifiedObject.both",
                                            "urn:x#IdentifiedObject.name-sparql");
                        });
    }

    @Test
    void getSHACLToClassRelations_moreFiles_readsTheSchemaNoMoreOften() {
        var schemaReads = new AtomicInteger();
        var counted = new SHACLRelationsService(countingSchemaReads(databasePort, schemaReads));
        var topologicalNode = uuidOf("TopologicalNode");
        counted.getSHACLToClassRelations(schema, topologicalNode);
        schemaReads.set(0);
        counted.getSHACLToClassRelations(schema, topologicalNode);
        var readsWithOneFile = schemaReads.get();

        addFile("copy-1.ttl", shapesText);
        addFile("copy-2.ttl", shapesText);
        addFile("copy-3.ttl", shapesText);
        schemaReads.set(0);
        var result = counted.getSHACLToClassRelations(schema, topologicalNode);

        assertThat(result.files()).hasSize(4);
        assertThat(schemaReads.get()).isEqualTo(readsWithOneFile);
    }

    @Test
    void getPropertySHACL_untypedInlinePropertyShape_listsItWithoutLine() {
        addFile(
                "inline.ttl",
                """
                @prefix sh: <http://www.w3.org/ns/shacl#> .
                @prefix cim: <http://iec.ch/TC57/CIM100#> .
                <urn:inline> a sh:NodeShape ;
                    sh:targetClass cim:TopologicalNode ;
                    sh:property [ sh:path cim:TopologicalNode.ConnectivityNodeContainer ;
                                  sh:minCount 1 ] .
                """);

        var result =
                service.getPropertySHACL(
                        schema, uuidOf("TopologicalNode.ConnectivityNodeContainer"));

        assertThat(result.files())
                .filteredOn(file -> file.fileName().equals("inline.ttl"))
                .singleElement()
                .satisfies(
                        file ->
                                assertThat(file.propertyShapes())
                                        .singleElement()
                                        .satisfies(
                                                shape -> {
                                                    assertThat(shape.getLine()).isNull();
                                                    assertThat(shape.getTriples())
                                                            .contains("sh:path");
                                                }));
    }

    /**
     * Returns the database port with every read of a schema graph counted: each find on the graph
     * of {@link WorkspaceTransaction#graph}.
     */
    private static DatabasePort countingSchemaReads(DatabasePort port, AtomicInteger reads) {
        return delegating(
                DatabasePort.class,
                port,
                (method, result) ->
                        result instanceof WorkspaceTransaction transaction
                                ? delegating(
                                        WorkspaceTransaction.class,
                                        transaction,
                                        (inner, graph) ->
                                                graph instanceof GraphContext context
                                                        ? countingGraphContext(context, reads)
                                                        : graph)
                                : result);
    }

    private static GraphContext countingGraphContext(GraphContext context, AtomicInteger reads) {
        return delegating(
                GraphContext.class,
                context,
                (method, result) ->
                        method.getName().equals("getRdfGraph")
                                ? new GraphWrapper((Graph) result) {
                                    @Override
                                    public ExtendedIterator<Triple> find(Triple triple) {
                                        reads.incrementAndGet();
                                        return super.find(triple);
                                    }

                                    @Override
                                    public ExtendedIterator<Triple> find(Node s, Node p, Node o) {
                                        reads.incrementAndGet();
                                        return super.find(s, p, o);
                                    }

                                    @Override
                                    public boolean contains(Node s, Node p, Node o) {
                                        reads.incrementAndGet();
                                        return super.contains(s, p, o);
                                    }

                                    @Override
                                    public boolean contains(Triple triple) {
                                        reads.incrementAndGet();
                                        return super.contains(triple);
                                    }
                                }
                                : result);
    }

    /** Returns a proxy that calls the target and lets {@code adapt} replace what it returns. */
    @SuppressWarnings("unchecked")
    private static <T> T delegating(
            Class<T> type, T target, BiFunction<Method, Object, Object> adapt) {
        return (T)
                Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[] {type},
                        (proxy, method, args) -> {
                            try {
                                return adapt.apply(method, method.invoke(target, args));
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
    }

    private GraphIdentifier importSchema(String fileName) throws IOException {
        var rdfs =
                new MockMultipartFile(
                        "files",
                        fileName,
                        "application/rdf+xml",
                        Files.readAllBytes(CGMES.resolve("RDFS").resolve(fileName)));
        var schemaName =
                new ImportGraphsService(databasePort)
                        .importGraphs("ws", List.of(rdfs), null, GraphImportListener.NOOP)
                        .importedSchemaNames()
                        .getFirst();
        return new GraphIdentifier("ws", schemaName);
    }

    private void addFile(String name, String text) {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            var file = new ConstraintsFile(UUID.randomUUID(), name, text);
            transaction.constraintsFiles().put(file.getId(), file);
            transaction.commit("Added " + name);
        }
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
