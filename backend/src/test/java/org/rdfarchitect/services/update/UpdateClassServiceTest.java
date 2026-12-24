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
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import utils.TestWorkspaces;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
        var content = SCHEMA.formatted(rangeOfQ).getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "schema.ttl", "text/turtle", content);
        TestWorkspaces.createGraph(databasePort, graphIdentifier, parse(file));
    }

    /** Saves a class as the editor does, with multiplicities in the notation of the editor. */
    private void saveUnchanged(String uri) {
        var cls = readClass(uri);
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
}
