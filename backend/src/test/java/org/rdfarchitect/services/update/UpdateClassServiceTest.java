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

package org.rdfarchitect.services.update;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import static utils.TestUtils.readMultipartFileFromFile;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.util.ResourceUtils;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.ClassUMLAdaptedDTO;
import org.rdfarchitect.api.dto.ClassUMLAdaptedMapper;
import org.rdfarchitect.api.dto.DataTypeDTO;
import org.rdfarchitect.api.dto.association.AssociationPairDTO;
import org.rdfarchitect.api.dto.association.AssociationPairMapper;
import org.rdfarchitect.api.dto.attributes.AttributeDTO;
import org.rdfarchitect.api.dto.attributes.AttributeMapper;
import org.rdfarchitect.api.dto.dl.ClassPositionDTO;
import org.rdfarchitect.api.dto.dl.EdgeLayoutDTO;
import org.rdfarchitect.api.dto.dl.EdgePointDTO;
import org.rdfarchitect.api.dto.enumentries.EnumEntryMapper;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.database.inmemory.diagrams.ClassInDiagram;
import org.rdfarchitect.database.inmemory.diagrams.CustomDiagram;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.data.dto.relations.XYZPosition;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;
import org.rdfarchitect.models.cim.relations.model.CIMClassUtils;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.umladapted.CIMUMLObjectFactory;
import org.rdfarchitect.rdf.graph.source.builder.implementations.GraphFileSourceBuilderImpl;
import org.rdfarchitect.services.diagrams.CrossProfileUtils;
import org.rdfarchitect.services.diagrams.CustomDiagramService;
import org.rdfarchitect.services.dl.update.SyncDiagramLayoutService;
import org.rdfarchitect.services.dl.update.SyncDiagramLayoutUseCase;
import org.rdfarchitect.services.dl.update.classlayout.UpdateClassLayoutService;
import org.rdfarchitect.services.dl.update.edgelayout.UpdateEdgeLayoutDataService;
import org.rdfarchitect.services.select.QueryGraphService;
import org.rdfarchitect.services.update.classes.UpdateClassService;
import org.rdfarchitect.services.update.classes.associations.AssociationsService;
import org.rdfarchitect.services.update.classes.attributes.AttributesService;
import org.rdfarchitect.services.update.classes.enumentries.UpdateEnumEntriesService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import utils.TestWorkspaces;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@SpringBootTest
class UpdateClassServiceTest {

    private UpdateClassService updateClassService;
    private DatabasePort databasePort;
    private UpdateClassLayoutService mockUpdateClassLayoutService;
    private CustomDiagramService mockCustomDiagramService;
    private final GraphIdentifier graphIdentifier =
            new GraphIdentifier("default", "http://example.org/graph");

    @Autowired private ClassUMLAdaptedMapper classMapper;
    @Autowired private PackageMapper packageMapper;

    private static final String PATH = "src/test/java/org/rdfarchitect/services/update/";
    private static final String PREFIX = "http://example.org#";
    private static final String CLASS_UUID = "43836908-c7f7-4749-bb8b-3ac9250de655";

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        mockUpdateClassLayoutService = mock(UpdateClassLayoutService.class);
        mockCustomDiagramService = mock(CustomDiagramService.class);
        updateClassService =
                new UpdateClassService(
                        databasePort,
                        classMapper,
                        packageMapper,
                        mockUpdateClassLayoutService,
                        mockUpdateClassLayoutService,
                        mockUpdateClassLayoutService,
                        false,
                        mockUpdateClassLayoutService,
                        mockCustomDiagramService,
                        mock(SyncDiagramLayoutUseCase.class));
        var file = readMultipartFileFromFile(PATH, "class.ttl");
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(file)
                        .setGraphName(graphIdentifier.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, graphIdentifier, graphSource.graph());
    }

    @Test
    void addClass_createsNewClass() {
        var packageDTO =
                PackageDTO.builder()
                        .uuid(UUID.randomUUID())
                        .prefix(PREFIX)
                        .label("default")
                        .build();

        updateClassService.addClass(graphIdentifier, packageDTO, PREFIX, "newClass", null);

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(PREFIX + "newClass"),
                                            RDF.type.asNode(),
                                            RDFS.Class.asNode()))
                    .isTrue();
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(PREFIX + "newClass"),
                                            RDFS.label.asNode(),
                                            new RDFSLabel("newClass", "en")
                                                    .asLangLiteral()
                                                    .asNode()))
                    .isTrue();
        }
    }

    @Test
    void addClass_uriIsReferencedOnly_keepsUuidOfReferencedResource() {
        var referencedUuid = addReferencedOnlyResource("ghost");

        var packageDTO =
                PackageDTO.builder()
                        .uuid(UUID.randomUUID())
                        .prefix(PREFIX)
                        .label("default")
                        .build();

        var newUuid =
                updateClassService.addClass(graphIdentifier, packageDTO, PREFIX, "ghost", null);

        assertThat(newUuid).isEqualTo(referencedUuid);
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var model = ModelFactory.createModelForGraph(ctx.getRdfGraph());
            assertThat(
                            model.listStatements(
                                            model.getResource(PREFIX + "ghost"),
                                            RDFA.uuid,
                                            (RDFNode) null)
                                    .toList())
                    .hasSize(1);
        }
    }

    @Test
    void addClass_packageWithSameIriExists_throwsConflict() {
        var packageUri = PREFIX + "packageCollision";
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            ctx.getRdfGraph()
                    .add(
                            NodeFactory.createURI(packageUri),
                            RDF.type.asNode(),
                            CIMS.classCategory.asNode());
            transaction.commit("test change");
        }

        var packageDTO =
                PackageDTO.builder()
                        .uuid(UUID.randomUUID())
                        .prefix(PREFIX)
                        .label("default")
                        .build();

        assertThatThrownBy(
                        () ->
                                updateClassService.addClass(
                                        graphIdentifier,
                                        packageDTO,
                                        PREFIX,
                                        "packageCollision",
                                        null))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining("package with the same IRI");

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(packageUri),
                                            RDF.type.asNode(),
                                            RDFS.Class.asNode()))
                    .isFalse();
        }
    }

    @Test
    void replaceClass_replacesExistingClass() {
        var label = new RDFSLabel("newClass", "en");
        var newClass =
                ClassUMLAdaptedDTO.builder()
                        .uuid(UUID.fromString(CLASS_UUID))
                        .prefix(PREFIX)
                        .label("newClass")
                        .build();

        updateClassService.replaceClass(graphIdentifier, newClass);

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(PREFIX + "class"),
                                            Node.ANY,
                                            Node.ANY))
                    .isFalse();
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            Node.ANY,
                                            Node.ANY,
                                            NodeFactory.createURI(PREFIX + "class")))
                    .isFalse();

            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(PREFIX + "newClass"),
                                            RDF.type.asNode(),
                                            RDFS.Class.asNode()))
                    .isTrue();
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(PREFIX + "newClass"),
                                            RDFS.label.asNode(),
                                            label.asLangLiteral().asNode()))
                    .isTrue();
            assertThat(
                            ctx.getRdfGraph()
                                    .contains(
                                            NodeFactory.createURI(PREFIX + "subClass"),
                                            RDFS.subClassOf.asNode(),
                                            NodeFactory.createURI(PREFIX + "newClass")))
                    .isTrue();
        }
    }

    @Test
    void replaceClass_takesOverReferencedOnlyUri_cleansUpItsLayoutData() {
        var referencedUuid = addReferencedOnlyResource("ghost");
        var newClass =
                ClassUMLAdaptedDTO.builder()
                        .uuid(UUID.fromString(CLASS_UUID))
                        .prefix(PREFIX)
                        .label("ghost")
                        .build();

        updateClassService.replaceClass(graphIdentifier, newClass);

        // The referenced only resource is gone, so anything keyed on its uuid has to go with it
        verify(mockUpdateClassLayoutService).deleteClassLayoutData(graphIdentifier, referencedUuid);
        verify(mockCustomDiagramService).removeFromAllDiagrams(graphIdentifier, referencedUuid);
    }

    @Test
    void replaceClass_uriIsFree_keepsLayoutDataUntouched() {
        var newClass =
                ClassUMLAdaptedDTO.builder()
                        .uuid(UUID.fromString(CLASS_UUID))
                        .prefix(PREFIX)
                        .label("newClass")
                        .build();

        updateClassService.replaceClass(graphIdentifier, newClass);

        verify(mockUpdateClassLayoutService, never())
                .deleteClassLayoutData(any(GraphIdentifier.class), any(UUID.class));
        verify(mockCustomDiagramService, never())
                .removeFromAllDiagrams(any(GraphIdentifier.class), any(UUID.class));
    }

    @Test
    void replaceClass_dtoOfClassWithSeveralSuperClasses_keepsAllSuperClasses() {
        addSuperClasses("Bay", "Line", "Zone");
        var newClass = readClass();
        newClass.setComment("edited");

        updateClassService.replaceClass(graphIdentifier, newClass);

        assertThat(superClassesOf("class")).containsExactly("Bay", "Line", "Zone");
    }

    @ParameterizedTest
    @CsvSource({
        "Bay,    Bay Line Zone",
        "Zone,   Bay Line Zone",
        "Switch, Line Switch Zone",
        ",       Line Zone"
    })
    void replaceClass_clientSendsOnlyOneSuperClass_keepsTheOnesItDoesNotKnow(
            String sentSuperClass, String expectedSuperClasses) {
        addSuperClasses("Bay", "Line", "Zone");
        var newClass = classWithSuperClass(sentSuperClass);

        updateClassService.replaceClass(graphIdentifier, newClass);

        assertThat(superClassesOf("class")).containsExactly(expectedSuperClasses.split(" "));
    }

    @Test
    void replaceClass_emptyFurtherSuperClasses_removesThem() {
        addSuperClasses("Bay", "Line", "Zone");
        var newClass = classWithSuperClass("Line");
        newClass.setFurtherSuperClasses(List.of());

        updateClassService.replaceClass(graphIdentifier, newClass);

        assertThat(superClassesOf("class")).containsExactly("Line");
    }

    private ClassUMLAdaptedDTO classWithSuperClass(String superClassLabel) {
        var newClass =
                ClassUMLAdaptedDTO.builder()
                        .uuid(UUID.fromString(CLASS_UUID))
                        .prefix(PREFIX)
                        .label("oldLabel");
        if (superClassLabel != null) {
            newClass.superClass(
                    ClassUMLAdaptedDTO.builder().prefix(PREFIX).label(superClassLabel).build());
        }
        return newClass.build();
    }

    private ClassUMLAdaptedDTO readClass() {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var graph = transaction.graph(graphIdentifier.schemaName()).getRdfGraph();
            return classMapper.toDTO(
                    CIMUMLObjectFactory.createCIMClassUMLAdapted(
                            graph,
                            graphIdentifier.schemaName(),
                            databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                            CLASS_UUID));
        }
    }

    private void addSuperClasses(String... labels) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var graph = transaction.graph(graphIdentifier.schemaName()).getRdfGraph();
            for (var label : labels) {
                graph.add(
                        NodeFactory.createURI(PREFIX + "class"),
                        RDFS.subClassOf.asNode(),
                        NodeFactory.createURI(PREFIX + label));
            }
            transaction.commit("superclasses");
        }
    }

    private List<String> superClassesOf(String label) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var graph = transaction.graph(graphIdentifier.schemaName()).getRdfGraph();
            var model = ModelFactory.createModelForGraph(graph);
            return CIMClassUtils.findDirectSuperClasses(model.getResource(PREFIX + label)).stream()
                    .map(superClass -> superClass.getURI().substring(PREFIX.length()))
                    .toList();
        }
    }

    @Test
    void replaceClass_renamed_movesTheLayoutInTheWorkspaceDiagrams() {
        var newClass =
                ClassUMLAdaptedDTO.builder()
                        .uuid(UUID.fromString(CLASS_UUID))
                        .prefix(PREFIX)
                        .label("newClass")
                        .build();

        updateClassService.replaceClass(graphIdentifier, newClass);

        verify(mockUpdateClassLayoutService)
                .migrateLayoutToNewClassUri(
                        eq(graphIdentifier.workspaceName()),
                        eq(CrossProfileUtils.mergedUuid(PREFIX + "class")),
                        eq(CrossProfileUtils.mergedUuid(PREFIX + "newClass")),
                        eq(PREFIX + "newClass"),
                        anyMap(),
                        eq(Set.of()));
    }

    @Test
    void replaceClass_renamedButStillDefinedInAnotherSchema_keepsTheLayoutWithTheOldClass() {
        var otherSchema =
                new GraphIdentifier(graphIdentifier.workspaceName(), "http://example.org/other");
        TestWorkspaces.createGraph(
                databasePort,
                otherSchema,
                new GraphFileSourceBuilderImpl()
                        .setFile(readMultipartFileFromFile(PATH, "class.ttl"))
                        .setGraphName(otherSchema.schemaName())
                        .build()
                        .graph());
        var newClass =
                ClassUMLAdaptedDTO.builder()
                        .uuid(UUID.fromString(CLASS_UUID))
                        .prefix(PREFIX)
                        .label("newClass")
                        .build();

        var onlyRenamed = UUID.randomUUID();
        var withOldClass = UUID.randomUUID();
        UUID crossProfileDiagram;
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            crossProfileDiagram = transaction.crossProfileDiagramId();
            var renamedClass =
                    new ClassInDiagram(UUID.fromString(CLASS_UUID), graphIdentifier.schemaName());
            var oldClass =
                    new ClassInDiagram(UUID.fromString(CLASS_UUID), otherSchema.schemaName());
            transaction
                    .diagrams()
                    .put(
                            onlyRenamed,
                            new CustomDiagram(onlyRenamed, "only renamed", List.of(renamedClass)));
            transaction
                    .diagrams()
                    .put(
                            withOldClass,
                            new CustomDiagram(
                                    withOldClass, "with old", List.of(renamedClass, oldClass)));
            transaction.commit("diagrams");
        }

        updateClassService.replaceClass(graphIdentifier, newClass);

        verify(mockUpdateClassLayoutService)
                .migrateLayoutToNewClassUri(
                        any(),
                        any(),
                        any(),
                        any(),
                        anyMap(),
                        eq(Set.of(crossProfileDiagram, withOldClass)));
    }

    /** Referencing a uri that nothing defines makes it a referenced only resource with a uuid. */
    private UUID addReferencedOnlyResource(String label) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            ctx.getRdfGraph()
                    .add(
                            NodeFactory.createURI(PREFIX + "class.associatedClass"),
                            RDFS.range.asNode(),
                            NodeFactory.createURI(PREFIX + label));
            transaction.commit("referenced only resource");
        }
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var model = ModelFactory.createModelForGraph(ctx.getRdfGraph());
            return UUID.fromString(
                    model.getResource(PREFIX + label).getProperty(RDFA.uuid).getString());
        }
    }

    @Test
    void deleteClass_removesClassResourceFromGraph() {
        updateClassService.deleteClass(graphIdentifier, UUID.fromString(CLASS_UUID));
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var model = ModelFactory.createModelForGraph(ctx.getRdfGraph());
            var classResource = model.createResource(PREFIX + "class");
            var statements = model.listStatements(classResource, null, (RDFNode) null).toList();
            assertThat(statements).hasSize(1);
            assertThat(statements.getFirst().getSubject()).hasToString(PREFIX + "class");
            assertThat(statements.getFirst().getPredicate()).hasToString(RDFA.uuid.getURI());
            assertThat(statements.getFirst().getObject())
                    .hasToString("43836908-c7f7-4749-bb8b-3ac9250de655");
            assertThat(
                            model.listStatements(
                                            null,
                                            model.createProperty(PREFIX + "class"),
                                            (RDFNode) null)
                                    .hasNext())
                    .isFalse();
        }
    }

    private static final String DCAT = "http://www.w3.org/ns/dcat#";
    private static final String DATASET = DCAT + "Dataset";
    private static final String STATEMENTS = "https://cim4.eu/ns/dcatcim#Statements";
    private static final String DCTERMS = "http://purl.org/dc/terms/";

    /** Loads the DatasetMetadata vocabulary, which uses {@code schema:domainIncludes}. */
    private MultipartFile importDatasetMetadata() {
        var file =
                readMultipartFileFromFile(
                        "../external/entsoe/NC-AP/NCP/RDFS/",
                        "DatasetMetadata-AP-Voc-RDFS2020.rdf");
        TestWorkspaces.createGraph(databasePort, graphIdentifier, parse(file));
        return file;
    }

    private Graph parse(MultipartFile file) {
        return new GraphFileSourceBuilderImpl()
                .setFile(file)
                .setGraphName(graphIdentifier.schemaName())
                .build()
                .graph();
    }

    private ClassUMLAdaptedDTO readClass(String uri) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var graph = transaction.graph(graphIdentifier.schemaName()).getRdfGraph();
            var uuid =
                    CIMResourceUtils.findUuidForResource(
                            CIMResourceUtils.findResourceForUri(graph, uri));
            return classMapper.toDTO(
                    CIMUMLObjectFactory.createCIMClassUMLAdapted(
                            graph,
                            graphIdentifier.schemaName(),
                            databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                            uuid.toString()));
        }
    }

    private Model export() {
        var exported =
                new QueryGraphService(databasePort, classMapper, packageMapper, new SchemaConfig())
                        .getSchema(graphIdentifier, RDFFormat.NTRIPLES);
        return ModelFactory.createDefaultModel()
                .read(new ByteArrayInputStream(exported.toByteArray()), null, "N-TRIPLES");
    }

    private static final String EX = "http://example.com/";

    /**
     * Data that a save must leave alone: associations whose inverse belongs to another class or
     * names another inverse, statements and associations the editor does not show, several
     * comments, and IRIs that do not follow the labels.
     */
    private static final String SCHEMA =
            """
            @prefix rdf:    <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            @prefix rdfs:   <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cims:   <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
            @prefix uml:    <http://iec.ch/TC57/NonStandard/UML#> .
            @prefix xsd:    <http://www.w3.org/2001/XMLSchema#> .
            @prefix schema: <https://schema.org/> .
            @prefix ex:     <http://example.com/> .

            ex:A a rdfs:Class ; rdfs:label "A"@en ; rdfs:comment "1" , "2" ; rdfs:isDefinedBy ex:Doc .
            ex:B a rdfs:Class ; rdfs:label "Other"@en .
            ex:C a rdfs:Class ; rdfs:label "C"@en .
            ex:D a rdfs:Class ; rdfs:label "D"@en .

            ex:size a rdf:Property ; rdfs:label "Size"@en ; schema:domainIncludes ex:A ;
                cims:dataType ex:T ; schema:rangeIncludes ex:T ; ex:note [ ex:text "note" ] ;
                cims:stereotype uml:attribute ; cims:multiplicity cims:M:0..1 .
            ex:A.p a rdf:Property ; rdfs:label "p"@en ; schema:domainIncludes ex:A , ex:B ;
                rdfs:range ex:C ; cims:inverseRoleName ex:q ; cims:AssociationUsed "Yes" ;
                cims:stereotype "European" ; cims:multiplicity cims:M:0..n .
            ex:q a rdf:Property ; rdfs:label "q"@en ; schema:domainIncludes ex:C ;
                rdfs:range ex:%s ; cims:inverseRoleName ex:A.p ; cims:AssociationUsed "No" ;
                cims:multiplicity cims:M:1..1 .
            ex:C.third a rdf:Property ; rdfs:label "third"@en ; rdfs:domain ex:C ;
                rdfs:range ex:A ; cims:inverseRoleName ex:A.p ; cims:AssociationUsed "No" ;
                cims:multiplicity cims:M:1 .
            ex:C.hidden a rdf:Property ; rdfs:label "hidden"@en ; rdfs:domain ex:C ;
                rdfs:range ex:A ; cims:inverseRoleName ex:undefined ;
                cims:AssociationUsed "Yes" ; cims:multiplicity cims:M:1 .
            """;

    private void importSchema(String rangeOfQ) {
        importTurtle(SCHEMA.formatted(rangeOfQ));
    }

    private void importTurtle(String turtle) {
        var content = turtle.getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "schema.ttl", "text/turtle", content);
        TestWorkspaces.createGraph(databasePort, graphIdentifier, parse(file));
    }

    /** Saves a class as the editor does: with its own multiplicities and no empty texts. */
    private void saveUnchanged(String uri) {
        var cls = readClass(uri);
        if (cls.getComment() != null && cls.getComment().isEmpty()) {
            cls.setComment(null);
        }
        cls.getAttributes().forEach(a -> a.setMultiplicity(editorNotation(a.getMultiplicity())));
        for (var pair : cls.getAssociationPairs()) {
            for (var end : List.of(pair.getFrom(), pair.getTo())) {
                end.setMultiplicity(editorNotation(end.getMultiplicity()));
            }
        }
        updateClassService.replaceClass(graphIdentifier, cls);
    }

    private static String editorNotation(String multiplicity) {
        return multiplicity.replace("M:0..n", "M:n").replace("M:1..1", "M:1");
    }

    private void assertUnchangedSavesChangeNothing(Stream<String> classUris) {
        var original = export();
        assertThat(classUris.toList())
                .isNotEmpty()
                .allSatisfy(
                        uri -> {
                            saveUnchanged(uri);
                            assertThat(export().isIsomorphicWith(original)).isTrue();
                        });
    }

    @Test
    void replaceClass_unchangedClassesOfOfficialVocabulary_changeNothing() throws IOException {
        var file = importDatasetMetadata();
        var original = ModelFactory.createDefaultModel().read(file.getInputStream(), null);
        assertThat(readClass(DATASET).getAttributes())
                .extracting(AttributeDTO::getLabel)
                .contains("title")
                .doesNotHaveDuplicates();

        assertUnchangedSavesChangeNothing(
                original.listSubjectsWithProperty(RDF.type, RDFS.Class).toList().stream()
                        .map(Resource::getURI));
    }

    @Test
    void replaceClass_unchangedClassWithDataNotShown_changesNothing() {
        importSchema("B");

        assertUnchangedSavesChangeNothing(Stream.of(EX + "A", EX + "B", EX + "C"));
    }

    private static final String PREFIXES = SCHEMA.substring(0, SCHEMA.indexOf("ex:A a"));

    private static String cls(String name) {
        return "ex:%1$s a rdfs:Class ; rdfs:label \"%1$s\"@en .%n".formatted(name);
    }

    private static String attribute(String iri, String statements) {
        return """
                ex:%s a rdf:Property ; cims:stereotype uml:attribute ; cims:multiplicity cims:M:1 ;
                    rdfs:comment "%s"@en ; %s .
                """
                .formatted(iri, iri, statements);
    }

    private static String association(String iri, String inverse, String statements) {
        return """
                ex:%s a rdf:Property ; cims:AssociationUsed "Yes" ; cims:multiplicity cims:M:1 ;
                    rdfs:comment "%s"@en ; cims:inverseRoleName ex:%s ; %s .
                """
                .formatted(iri, iri, inverse, statements);
    }

    @Test
    void replaceClass_storedMultiplicityCannotBeParsed_savesClass() {
        var notation = "<http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#M:1..>";
        var statements = "rdfs:label \"a\"@en ; rdfs:domain ex:A ; cims:dataType ex:T";
        importTurtle(
                PREFIXES + cls("A") + attribute("A.a", statements).replace("cims:M:1", notation));
        var cls = readClass(EX + "A");
        cls.setComment("new comment");
        cls.getAttributes().getFirst().setMultiplicity("M:1..n");

        updateClassService.replaceClass(graphIdentifier, cls);

        var saved = readClass(EX + "A");
        assertThat(saved.getComment()).isEqualTo("new comment");
        assertThat(saved.getAttributes().getFirst().getMultiplicity()).isEqualTo("M:1..n");
    }

    /** Values a save must leave alone, one per case. */
    static Stream<Named<String>> valuesTheUserDoesNotEdit() {
        var attribute = "rdfs:label \"a\"@en ; rdfs:domain ex:A ; cims:dataType ex:T";
        var inverse =
                association(
                        "B.q", "A.p", "rdfs:label \"q\"@en ; rdfs:domain ex:B ; rdfs:range ex:A");
        return Stream.of(
                Named.of(
                        "blank node as domain of the inverse",
                        association(
                                        "A.p",
                                        "B.q",
                                        "rdfs:label \"p\"@en ; rdfs:domain ex:A ; rdfs:range ex:B")
                                + association(
                                        "B.q",
                                        "A.p",
                                        "rdfs:label \"q\"@en ; rdfs:range ex:A ; "
                                                + "rdfs:domain [ ex:unionOf ( ex:B ex:A ) ]")),
                Named.of(
                        "attribute with two labels",
                        attribute("A.a", attribute + " ; rdfs:label \"ah\"@de")),
                Named.of(
                        "association with two labels",
                        inverse
                                + association(
                                        "A.p",
                                        "B.q",
                                        "rdfs:label \"p\"@en , \"peh\"@de ; rdfs:domain ex:A ; rdfs:range ex:B")),
                Named.of(
                        "attribute with two domains",
                        attribute("a", attribute + " ; rdfs:domain ex:B")),
                Named.of(
                        "association with two domains",
                        inverse
                                + association(
                                        "A.p",
                                        "B.q",
                                        "rdfs:label \"p\"@en ; rdfs:domain ex:A , ex:C ; rdfs:range ex:B")),
                Named.of(
                        "fixed value with another datatype",
                        attribute("A.a", attribute + " ; cims:isFixed \"EUR\"^^xsd:currency")),
                Named.of(
                        "fixed value with further statements",
                        attribute(
                                "A.a",
                                attribute
                                        + " ; cims:isFixed [ rdfs:Literal \"5\" ; ex:unit \"V\" ]")),
                Named.of("empty comment", "ex:A rdfs:comment \"\" ."),
                Named.of(
                        "range next to datatype",
                        attribute("A.a", attribute + " ; rdfs:range ex:B")),
                Named.of(
                        "label in another language",
                        attribute(
                                "A.a",
                                "rdfs:label \"a\"@de ; rdfs:domain ex:A ; cims:dataType ex:T")),
                Named.of("class with two labels", "ex:A rdfs:label \"Ah\"@de ."),
                Named.of(
                        "enum entry with another stereotype",
                        "ex:A cims:stereotype uml:enumeration . ex:A.x a ex:A ; rdfs:label \"x\"@en ; cims:stereotype \"European\" ."));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("valuesTheUserDoesNotEdit")
    void replaceClass_unchangedClasses_keepStoredValues(String statements) {
        importTurtle(PREFIXES + cls("A") + cls("B") + cls("C") + statements);

        assertUnchangedSavesChangeNothing(Stream.of(EX + "A", EX + "B", EX + "C"));
    }

    /**
     * Schema with attributes a, b, c and associations p, q, r in class M and enum entries x, y, z
     * in class E. The comment of each names its first IRI.
     */
    private static String schemaWithMembers() {
        var turtle = new StringBuilder(PREFIXES + cls("M") + cls("N") + cls("E"));
        turtle.append("ex:E cims:stereotype uml:enumeration .\n");
        for (var name : List.of("a", "b", "c")) {
            var label = "rdfs:label \"%s\"@en ; rdfs:domain ex:M ; ".formatted(name);
            turtle.append(attribute("M." + name, label + "cims:dataType ex:" + name));
        }
        for (var name : List.of("p", "q", "r")) {
            var from = "rdfs:label \"%s\"@en ; rdfs:domain ex:M ; rdfs:range ex:N".formatted(name);
            var to = "rdfs:label \"%s\"@en ; rdfs:domain ex:N ; rdfs:range ex:M".formatted(name);
            turtle.append(association("M." + name, "N." + name, from));
            turtle.append(association("N." + name, "M." + name, to));
        }
        for (var name : List.of("x", "y", "z")) {
            var entry = "ex:E.%1$s a ex:E ; rdfs:label \"%1$s\"@en ; rdfs:comment \"%1$s\" .\n";
            turtle.append(entry.formatted(name));
        }
        return turtle.toString();
    }

    @ParameterizedTest(name = "{0}: {1} to {2}")
    @CsvSource({
        "M, a b, b a",
        "M, a b, b d",
        "M, b a, a d",
        "M, a b c, b c a",
        "M, a b c, b c d",
        "M, p q, q p",
        "M, p q, q s",
        "M, q p, p s",
        "M, p q r, q r p",
        "M, p q r, q r s",
        "M, a p, p s",
        "M, p a, a d",
        "M, a p, p a",
        "E, x y, y x",
        "E, x y z, y z w"
    })
    void replaceClass_membersTakeNamesOfEachOther_keepTheirData(
            String className, String oldNames, String newNames) {
        importTurtle(schemaWithMembers());
        var cls = readClass(EX + className);
        var labels = new HashMap<String, String>();
        for (int i = 0; i < oldNames.split(" ").length; i++) {
            labels.put(oldNames.split(" ")[i], newNames.split(" ")[i]);
        }
        var expected = withNewNames(export(), className, labels);
        cls.getAttributes()
                .forEach(a -> a.setLabel(labels.getOrDefault(a.getLabel(), a.getLabel())));
        cls.getAssociationPairs().stream()
                .map(AssociationPairDTO::getFrom)
                .forEach(a -> a.setLabel(labels.getOrDefault(a.getLabel(), a.getLabel())));
        cls.getEnumEntries()
                .forEach(e -> e.setLabel(labels.getOrDefault(e.getLabel(), e.getLabel())));

        updateClassService.replaceClass(graphIdentifier, cls);

        assertThat(export().isIsomorphicWith(expected)).isTrue();
    }

    /** Renames the members one after the other, each through a name nobody uses. */
    private static Model withNewNames(Model model, String className, Map<String, String> labels) {
        var prefix = EX + className + ".";
        labels.forEach(
                (oldName, newName) ->
                        ResourceUtils.renameResource(
                                model.getResource(prefix + oldName), "urn:new:" + newName));
        labels.values()
                .forEach(
                        newName ->
                                ResourceUtils.renameResource(
                                                model.getResource("urn:new:" + newName),
                                                prefix + newName)
                                        .removeAll(RDFS.label)
                                        .addProperty(RDFS.label, newName, "en"));
        return model;
    }

    @ParameterizedTest
    @ValueSource(strings = {"hidden", "noted"})
    void replaceClass_newNameBelongsToResourceNotShown_throwsConflict(String takenName) {
        importTurtle(SCHEMA.formatted("B") + "ex:C.noted ex:note \"no type\" .");
        var original = export();
        var cls = readClass(EX + "C");
        cls.getAssociationPairs().getFirst().getFrom().setLabel(takenName);

        assertThatThrownBy(() -> updateClassService.replaceClass(graphIdentifier, cls))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(EX + "C." + takenName);

        assertThat(export().isIsomorphicWith(original)).isTrue();
    }

    @Test
    void replaceClass_newNameIsOnlyReferenced_takesOverIri() {
        importTurtle(schemaWithMembers() + "ex:N rdfs:seeAlso ex:M.seen .");
        var expected = withNewNames(export(), "M", Map.of("a", "seen"));
        var cls = readClass(EX + "M");
        cls.getAttributes().getFirst().setLabel("seen");

        updateClassService.replaceClass(graphIdentifier, cls);

        assertThat(export().isIsomorphicWith(expected)).isTrue();
    }

    /**
     * Class {@code ex:D} has a stored superclass whose IRI ends with the label of {@code ex:D} or
     * of {@code ex:G}. A new superclass is still found by its label.
     */
    @ParameterizedTest
    @CsvSource({"Base, Base, Base", "D, Ghost, Ghost", "D, Other, Tango"})
    void replaceClass_superClassHasNameOfAnotherLabel_keepsStoredOneAndFindsNewOne(
            String ownLabel, String sentLabel, String expectedName) {
        importTurtle(
                PREFIXES
                        + cls("A")
                        + "ex:D a rdfs:Class ; rdfs:label \"%s\"@en ;".formatted(ownLabel)
                        + " rdfs:subClassOf ex:A , ex:Base , ex:Ghost ."
                        + "ex:Base a rdfs:Class ; rdfs:label \"Foundation\"@en ."
                        + "ex:G a rdfs:Class ; rdfs:label \"Ghost\"@en ."
                        + "ex:Tango a rdfs:Class ; rdfs:label \"Other\"@en .");
        var cls = readClass(EX + "D");
        cls.setSuperClass(ClassUMLAdaptedDTO.builder().prefix(EX).label(sentLabel).build());

        updateClassService.replaceClass(graphIdentifier, cls);

        var exported = export();
        assertThat(exported.getResource(EX + "D").listProperties(RDFS.subClassOf).toList())
                .extracting(statement -> statement.getResource().getURI())
                .contains(EX + expectedName)
                .doesNotContain(EX + "D", EX + "G");
    }

    @Test
    void replaceClass_whitespaceAroundLabelsRemoved_correctsLabelsAndKeepsIris() {
        var association = " ; rdfs:domain ex:K ; rdfs:range ex:K";
        var schema =
                PREFIXES
                        + "ex:K a rdfs:Class ; rdfs:label \"K \"@en ; "
                        + "cims:stereotype uml:enumeration . "
                        + "ex:K.x a ex:K ; rdfs:label \"x \"@en ."
                        + attribute(
                                "K.a",
                                "rdfs:label \" a\"@en ; rdfs:domain ex:K ; cims:dataType ex:T")
                        + association("K.p", "K.q", "rdfs:label \"p\\t\"@en" + association)
                        + association("K.q", "K.p", "rdfs:label \" q \"@en" + association);
        importTurtle(schema);
        var expected = export();
        for (var label : expected.listStatements(null, RDFS.label, (RDFNode) null).toList()) {
            label.changeObject(expected.createLiteral(label.getString().strip(), "en"));
        }
        var cls = readClass(EX + "K");
        cls.setLabel(cls.getLabel().strip());
        cls.getAttributes().forEach(a -> a.setLabel(a.getLabel().strip()));
        cls.getEnumEntries().forEach(e -> e.setLabel(e.getLabel().strip()));
        for (var pair : cls.getAssociationPairs()) {
            pair.getFrom().setLabel(pair.getFrom().getLabel().strip());
            pair.getTo().setLabel(pair.getTo().getLabel().strip());
        }

        updateClassService.replaceClass(graphIdentifier, cls);

        assertThat(export().isIsomorphicWith(expected)).isTrue();
    }

    @Test
    void replaceClass_removedInverseIsNeededByAnotherAssociation_staysComplete() {
        importDatasetMetadata();
        var references = ResourceFactory.createResource(DCTERMS + "references");
        var isReferencedBy = ResourceFactory.createResource(DCTERMS + "isReferencedBy");
        var expected = export();
        expected.removeAll(isReferencedBy, null, null)
                .remove(references, CIMS.inverseRoleName, isReferencedBy);
        var dataset = readClass(DATASET);
        dataset.getAssociationPairs()
                .removeIf(
                        pair ->
                                List.of("references", "isReferencedBy")
                                        .contains(pair.getFrom().getLabel()));

        updateClassService.replaceClass(graphIdentifier, dataset);

        assertThat(export().isIsomorphicWith(expected)).isTrue();
    }

    @Test
    void replaceClass_oneRowOfSelfAssociationRemoved_deletesBothEnds() {
        importDatasetMetadata();
        var expected = export();
        expected.removeAll(ResourceFactory.createResource(DCAT + "hasVersion"), null, null)
                .removeAll(ResourceFactory.createResource(DCAT + "isVersionOf"), null, null);
        var dataset = readClass(DATASET);
        dataset.getAssociationPairs()
                .removeIf(pair -> pair.getFrom().getLabel().equals("hasVersion"));

        updateClassService.replaceClass(graphIdentifier, dataset);

        assertThat(export().isIsomorphicWith(expected)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ex:Doc rdfs:seeAlso ex:K ."})
    void saves_classWasDeletedMeanwhile_throwConflictAndChangeNothing(String reference) {
        importTurtle(
                PREFIXES
                        + cls("K")
                        + cls("O")
                        + "ex:K cims:stereotype uml:enumeration . "
                        + "ex:K.x a ex:K ; rdfs:label \"x\"@en ."
                        + attribute(
                                "K.a",
                                "rdfs:label \"a\"@en ; rdfs:domain ex:K ; cims:dataType ex:T")
                        + association(
                                "O.p",
                                "O.q",
                                "rdfs:label \"p\"@en ; rdfs:domain ex:O ; rdfs:range ex:O")
                        + association(
                                "O.q",
                                "O.p",
                                "rdfs:label \"q\"@en ; rdfs:domain ex:O ; rdfs:range ex:O")
                        + reference);
        var cls = readClass(EX + "K");
        var uuid = cls.getUuid();
        var attribute = cls.getAttributes().getFirst();
        var entry = cls.getEnumEntries().getFirst();
        var pair = readClass(EX + "O").getAssociationPairs().getFirst();
        var attributes = new AttributesService(databasePort, AttributeMapper.INSTANCE, false);
        var associations = associationsService();
        var enumEntries = new UpdateEnumEntriesService(databasePort, EnumEntryMapper.INSTANCE);
        updateClassService.deleteClass(graphIdentifier, uuid);
        var original = export();

        assertThat(
                        Stream.<ThrowingCallable>of(
                                () -> updateClassService.replaceClass(graphIdentifier, cls),
                                () -> attributes.replaceAttribute(graphIdentifier, uuid, attribute),
                                () -> attributes.createAttribute(graphIdentifier, uuid, attribute),
                                () ->
                                        attributes.replaceAllAttributes(
                                                graphIdentifier, uuid, List.of(attribute)),
                                () -> associations.replaceAssociation(graphIdentifier, uuid, pair),
                                () -> associations.createAssociation(graphIdentifier, uuid, pair),
                                () ->
                                        associations.replaceAllAssociations(
                                                graphIdentifier, uuid, List.of(pair)),
                                () ->
                                        enumEntries.replaceOrCreateEnumEntry(
                                                graphIdentifier, uuid, entry)))
                .allSatisfy(
                        save ->
                                assertThatThrownBy(save)
                                        .isInstanceOf(ResourceConflictException.class)
                                        .hasMessageContaining("no longer exists"));

        assertThat(export().isIsomorphicWith(original)).isTrue();
    }

    @Test
    void saves_associationWasDeletedWithItsTarget_throwConflictAndChangeNothing() {
        importTurtle(schemaWithMembers());
        var cls = readClass(EX + "M");
        var pair = cls.getAssociationPairs().getFirst();
        updateClassService.deleteClass(graphIdentifier, readClass(EX + "N").getUuid());
        var emptied = readClass(EX + "M");
        emptied.setAssociationPairs(List.of());
        updateClassService.replaceClass(graphIdentifier, emptied);
        var original = export();

        assertThatThrownBy(() -> updateClassService.replaceClass(graphIdentifier, cls))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(EX + "N no longer exists");
        assertThatThrownBy(
                        () ->
                                associationsService()
                                        .replaceAssociation(graphIdentifier, cls.getUuid(), pair))
                .isInstanceOf(ResourceConflictException.class);

        assertThat(export().isIsomorphicWith(original)).isTrue();
    }

    private AssociationsService associationsService() {
        return new AssociationsService(
                databasePort,
                Mappers.getMapper(AssociationPairMapper.class),
                mock(SyncDiagramLayoutUseCase.class));
    }

    /** Class {@code ex:B} has the label "Other", from which the editor builds its IRI. */
    @Test
    void dialogs_classLabelDiffersFromIri_editAndAddMembersOfTheClass() {
        importTurtle(
                PREFIXES
                        + "ex:B a rdfs:Class ; rdfs:label \"Other\"@en ; "
                        + "cims:stereotype uml:enumeration ."
                        + cls("C")
                        + attribute(
                                "B.a",
                                "rdfs:label \"a\"@en ; rdfs:domain ex:B ; cims:dataType ex:T")
                        + association(
                                "B.p",
                                "C.q",
                                "rdfs:label \"p\"@en ; rdfs:domain ex:B ; rdfs:range ex:C")
                        + association(
                                "C.q",
                                "B.p",
                                "rdfs:label \"q\"@en ; rdfs:domain ex:C ; rdfs:range ex:B")
                        + "ex:B.x a ex:B ; rdfs:label \"x\"@en .");
        var uuid = readClass(EX + "B").getUuid();
        var attributes = new AttributesService(databasePort, AttributeMapper.INSTANCE, false);
        var associations = associationsService();
        var enumEntries = new UpdateEnumEntriesService(databasePort, EnumEntryMapper.INSTANCE);
        var expected = export();

        var attribute = readClass(EX + "B").getAttributes().getFirst();
        attribute.setDomain(EX + "Other");
        attribute.setComment("new");
        attributes.replaceAttribute(graphIdentifier, uuid, attribute);
        var pair = readClass(EX + "B").getAssociationPairs().getFirst();
        pair.getFrom().setDomain(EX + "Other");
        pair.getFrom().setComment("new");
        pair.getTo().setRange(new DataTypeDTO("Other", EX, DataTypeDTO.Type.RANGE));
        associations.replaceAssociation(graphIdentifier, uuid, pair);
        var entry = readClass(EX + "B").getEnumEntries().getFirst();
        entry.setType(EX + "Other");
        entry.setComment("new");
        enumEntries.replaceOrCreateEnumEntry(graphIdentifier, uuid, entry);

        for (var member : List.of("B.a", "B.p", "B.x")) {
            expected.getResource(EX + member)
                    .removeAll(RDFS.comment)
                    .addProperty(RDFS.comment, "new");
        }
        assertThat(export().isIsomorphicWith(expected)).isTrue();

        attribute.setUuid(null);
        attribute.setLabel("added");
        attributes.createAttribute(graphIdentifier, uuid, attribute);
        for (var end : List.of(pair.getFrom(), pair.getTo())) {
            end.setUuid(null);
            end.setLabel("added2");
        }
        associations.createAssociation(graphIdentifier, uuid, pair);
        entry.setUuid(null);
        entry.setLabel("added3");
        enumEntries.replaceOrCreateEnumEntry(graphIdentifier, uuid, entry);

        var saved = readClass(EX + "B");
        assertThat(saved.getAttributes()).hasSize(2);
        assertThat(saved.getAssociationPairs()).hasSize(2);
        assertThat(saved.getEnumEntries()).hasSize(2);
        assertThat(readClass(EX + "C").getAssociationPairs()).hasSize(2);
    }

    @Test
    void replaceClass_newTargetOfAssociation_replacesOldTargetInDomainIncludes() {
        importSchema("B");
        var cls = readClass(EX + "C");
        var pair =
                cls.getAssociationPairs().stream()
                        .filter(candidate -> candidate.getFrom().getLabel().equals("q"))
                        .findFirst()
                        .orElseThrow();
        pair.getFrom().getRange().setLabel("D");
        pair.getTo().setDomain(EX + "D");

        updateClassService.replaceClass(graphIdentifier, cls);

        assertThat(includedClassesOf(EX + "A.p")).containsExactlyInAnyOrder(EX + "A", EX + "D");
    }

    @Test
    void replaceClass_targetOfAssociationIsDeleted_keepsAssociationInItsNewClass() {
        importSchema("A");
        updateClassService.deleteClass(graphIdentifier, readClass(EX + "A").getUuid());

        assertUnchangedSavesChangeNothing(Stream.of(EX + "C"));

        assertThat(readClass(EX + "B").getAssociationPairs())
                .extracting(pair -> pair.getFrom().getLabel())
                .containsExactly("p");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "The title of the dataset.")
    void replaceClass_editedCommentOfSeveral_showsItAndKeepsTheOthers(String newComment) {
        importDatasetMetadata();
        var dataset = readClass(DATASET);
        titleOf(dataset).setComment(newComment);

        updateClassService.replaceClass(graphIdentifier, dataset);
        saveUnchanged(DATASET);

        assertThat(titleOf(readClass(DATASET)).getComment()).isEqualTo(newComment);
        assertThat(export().getResource(DCTERMS + "title").listProperties(RDFS.comment).toList())
                .extracting(Statement::getString)
                .hasSize(newComment == null ? 1 : 2)
                .anyMatch(comment -> comment.contains("[CIM context"))
                .doesNotContain("A name given to the resource.");
    }

    @Test
    void replaceClass_newValuesInsteadOfIris_leaveResourceWithThatIriUnchanged() {
        importTurtle(
                PREFIXES
                        + cls("A")
                        + cls("E")
                        + "ex:E.x a ex:E ; rdfs:label \"x\"@en ."
                        + attribute(
                                "A.a",
                                "rdfs:label \"a\"@en ; rdfs:domain ex:A ; rdfs:range ex:E ; "
                                        + "cims:isFixed ex:E.x ; cims:isDefault ex:E.x"));
        var expected = export();
        var stored = expected.getResource(EX + "A.a");
        stored.removeAll(CIMS.isFixed).removeAll(CIMS.isDefault);
        stored.addProperty(CIMS.isFixed, "new").addProperty(CIMS.isDefault, "new");
        var cls = readClass(EX + "A");
        cls.getAttributes().getFirst().setFixedValue("new");
        cls.getAttributes().getFirst().setDefaultValue("new");

        updateClassService.replaceClass(graphIdentifier, cls);

        assertThat(export().isIsomorphicWith(expected)).isTrue();
    }

    private static AttributeDTO titleOf(ClassUMLAdaptedDTO cls) {
        return cls.getAttributes().stream()
                .filter(attribute -> attribute.getLabel().equals("title"))
                .findFirst()
                .orElseThrow();
    }

    private List<String> includedClassesOf(String property) {
        var exported = export();
        return exported.listObjectsOfProperty(
                        exported.getResource(property), SchemaOrg.domainIncludes.getFirst())
                .mapWith(RDFNode::toString)
                .toList();
    }

    @Test
    void replaceClass_renamedClass_renamesItInDomainIncludes() {
        importDatasetMetadata();
        var dataset = readClass(DATASET);
        dataset.setLabel("Renamed");
        dataset.getAttributes()
                .forEach(
                        attribute -> {
                            attribute.setLabel(attribute.getLabel().strip());
                            attribute.setDomain("http://www.w3.org/ns/dcat#Renamed");
                        });

        updateClassService.replaceClass(graphIdentifier, dataset);

        var exported = export();
        assertThat(includedClassesOf(DCTERMS + "title"))
                .containsExactlyInAnyOrder("http://www.w3.org/ns/dcat#Renamed", STATEMENTS);
        assertThat(exported.getResource(DCTERMS + "title").hasProperty(RDFS.domain)).isFalse();
    }

    @Test
    void deleteClass_propertyIncludesAnotherClass_movesPropertyToThatClass() {
        importDatasetMetadata();

        updateClassService.deleteClass(graphIdentifier, readClass(DATASET).getUuid());

        assertThat(readClass(STATEMENTS).getAttributes())
                .extracting(AttributeDTO::getLabel)
                .contains("title", "identifier");
        assertThat(export().contains(ResourceFactory.createResource(DCTERMS + "license"), null))
                .isFalse();
    }

    private static final UUID DIAGRAM = UUID.fromString("0a0a0a0a-0000-4000-8000-000000000001");
    private static final UUID WORKSPACE_DIAGRAM =
            UUID.fromString("0a0a0a0a-0000-4000-8000-000000000002");

    private static final String SCHEMA_WITH_LAYOUT =
            PREFIXES
                    + cls("A")
                    + cls("B")
                    + cls("C")
                    + "ex:P a cims:ClassCategory ; rdfs:label \"P\"@en ; "
                    + "<http://example.org#uuid> \"%s\" . ".formatted(DIAGRAM)
                    + "ex:A cims:belongsToCategory ex:P . ex:B cims:belongsToCategory ex:P . "
                    + "ex:C cims:belongsToCategory ex:P . "
                    + association(
                            "A.parent",
                            "A.child",
                            "rdfs:label \"parent\"@en ; rdfs:domain ex:A ; rdfs:range ex:A")
                    + association(
                            "A.child",
                            "A.parent",
                            "rdfs:label \"child\"@en ; rdfs:domain ex:A ; rdfs:range ex:A")
                    + association(
                            "A.b",
                            "B.a",
                            "rdfs:label \"b\"@en ; rdfs:domain ex:A ; rdfs:range ex:B")
                    + association(
                            "B.a",
                            "A.b",
                            "rdfs:label \"a\"@en ; rdfs:domain ex:B ; rdfs:range ex:A");

    @Test
    void replaceClass_renamedClass_keepsTheCourseOfItsAssociations() {
        layOutSchema();
        var cls = readClass(EX + "A");
        rename(cls, "Renamed");

        serviceWithLayout().replaceClass(graphIdentifier, cls);

        assertThat(readClass(EX + "Renamed").getAssociationPairs()).hasSize(3);
        assertThat(bendPointsInSchemaDiagram("parent", "child")).isEqualTo(1);
        assertThat(bendPointsInSchemaDiagram("b", "a")).isEqualTo(1);
        assertThat(bendPointsInWorkspaceDiagram("Renamed.parent", "Renamed.child")).isEqualTo(1);
        assertThat(bendPointsInWorkspaceDiagram("Renamed.b", "B.a")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "Renamed"})
    void replaceClass_retargetedAssociation_dropsOnlyItsCourse(String newLabel) {
        layOutSchema();
        var cls = readClass(EX + "A");
        rename(cls, newLabel);
        retarget(cls, "b", "C");

        serviceWithLayout().replaceClass(graphIdentifier, cls);

        assertThat(bendPointsInSchemaDiagram("b", "a")).isZero();
        assertThat(bendPointsInSchemaDiagram("parent", "child")).isEqualTo(1);
        assertThat(bendPointsInWorkspaceDiagram(newLabel + ".parent", newLabel + ".child"))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "Renamed"})
    void replaceClass_associationRetargetedToItsOwnClass_dropsItsCourse(String newLabel) {
        layOutSchema();
        var cls = readClass(EX + "A");
        rename(cls, newLabel);
        retarget(cls, "b", newLabel);

        serviceWithLayout().replaceClass(graphIdentifier, cls);

        assertThat(bendPointsInSchemaDiagram("b", "a")).isZero();
    }

    @Test
    void replaceClass_renamedButStillDefinedInAnotherSchema_keepsItsPositionInItsDiagram() {
        layOutSchema();
        var otherSchema =
                new GraphIdentifier(graphIdentifier.workspaceName(), "http://example.org/other");
        TestWorkspaces.createGraph(
                databasePort,
                otherSchema,
                parse(
                        new MockMultipartFile(
                                "file",
                                "schema.ttl",
                                "text/turtle",
                                (PREFIXES + cls("A")).getBytes(StandardCharsets.UTF_8))));
        var cls = readClass(EX + "A");
        rename(cls, "Renamed");

        serviceWithLayout().replaceClass(graphIdentifier, cls);

        var position = positionInWorkspaceDiagram("Renamed");
        assertThat(position.getX()).isEqualTo(100);
        assertThat(position.getY()).isEqualTo(200);
        assertThat(bendPointsInWorkspaceDiagram("Renamed.b", "B.a")).isEqualTo(1);
    }

    private UpdateClassService serviceWithLayout() {
        var layoutService = new UpdateClassLayoutService(databasePort, packageMapper);
        var syncService = new SyncDiagramLayoutService(databasePort);
        return new UpdateClassService(
                databasePort,
                classMapper,
                packageMapper,
                layoutService,
                layoutService,
                layoutService,
                false,
                layoutService,
                new CustomDiagramService(databasePort, workspaceName -> List.of(), syncService),
                syncService);
    }

    /** Shows all classes in a diagram of the schema and of the workspace, each edge with a bend. */
    private void layOutSchema() {
        importTurtle(SCHEMA_WITH_LAYOUT);
        var classes = Stream.of("A", "B", "C").map(label -> readClass(EX + label)).toList();
        var workspaceName = graphIdentifier.workspaceName();
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var shown =
                    classes.stream()
                            .map(
                                    cls ->
                                            new ClassInDiagram(
                                                    cls.getUuid(), graphIdentifier.schemaName()))
                            .toList();
            transaction
                    .diagrams()
                    .put(WORKSPACE_DIAGRAM, new CustomDiagram(WORKSPACE_DIAGRAM, "diagram", shown));
            transaction.commit("diagram");
        }
        var classLayout = new UpdateClassLayoutService(databasePort, packageMapper);
        classLayout.updateClassPositions(
                graphIdentifier,
                DIAGRAM,
                classes.stream().map(cls -> positionOf(cls.getUuid())).toList());
        classLayout.updateClassPositions(
                workspaceName,
                WORKSPACE_DIAGRAM,
                Stream.of("A", "B", "C").map(label -> positionOf(merged(label))).toList());
        var a = classes.get(0).getUuid();
        var b = classes.get(1).getUuid();
        var edgeLayout = new UpdateEdgeLayoutDataService(databasePort);
        edgeLayout.updateEdgeLayouts(
                graphIdentifier,
                DIAGRAM,
                List.of(
                        edgeWithBend(uuidOf("parent"), uuidOf("child"), a, a),
                        edgeWithBend(uuidOf("b"), uuidOf("a"), a, b)));
        edgeLayout.updateEdgeLayouts(
                workspaceName,
                WORKSPACE_DIAGRAM,
                List.of(
                        edgeWithBend(
                                merged("A.parent"), merged("A.child"), merged("A"), merged("A")),
                        edgeWithBend(merged("A.b"), merged("B.a"), merged("A"), merged("B"))));
        assertThat(bendPointsInSchemaDiagram("parent", "child")).isEqualTo(1);
        assertThat(bendPointsInSchemaDiagram("b", "a")).isEqualTo(1);
        assertThat(bendPointsInWorkspaceDiagram("A.parent", "A.child")).isEqualTo(1);
        assertThat(bendPointsInWorkspaceDiagram("A.b", "B.a")).isEqualTo(1);
    }

    /** Renames a class like the editor, which also names it in its association ends. */
    private static void rename(ClassUMLAdaptedDTO cls, String newLabel) {
        var oldLabel = cls.getLabel();
        cls.setLabel(newLabel);
        for (var pair : cls.getAssociationPairs()) {
            for (var end : List.of(pair.getFrom(), pair.getTo())) {
                if (end.getDomain().equals(EX + oldLabel)) {
                    end.setDomain(EX + newLabel);
                }
                if (end.getRange().getLabel().equals(oldLabel)) {
                    end.getRange().setLabel(newLabel);
                }
            }
        }
    }

    private static void retarget(ClassUMLAdaptedDTO cls, String association, String newTarget) {
        var pair =
                cls.getAssociationPairs().stream()
                        .filter(candidate -> candidate.getFrom().getLabel().equals(association))
                        .findFirst()
                        .orElseThrow();
        pair.getFrom().getRange().setLabel(newTarget);
        pair.getTo().setDomain(EX + newTarget);
    }

    private static UUID merged(String label) {
        return CrossProfileUtils.mergedUuid(EX + label);
    }

    /** The UUID of the association end with the given label. */
    private UUID uuidOf(String label) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var model =
                    ModelFactory.createModelForGraph(
                            transaction.graph(graphIdentifier.schemaName()).getRdfGraph());
            var end = model.listSubjectsWithProperty(RDFS.label, label, "en").next();
            return UUID.fromString(end.getProperty(RDFA.uuid).getString());
        }
    }

    private static ClassPositionDTO positionOf(UUID classUUID) {
        var position = new ClassPositionDTO();
        position.setClassUUID(classUUID);
        position.setXPosition(100);
        position.setYPosition(200);
        return position;
    }

    private static EdgeLayoutDTO edgeWithBend(
            UUID sourceEnd, UUID targetEnd, UUID sourceClass, UUID targetClass) {
        var edge = new EdgeLayoutDTO();
        edge.setKind(EdgeLayoutDTO.Kind.ASSOCIATION);
        edge.setSourceObject(sourceEnd);
        edge.setTargetObject(targetEnd);
        edge.setSourceClass(sourceClass);
        edge.setTargetClass(targetClass);
        edge.setPoints(List.of(new EdgePointDTO(UUID.randomUUID().toString(), 50, 50, null)));
        return edge;
    }

    private int bendPointsInSchemaDiagram(String from, String to) {
        var edge = EdgeKey.association(uuidOf(from), uuidOf(to));
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            return bendPoints(
                    transaction
                            .graph(graphIdentifier.schemaName())
                            .getDiagramLayout()
                            .getDiagramLayoutModel(),
                    DIAGRAM,
                    edge);
        }
    }

    private int bendPointsInWorkspaceDiagram(String from, String to) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            return bendPoints(
                    transaction.layout().getDiagramLayoutModel(),
                    WORKSPACE_DIAGRAM,
                    EdgeKey.association(merged(from), merged(to)));
        }
    }

    private static int bendPoints(Model layout, UUID diagram, EdgeKey edge) {
        return DLObjectFetcher.fetchDiagramEdgeDOs(layout, new MRID(diagram)).stream()
                .filter(edgeDO -> edge.equals(EdgeKey.of(edgeDO)))
                .mapToInt(edgeDO -> DLObjectFetcher.fetchDOPsForDO(layout, edgeDO.getMRID()).size())
                .sum();
    }

    private XYZPosition positionInWorkspaceDiagram(String label) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var layout = transaction.layout().getDiagramLayoutModel();
            return DLObjectFetcher.fetchDiagramClassDOs(layout, new MRID(WORKSPACE_DIAGRAM))
                    .stream()
                    .filter(
                            classDO ->
                                    merged(label)
                                            .equals(
                                                    classDO.getBelongsToIdentifiedObject()
                                                            .getUuid()))
                    .map(classDO -> DLObjectFetcher.fetchDOPsForDO(layout, classDO.getMRID()))
                    .map(points -> points.getFirst().getPosition())
                    .findFirst()
                    .orElseThrow();
        }
    }
}
