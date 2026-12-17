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

package org.rdfarchitect.services.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.rdfarchitect.services.archive.ArchiveFiles.assertContainsEverythingOf;
import static org.rdfarchitect.services.archive.ArchiveFiles.unzip;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.dl.ClassPositionDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.config.AppVersionResolver;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.dl.data.dto.DiagramObject;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceService;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceService;
import org.rdfarchitect.services.dl.update.DiagramLayoutServiceUtils;
import org.rdfarchitect.services.dl.update.classlayout.UpdateClassLayoutService;
import org.rdfarchitect.services.dl.update.edgelayout.EdgeLayoutSync;
import org.rdfarchitect.services.update.graph.ImportProgressListener;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;

class WorkspaceArchiveRoundTripTest {

    private DatabasePort databasePort;
    private CgmesWorkspace cgmes;
    private ExportWorkspaceService exportService;
    private ImportWorkspaceService importService;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        cgmes = new CgmesWorkspace(databasePort);
        exportService = new ExportWorkspaceService(databasePort, new AppVersionResolver("1.2.3"));
        importService = new ImportWorkspaceService(databasePort);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void exportImportExport_givesTheSameArchive() {
        cgmes.build(
                "original",
                List.of(
                        CgmesWorkspace.HEADER,
                        CgmesWorkspace.TOPOLOGY,
                        CgmesWorkspace.DIAGRAM_LAYOUT));
        var exported = exportService.exportWorkspace("original");

        importService.importWorkspace(
                "imported", new ByteArrayInputStream(exported), ImportProgressListener.NOOP);
        var reexported = unzip(exportService.exportWorkspace("imported"));

        var original = unzip(exported);
        assertThat(reexported.keySet()).isEqualTo(original.keySet());
        assertContainsEverythingOf(original, reexported);
    }

    @Test
    void importedWorkspace_drawsItsDiagramsWhereTheOriginalDid() {
        var schemaNames =
                cgmes.build("original", List.of(CgmesWorkspace.HEADER, CgmesWorkspace.TOPOLOGY));
        var exported = exportService.exportWorkspace("original");

        importService.importWorkspace(
                "imported", new ByteArrayInputStream(exported), ImportProgressListener.NOOP);

        for (var schemaName : schemaNames) {
            assertThat(cgmes.positionsOfFirstPackage("imported", schemaName))
                    .as(schemaName)
                    .isNotEmpty()
                    .isEqualTo(cgmes.positionsOfFirstPackage("original", schemaName));
        }
    }

    @Test
    void importedWorkspace_missingAndKeptEdgeDiagramObjects_needNoLayoutAfterALaterMove() {
        var schemaName =
                cgmes.build("original", List.of(CgmesWorkspace.HEADER, CgmesWorkspace.TOPOLOGY))
                        .getLast();
        var packageUUID = cgmes.firstPackage(new GraphIdentifier("original", schemaName));
        var keptEdge =
                deleteAllButOneEdgeDiagramObject(
                        new GraphIdentifier("original", schemaName), packageUUID);
        assertThat(needsLayout(new GraphIdentifier("original", schemaName), keptEdge)).isTrue();
        var exported = exportService.exportWorkspace("original");

        importService.importWorkspace(
                "imported", new ByteArrayInputStream(exported), ImportProgressListener.NOOP);
        var imported = new GraphIdentifier("imported", schemaName);
        var edgeDOs = edgeDOs(imported, packageUUID);
        var classDO =
                DLObjectFetcher.fetchDiagramClassDOs(layoutOf(imported), new MRID(packageUUID))
                        .getFirst();
        new UpdateClassLayoutService(databasePort, Mappers.getMapper(PackageMapper.class))
                .updateClassPositions(
                        imported,
                        packageUUID,
                        List.of(position(classDO.getBelongsToIdentifiedObject().getUuid())));

        assertThat(edgeDOs)
                .hasSizeGreaterThan(1)
                .extracting(DiagramObject::getMRID)
                .contains(keptEdge);
        assertThat(edgeDOs(imported, packageUUID))
                .extracting(DiagramObject::getMRID)
                .containsExactlyInAnyOrderElementsOf(
                        edgeDOs.stream().map(DiagramObject::getMRID).toList())
                .noneMatch(edge -> needsLayout(imported, edge));
    }

    @Test
    void importedWorkspace_hasNothingToUndo() {
        cgmes.build("original", List.of(CgmesWorkspace.HEADER));
        var exported = exportService.exportWorkspace("original");

        importService.importWorkspace(
                "imported", new ByteArrayInputStream(exported), ImportProgressListener.NOOP);

        databasePort.createDataset("fresh");
        assertThat(databasePort.canUndo("imported")).isFalse();
        assertThat(databasePort.listChanges("imported"))
                .as("the history of a workspace that was just created")
                .extracting(WorkspaceChangeLogEntry::message)
                .isEqualTo(
                        databasePort.listChanges("fresh").stream()
                                .map(WorkspaceChangeLogEntry::message)
                                .toList());
    }

    private boolean needsLayout(GraphIdentifier graph, MRID edge) {
        try (var transaction =
                databasePort.beginTransaction(graph.workspaceName(), ReadWrite.READ)) {
            return EdgeLayoutSync.needsLayout(
                    transaction
                            .graph(graph.schemaName())
                            .getDiagramLayout()
                            .getDiagramLayoutModel(),
                    edge);
        }
    }

    /**
     * Deletes the diagram objects of all edges of a diagram but one, like in a layout from before
     * edges had diagram objects.
     *
     * @return the mRID of the kept edge diagram object
     */
    private MRID deleteAllButOneEdgeDiagramObject(GraphIdentifier graph, UUID diagramUUID) {
        try (var transaction =
                databasePort.beginTransaction(graph.workspaceName(), ReadWrite.WRITE)) {
            var model =
                    transaction
                            .graph(graph.schemaName())
                            .getDiagramLayout()
                            .getDiagramLayoutModel();
            var edgeDOs = DLObjectFetcher.fetchDiagramEdgeDOs(model, new MRID(diagramUUID));
            for (var edgeDO : edgeDOs.subList(1, edgeDOs.size())) {
                DiagramLayoutServiceUtils.deleteEdgeLayoutData(model, edgeDO.getMRID());
            }
            transaction.commit("Delete the edge diagram objects");
            return edgeDOs.getFirst().getMRID();
        }
    }

    private List<DiagramObject> edgeDOs(GraphIdentifier graph, UUID diagramUUID) {
        return DLObjectFetcher.fetchDiagramEdgeDOs(layoutOf(graph), new MRID(diagramUUID));
    }

    private Model layoutOf(GraphIdentifier graph) {
        try (var transaction =
                databasePort.beginTransaction(graph.workspaceName(), ReadWrite.READ)) {
            return ModelFactory.createDefaultModel()
                    .add(
                            transaction
                                    .graph(graph.schemaName())
                                    .getDiagramLayout()
                                    .getDiagramLayoutModel());
        }
    }

    private static ClassPositionDTO position(UUID classUUID) {
        var position = new ClassPositionDTO();
        position.setClassUUID(classUUID);
        position.setXPosition(900.0F);
        position.setYPosition(700.0F);
        return position;
    }
}
