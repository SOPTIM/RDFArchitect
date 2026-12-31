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
import static org.rdfarchitect.services.archive.ArchiveFiles.json;
import static org.rdfarchitect.services.archive.ArchiveFiles.turtle;
import static org.rdfarchitect.services.archive.ArchiveFiles.unzip;
import static org.rdfarchitect.services.archive.ArchiveFiles.zip;

import org.apache.jena.query.ReadWrite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.config.AppVersionResolver;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.SchemaNames;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceService;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceService;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceUseCase;
import org.rdfarchitect.services.dl.update.edgelayout.EdgeLayoutSync;
import org.rdfarchitect.services.update.graph.ImportProgressListener;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;

/** Every release has to import this archive: never regenerate it. Deleting this test drops 1.0. */
class WorkspaceArchiveFormat10CompatibilityTest {

    private static final String ARCHIVE = "workspace-format-1.0.rdfa";
    private static final String HEADER = "61970-600-2_Header-AP-Voc-RDFS2020";

    private DatabasePort databasePort;
    private byte[] archive;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        try (var in = getClass().getResourceAsStream(ARCHIVE)) {
            archive = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void importsWithoutNotices() {
        var result = importArchive();

        assertThat(result.notices()).isEmpty();
        assertThat(databasePort.getGitLink("imported")).isNull();
        assertThat(result.importedSchemaNames())
                .containsExactly(
                        "61970-600-2_Header-AP-Voc-RDFS2020",
                        "61970-600-2_Topology-AP-Voc-RDFS2020");
    }

    @Test
    void
            importWorkspace_formatOneZeroArchive_keepsEverythingAndTurnsCustomShaclIntoAConstraintsFile() {
        importArchive();
        var reexported =
                new ExportWorkspaceService(databasePort, new AppVersionResolver("test"))
                        .exportWorkspace("imported");
        new ImportWorkspaceService(databasePort)
                .importWorkspace(
                        "reimported",
                        new ByteArrayInputStream(reexported),
                        ImportProgressListener.NOOP);

        var original = unzip(archive);
        var customShacl = original.get("schemas/" + HEADER + "/shacl.ttl");
        assertThat(constraintsFiles("imported"))
                .singleElement()
                .satisfies(
                        file -> {
                            assertThat(file.getName()).isEqualTo(HEADER + "-shacl.ttl");
                            assertThat(turtle(file.text()).isIsomorphicWith(turtle(customShacl)))
                                    .isTrue();
                        });
        assertThat(constraintsFiles("reimported")).isEqualTo(constraintsFiles("imported"));
        // A reader of format 1.0 requires every file of the archive, also an empty shacl.ttl.
        original.replaceAll(
                (path, content) ->
                        path.endsWith("/" + WorkspaceArchiveFormat.SHACL) ? "" : content);
        var actual = unzip(reexported);
        var layouts =
                original.keySet().stream().filter(path -> path.endsWith("layout.ttl")).toList();
        var withoutLayouts = new HashMap<>(original);
        layouts.forEach(withoutLayouts::remove);
        assertContainsEverythingOf(withoutLayouts, actual);
        // The archive is older than the diagram objects of edges, which the import adds.
        for (var path : layouts) {
            var expected = turtle(original.get(path));
            var layout = turtle(actual.get(path));
            assertThat(expected.find().toList())
                    .as("%s keeps every triple", path)
                    .allMatch(layout::contains);
        }
    }

    @Test
    void importWorkspace_schemaNameTooLongForTheSuffix_namesTheConstraintsFileWithinTheLimit() {
        var longName = "H".repeat(SchemaNames.MAX_LENGTH - 5);
        var files = new TreeMap<String, String>();
        unzip(archive)
                .forEach(
                        (path, content) ->
                                files.put(
                                        path.replace(HEADER, longName),
                                        content.replace(HEADER, longName)));
        archive = zip(files);

        importArchive();

        assertThat(constraintsFiles("imported"))
                .singleElement()
                .satisfies(
                        file -> {
                            assertThat(file.getName())
                                    .startsWith("HHH")
                                    .endsWith("-shacl.ttl")
                                    .hasSizeLessThanOrEqualTo(SchemaNames.MAX_LENGTH);
                            assertThat(SchemaNames.isValid(file.getName())).isTrue();
                        });
    }

    @Test
    void addsTheMissingEdgeDiagramObjectsWithoutRoutingThem() {
        importArchive();

        try (var transaction = databasePort.beginTransaction("imported", ReadWrite.READ)) {
            var model =
                    transaction
                            .graph("61970-600-2_Topology-AP-Voc-RDFS2020")
                            .getDiagramLayout()
                            .getDiagramLayoutModel();
            var edgeDOs =
                    DLObjectFetcher.fetchDiagramMRIDs(model).stream()
                            .flatMap(
                                    diagram ->
                                            DLObjectFetcher.fetchDiagramEdgeDOs(model, diagram)
                                                    .stream())
                            .toList();
            assertThat(edgeDOs)
                    .isNotEmpty()
                    .noneMatch(edgeDO -> EdgeLayoutSync.needsLayout(model, edgeDO.getMRID()));
        }
    }

    @Test
    void keepsTheIdsTheLayoutsAreStoredUnder() {
        importArchive();

        var files = unzip(archive);
        var manifest = json(files.get(WorkspaceArchiveFormat.MANIFEST));
        var workspaceDiagrams = json(files.get("diagrams.json"));
        try (var transaction = databasePort.beginTransaction("imported", ReadWrite.READ)) {
            assertThat(transaction.crossProfileDiagramId())
                    .hasToString(workspaceDiagrams.get("crossProfileDiagramId").asText());
            assertThat(transaction.layout().getDefaultPackageMRID().getUuid())
                    .hasToString(workspaceDiagrams.get("defaultPackageMRID").asText());
            for (var schema : manifest.get("schemas")) {
                var schemaName = schema.asText();
                var graphDiagrams = json(files.get("schemas/" + schemaName + "/diagrams.json"));
                assertThat(
                                transaction
                                        .graph(schemaName)
                                        .getDiagramLayout()
                                        .getDefaultPackageMRID()
                                        .getUuid())
                        .hasToString(graphDiagrams.get("defaultPackageMRID").asText());
            }
        }
    }

    @Test
    void drawsThePackageDiagramsWhereTheyWereLaidOut() {
        importArchive();

        var positions =
                new CgmesWorkspace(databasePort)
                        .positionsOfFirstPackage("imported", "61970-600-2_Header-AP-Voc-RDFS2020");

        assertThat(positions).isNotEmpty().containsValue("100.0,50.0");
    }

    private List<ConstraintsFile> constraintsFiles(String workspaceName) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            return List.copyOf(transaction.constraintsFiles().values());
        }
    }

    private ImportWorkspaceUseCase.WorkspaceImportResult importArchive() {
        return new ImportWorkspaceService(databasePort)
                .importWorkspace(
                        "imported", new ByteArrayInputStream(archive), ImportProgressListener.NOOP);
    }
}
