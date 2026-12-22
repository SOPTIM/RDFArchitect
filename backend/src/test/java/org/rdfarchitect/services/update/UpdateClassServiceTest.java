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
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.ClassUMLAdaptedDTO;
import org.rdfarchitect.api.dto.ClassUMLAdaptedMapper;
import org.rdfarchitect.api.dto.attributes.AttributeDTO;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.umladapted.CIMUMLObjectFactory;
import org.rdfarchitect.rdf.graph.source.builder.implementations.GraphFileSourceBuilderImpl;
import org.rdfarchitect.services.diagrams.CustomDiagramService;
import org.rdfarchitect.services.dl.update.SyncDiagramLayoutUseCase;
import org.rdfarchitect.services.dl.update.classlayout.UpdateClassLayoutService;
import org.rdfarchitect.services.select.QueryGraphService;
import org.rdfarchitect.services.update.classes.UpdateClassService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.multipart.MultipartFile;

import utils.TestWorkspaces;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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

    private static final String DATASET = "http://www.w3.org/ns/dcat#Dataset";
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

    private static Set<Statement> classStatements(Model model) {
        return Stream.concat(Stream.of(RDFS.domain), SchemaOrg.domainIncludes.stream())
                .flatMap(
                        predicate ->
                                model
                                        .listStatements(null, predicate, (RDFNode) null)
                                        .toList()
                                        .stream())
                .collect(Collectors.toSet());
    }

    @Test
    void replaceClass_propertiesWithDomainIncludesOnly_keepsIrisAndDomainIncludes()
            throws IOException {
        var file = importDatasetMetadata();
        var original = ModelFactory.createDefaultModel().read(file.getInputStream(), null);
        var dataset = readClass(DATASET);
        assertThat(dataset.getAttributes())
                .extracting(AttributeDTO::getLabel)
                .contains("title")
                .doesNotHaveDuplicates();
        assertThat(classStatements(export())).isEqualTo(classStatements(original));

        // the editor accepts no labels with whitespace
        dataset.getAttributes()
                .forEach(attribute -> attribute.setLabel(attribute.getLabel().strip()));
        updateClassService.replaceClass(graphIdentifier, dataset);

        assertThat(classStatements(export())).isEqualTo(classStatements(original));
        // dcterms:title has two comments, the editor shows one
        assertThat(export().getResource(DCTERMS + "title").listProperties(RDFS.comment).toList())
                .hasSize(2);
        assertThat(readClass(DATASET).getAssociationPairs())
                .hasSameSizeAs(dataset.getAssociationPairs());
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
        assertThat(
                        exported.listObjectsOfProperty(
                                        exported.getResource(DCTERMS + "title"),
                                        SchemaOrg.domainIncludes.getFirst())
                                .mapWith(RDFNode::toString)
                                .toList())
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
}
