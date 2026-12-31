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

package org.rdfarchitect.services.dl;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.dl.ClassPositionDTO;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.api.dto.rendering.svelteflow.SvelteFlowDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.NodeDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.models.cim.rendering.GraphFilter;
import org.rdfarchitect.services.GetRenderingDataService;
import org.rdfarchitect.services.dl.select.QueryDiagramLayoutService;
import org.rdfarchitect.services.dl.update.classlayout.UpdateClassLayoutService;
import org.rdfarchitect.services.rendering.GraphToCIMCollectionConverterService;
import org.rdfarchitect.services.rendering.svelteflow.RenderCIMFacadeCollectionSvelteFlowService;
import org.rdfarchitect.services.update.graph.GraphImportListener;
import org.rdfarchitect.services.update.graph.ImportGraphsService;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * The import no longer writes diagram layout data. This pins down the behaviour it relies on
 * instead: an imported class is rendered even though it has no layout data, and the positions the
 * editor sends after laying the diagram out create that layout data on the fly.
 */
class LazyDiagramLayoutTest {

    private static final String SCHEMA =
            """
            @prefix rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
            @prefix ex:   <http://example.com#> .

            ex:Package_gadgets a cims:ClassCategory ; rdfs:label "gadgets"@en .

            ex:Gadget a rdfs:Class ;
                rdfs:label             "Gadget"@en ;
                cims:belongsToCategory ex:Package_gadgets .

            ex:Widget a rdfs:Class ;
                rdfs:label             "Widget"@en ;
                cims:belongsToCategory ex:Package_gadgets .
            """;

    private DatabasePort databasePort;
    private GraphToCIMCollectionConverterService converter;
    private GetRenderingDataService renderingDataService;
    private UpdateClassLayoutService classLayoutService;
    private GraphIdentifier graphIdentifier;

    @BeforeEach
    void setUp() {
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        converter = new GraphToCIMCollectionConverterService(databasePort);
        renderingDataService =
                new GetRenderingDataService(
                        databasePort,
                        new RenderCIMFacadeCollectionSvelteFlowService(),
                        workspaceName -> List.of(),
                        new QueryDiagramLayoutService(databasePort));
        classLayoutService =
                new UpdateClassLayoutService(databasePort, Mappers.getMapper(PackageMapper.class));

        var file =
                new MockMultipartFile(
                        "files",
                        "gadgets.ttl",
                        "text/turtle",
                        SCHEMA.getBytes(StandardCharsets.UTF_8));
        var result =
                new ImportGraphsService(databasePort)
                        .importGraphs("ds", List.of(file), null, GraphImportListener.NOOP);
        assertThat(result.failedFileNames()).isEmpty();
        graphIdentifier = new GraphIdentifier("ds", result.importedSchemaNames().getFirst());
    }

    @Test
    void importedGraph_hasNoLayoutDataButStillRendersItsClasses() {
        var packageUUID = onlyPackageUUID();

        assertThat(diagramExists(packageUUID)).isFalse();

        var nodes = renderPackage(packageUUID);

        assertThat(nodes)
                .extracting(node -> node.getData().getLabel())
                .containsOnly("Gadget", "Widget");
        assertThat(nodes)
                .allSatisfy(
                        node -> {
                            assertThat(node.getPosition().getX()).isZero();
                            assertThat(node.getPosition().getY()).isZero();
                            assertThat(node.getData().isNeedsLayout()).isTrue();
                        });
    }

    @Test
    void positionsSentAfterLayouting_createLayoutDataAndSurviveTheNextRender() {
        var packageUUID = onlyPackageUUID();
        var gadgetUUID = nodeUUID("Gadget", renderPackage(packageUUID));

        var position = new ClassPositionDTO();
        position.setClassUUID(gadgetUUID);
        position.setXPosition(120.0F);
        position.setYPosition(340.0F);
        classLayoutService.updateClassPositions(graphIdentifier, packageUUID, List.of(position));

        assertThat(diagramExists(packageUUID)).isTrue();

        var nodes = renderPackage(packageUUID);
        var gadget =
                nodes.stream()
                        .filter(node -> node.getId().equals(gadgetUUID))
                        .findFirst()
                        .orElseThrow();
        assertThat(gadget.getPosition().getX()).isEqualTo(120.0F);
        assertThat(gadget.getPosition().getY()).isEqualTo(340.0F);
        assertThat(gadget.getData().isNeedsLayout()).isFalse();
        assertThat(nodes)
                .filteredOn(node -> !node.getId().equals(gadgetUUID))
                .allSatisfy(node -> assertThat(node.getData().isNeedsLayout()).isTrue());
    }

    @Test
    void getRenderingData_classAddedWithoutAPosition_marksItAsNotLaidOut() {
        var packageUUID = onlyPackageUUID();
        var gadgetUUID = nodeUUID("Gadget", renderPackage(packageUUID));
        classLayoutService.createClassLayoutData(
                graphIdentifier,
                PackageDTO.builder()
                        .uuid(packageUUID)
                        .label("gadgets")
                        .prefix("http://example.org#")
                        .build(),
                "Gadget",
                gadgetUUID,
                null);

        assertThat(diagramExists(packageUUID)).isTrue();
        assertThat(needsLayout(packageUUID, gadgetUUID)).isTrue();
    }

    @Test
    void getRenderingData_classMovedToTheOrigin_marksItAsLaidOut() {
        var packageUUID = onlyPackageUUID();
        var gadgetUUID = nodeUUID("Gadget", renderPackage(packageUUID));
        sendPosition(packageUUID, gadgetUUID, 120.0F, 80.0F);

        sendPosition(packageUUID, gadgetUUID, 0.0F, 0.0F);

        assertThat(needsLayout(packageUUID, gadgetUUID)).isFalse();
    }

    private boolean needsLayout(UUID packageUUID, UUID classUUID) {
        return renderPackage(packageUUID).stream()
                .filter(node -> node.getId().equals(classUUID))
                .findFirst()
                .orElseThrow()
                .getData()
                .isNeedsLayout();
    }

    private UUID onlyPackageUUID() {
        var packages = converter.convert(graphIdentifier, new GraphFilter(false)).getPackages();
        assertThat(packages).hasSize(1);
        return packages.getFirst().getUuid();
    }

    private List<NodeDTO> renderPackage(UUID packageUUID) {
        var filter = new GraphFilter(true);
        filter.setIncludePropertiesFromOtherProfiles(false);
        filter.setPackageUUID(packageUUID.toString());
        var rendering = renderingDataService.getRenderingData(graphIdentifier, filter, packageUUID);
        return ((SvelteFlowDTO) rendering).getNodes();
    }

    private UUID nodeUUID(String label, List<NodeDTO> nodes) {
        return nodes.stream()
                .filter(node -> label.equals(node.getData().getLabel()))
                .map(NodeDTO::getId)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void firstLayoutOfADiagram_isNotSomethingTheUserCanUndo() {
        var packageUUID = onlyPackageUUID();
        var gadgetUUID = nodeUUID("Gadget", renderPackage(packageUUID));
        var entriesBefore = databasePort.listChanges(graphIdentifier.workspaceName()).size();

        sendPosition(packageUUID, gadgetUUID, 120.0F, 80.0F);

        assertThat(databasePort.listChanges(graphIdentifier.workspaceName()))
                .as("the layout the editor computes on opening a diagram")
                .hasSize(entriesBefore);
        assertThat(diagramExists(packageUUID)).isTrue();
    }

    @Test
    void movingAClassInALaidOutDiagram_isUndoable() {
        var packageUUID = onlyPackageUUID();
        var gadgetUUID = nodeUUID("Gadget", renderPackage(packageUUID));
        sendPosition(packageUUID, gadgetUUID, 120.0F, 80.0F);
        var entriesBefore = databasePort.listChanges(graphIdentifier.workspaceName()).size();

        sendPosition(packageUUID, gadgetUUID, 300.0F, 400.0F);

        assertThat(databasePort.listChanges(graphIdentifier.workspaceName()))
                .hasSize(entriesBefore + 1);
    }

    @Test
    void movingClasses_isRecordedUnderThePackageName_notItsId() {
        var packageUUID = onlyPackageUUID();
        var gadgetUUID = nodeUUID("Gadget", renderPackage(packageUUID));
        sendPosition(packageUUID, gadgetUUID, 120.0F, 80.0F);

        sendPosition(packageUUID, gadgetUUID, 300.0F, 400.0F);

        assertThat(databasePort.listChanges(graphIdentifier.workspaceName()).getFirst().message())
                .doesNotContain(packageUUID.toString())
                .isEqualTo("Moved classes in package \"gadgets\"");
    }

    private void sendPosition(UUID packageUUID, UUID classUUID, float x, float y) {
        var position = new ClassPositionDTO();
        position.setClassUUID(classUUID);
        position.setXPosition(x);
        position.setYPosition(y);
        classLayoutService.updateClassPositions(graphIdentifier, packageUUID, List.of(position));
    }

    private boolean diagramExists(UUID packageUUID) {
        var model = layoutModelOf(graphIdentifier);
        return DLObjectFetcher.fetchDiagram(model, packageUUID) != null;
    }

    private Model layoutModelOf(GraphIdentifier identifier) {
        try (var transaction =
                databasePort.beginTransaction(identifier.workspaceName(), ReadWrite.READ)) {
            return ModelFactory.createDefaultModel()
                    .add(
                            transaction
                                    .graph(identifier.schemaName())
                                    .getDiagramLayout()
                                    .getDiagramLayoutModel());
        }
    }
}
