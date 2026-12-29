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

package org.rdfarchitect.services.select;

import static org.assertj.core.api.Assertions.assertThat;

import static utils.TestUtils.readMultipartFileFromFile;

import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.api.dto.ClassDTO;
import org.rdfarchitect.api.dto.ClassMapper;
import org.rdfarchitect.api.dto.ClassUMLAdaptedMapper;
import org.rdfarchitect.api.dto.SuperClassDTO;
import org.rdfarchitect.api.dto.enumentries.EnumEntryDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.rdf.graph.source.builder.implementations.GraphFileSourceBuilderImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import utils.TestWorkspaces;

import java.util.UUID;

@SpringBootTest
class QueryClassServiceTest {

    private QueryClassService queryClassService;
    private DatabasePort databasePort;
    private final GraphIdentifier graphIdentifier =
            new GraphIdentifier("default", "http://example.org/graph");

    @Autowired private ClassUMLAdaptedMapper umlAdaptedClassMapper;
    @Autowired private ClassMapper classMapper;
    @Autowired private SuperClassResolver superClassResolver;

    private static final String PATH = "src/test/java/org/rdfarchitect/services/update/";
    private static final String PREFIX = "http://example.org#";
    private static final String CLASS_UUID = "43836908-c7f7-4749-bb8b-3ac9250de655";
    private static final String ENUM_PATH = "src/test/java/org/rdfarchitect/services/select/";
    private static final String ENUM_UUID = "6f3c2d1e-5b4a-4c3d-9e8f-7a6b5c4d3e2f";
    private static final String SUB_ENUM_UUID = "6f3c2d1e-5b4a-4c3d-9e8f-7a6b5c4d3e30";
    private static final String LABELS_CHILD_UUID = "6f3c2d1e-5b4a-4c3d-9e8f-7a6b5c4d3e41";
    private static final String LABELS_TWO_UUID = "6f3c2d1e-5b4a-4c3d-9e8f-7a6b5c4d3e42";
    private final GraphIdentifier labelsGraphIdentifier =
            new GraphIdentifier("default", "http://example.org/labels");
    private final GraphIdentifier enumGraphIdentifier =
            new GraphIdentifier("default", "http://example.org/enums");
    private static final String MULTI_CHILD_UUID = "6f3c2d1e-5b4a-4c3d-9e8f-7a6b5c4d3e31";
    private final GraphIdentifier superClassGraphIdentifier =
            new GraphIdentifier("default", "http://example.org/superclasses");

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        queryClassService =
                new QueryClassService(
                        databasePort, umlAdaptedClassMapper, classMapper, superClassResolver);
        var file = readMultipartFileFromFile(PATH, "class.ttl");
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(file)
                        .setGraphName(graphIdentifier.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, graphIdentifier, graphSource.graph());
    }

    @Test
    @DisplayName("lists an enum entry with several stereotypes or labels once")
    void getClassInformation_enumEntryWithTwoStereotypes_returnsEntryOnce() {
        loadEnumEntries();

        var classDTO = queryClassService.getClassInformation(enumGraphIdentifier, ENUM_UUID, false);

        assertThat(classDTO.getEnumEntries())
                .extracting(EnumEntryDTO::getLabel)
                .containsExactlyInAnyOrder("a", "b", "c");
        assertThat(classDTO.getEnumEntries())
                .filteredOn(entry -> entry.getLabel().equals("a"))
                .extracting(EnumEntryDTO::getStereotype)
                .containsExactly("enum");
    }

    @Test
    @DisplayName("lists an enum entry that has no stereotype")
    void getClassInformation_enumEntryWithoutStereotype_returnsEntry() {
        loadEnumEntries();

        var classDTO = queryClassService.getClassInformation(enumGraphIdentifier, ENUM_UUID, false);

        assertThat(classDTO.getEnumEntries()).extracting(EnumEntryDTO::getLabel).contains("c");
    }

    @Test
    @DisplayName("lists an inherited enum entry with several stereotypes once")
    void getClassInformation_inheritedEnumEntryWithTwoStereotypes_returnsEntryOnce() {
        loadEnumEntries();

        var classDTO =
                queryClassService.getClassInformation(enumGraphIdentifier, SUB_ENUM_UUID, true);

        assertThat(classDTO.getSuperClass().getEnumEntries())
                .extracting(EnumEntryDTO::getLabel)
                .containsExactlyInAnyOrder("a", "b", "c");
    }

    @Test
    @DisplayName("reports a class that is only referenced by other resources as external")
    void getClassInformation_referencedOnlyResource_returnsExternalClass() {
        var referencedUuid = addReferencedOnlyResource("ghost");

        var classDTO =
                queryClassService.getClassInformation(
                        graphIdentifier, referencedUuid.toString(), true);

        assertThat(classDTO).isNotNull();
        assertThat(classDTO.getExternal()).isTrue();
        assertThat(classDTO.getUuid()).isEqualTo(referencedUuid);
        assertThat(classDTO.getPrefix()).isEqualTo(PREFIX);
        assertThat(classDTO.getLabel()).isEqualTo("ghost");
        assertThat(classDTO.getStereotypes()).isEmpty();
    }

    @Test
    @DisplayName("does not mark a class defined in the graph as external")
    void getClassInformation_definedClass_doesNotSetExternal() {
        var classDTO = queryClassService.getClassInformation(graphIdentifier, CLASS_UUID, true);

        assertThat(classDTO).isNotNull();
        assertThat(classDTO.getExternal()).isNull();
        assertThat(classDTO.getLabel()).isEqualTo("oldLabel");
    }

    @Test
    @DisplayName("returns nothing for a uuid that no resource carries")
    void getClassInformation_unknownUuid_returnsNull() {
        var classDTO =
                queryClassService.getClassInformation(
                        graphIdentifier, UUID.randomUUID().toString(), true);

        assertThat(classDTO).isNull();
    }

    @Test
    @DisplayName("lists the ancestors of a class and nothing else")
    void listSuperClasses_returnsTheChainAboveTheClass() {
        // A class is looked up by uuid, and the chain walks on by resolving each superclass uri
        // back to one. Taking the uri for a uuid finds nothing and leaves a null in the list.
        var superClasses = queryClassService.listSuperClasses(graphIdentifier, uuidOf("subClass"));

        assertThat(superClasses).doesNotContainNull();
        assertThat(superClasses).extracting(ClassDTO::getLabel).containsExactly("oldLabel");
    }

    @Test
    @DisplayName("lists nothing for a class that has no superclass")
    void listSuperClasses_classWithoutASuperClass_isEmpty() {
        assertThat(queryClassService.listSuperClasses(graphIdentifier, UUID.fromString(CLASS_UUID)))
                .isEmpty();
    }

    @Test
    @DisplayName("lists a member once if its class or type has labels in several languages")
    void getClassInformation_memberOfClassWithSeveralLabels_returnsMemberOnce() {
        loadSeveralLabels();

        var childDTO =
                queryClassService.getClassInformation(
                        labelsGraphIdentifier, LABELS_CHILD_UUID, true);
        var twoDTO =
                queryClassService.getClassInformation(labelsGraphIdentifier, LABELS_TWO_UUID, true);

        assertThat(childDTO.getAttributes()).hasSize(1);
        assertThat(childDTO.getAssociationPairs()).hasSize(1);
        assertThat(twoDTO.getAssociationPairs()).hasSize(1);
        assertThat(twoDTO.getLabel()).isEqualTo("Two");
    }

    @Test
    @DisplayName("names the iri of a superclass whose label differs from it")
    void getClassInformation_superClassLabelDiffersFromIri_returnsIri() {
        loadSeveralLabels();

        var classDTO =
                queryClassService.getClassInformation(
                        labelsGraphIdentifier, LABELS_CHILD_UUID, true);

        assertThat(classDTO.getSuperClass().getIri()).isEqualTo(PREFIX + "DemoZone");
    }

    private void loadSeveralLabels() {
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(readMultipartFileFromFile(ENUM_PATH, "several-labels.ttl"))
                        .setGraphName(labelsGraphIdentifier.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, labelsGraphIdentifier, graphSource.graph());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("picks the first superclass by uri, however the superclasses are read")
    void getClassInformation_severalSuperClasses_returnsFirstByUri(boolean includeSuperClasses) {
        loadSuperClasses();

        var classDTO =
                queryClassService.getClassInformation(
                        superClassGraphIdentifier, MULTI_CHILD_UUID, includeSuperClasses);

        assertThat(classDTO.getSuperClass().getLabel()).isEqualTo("Bay");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("names a superclass by its uri, not by its label")
    void getClassInformation_superClassLabelDiffersFromUri_returnsNameFromUri(
            boolean includeSuperClasses) {
        var classDTO =
                queryClassService.getClassInformation(
                        graphIdentifier, uuidOf("subClass").toString(), includeSuperClasses);

        assertThat(classDTO.getSuperClass().getPrefix()).isEqualTo(PREFIX);
        assertThat(classDTO.getSuperClass().getLabel()).isEqualTo("class");
    }

    @Test
    @DisplayName("lists a superclass with labels in two languages once")
    void getClassInformation_superClassesWithTwoLabels_returnsEachOnce() {
        loadSuperClasses();
        addGermanLabel("Bay");
        addGermanLabel("Switch");

        var classDTO =
                queryClassService.getClassInformation(
                        superClassGraphIdentifier, MULTI_CHILD_UUID, false);

        assertThat(classDTO.getSuperClass().getLabel()).isEqualTo("Bay");
        assertThat(classDTO.getFurtherSuperClasses())
                .extracting(SuperClassDTO::getLabel)
                .containsExactly("Line", "Switch", "Terminal", "Zone");
    }

    @Test
    @DisplayName("lists the superclasses closest first and those of the same distance by uri")
    void getClassesReferencingThisClass_severalSuperClasses_returnsClosestFirstThenByUri() {
        loadSuperClasses();

        var relations =
                queryClassService.getClassesReferencingThisClass(
                        superClassGraphIdentifier, UUID.fromString(MULTI_CHILD_UUID));

        assertThat(relations.getClassesReferencingThisClass().get("superClasses"))
                .extracting(ClassDTO::getLabel)
                .containsExactly("Bay", "Line", "Switch", "Terminal", "Zone", "Area", "Yard");
    }

    private void loadSuperClasses() {
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(readMultipartFileFromFile(ENUM_PATH, "several-superclasses.ttl"))
                        .setGraphName(superClassGraphIdentifier.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, superClassGraphIdentifier, graphSource.graph());
    }

    private void addGermanLabel(String className) {
        try (var transaction =
                databasePort.beginTransaction(
                        superClassGraphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            transaction
                    .graph(superClassGraphIdentifier.schemaName())
                    .getRdfGraph()
                    .add(
                            NodeFactory.createURI(PREFIX + className),
                            RDFS.label.asNode(),
                            NodeFactory.createLiteralLang(className + "-de", "de"));
            transaction.commit("added a German label");
        }
    }

    private void loadEnumEntries() {
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(readMultipartFileFromFile(ENUM_PATH, "enum-entries.ttl"))
                        .setGraphName(enumGraphIdentifier.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, enumGraphIdentifier, graphSource.graph());
    }

    /** The uuid the graph minted for the resource named {@code label} under {@link #PREFIX}. */
    private UUID uuidOf(String label) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var model =
                    ModelFactory.createModelForGraph(
                            transaction.graph(graphIdentifier.schemaName()).getRdfGraph());
            return UUID.fromString(
                    model.getResource(PREFIX + label).getProperty(RDFA.uuid).getString());
        }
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
}
