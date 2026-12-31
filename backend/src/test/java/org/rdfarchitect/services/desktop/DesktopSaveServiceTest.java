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

package org.rdfarchitect.services.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.desktop.PendingFiles;
import org.rdfarchitect.desktop.SavedWorkspaces;
import org.rdfarchitect.desktop.WorkspaceFileLocations;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.exception.desktop.InvalidDesktopRequestException;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceUseCase;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

class DesktopSaveServiceTest {

    private static final String WORKSPACE = "Draft";
    private static final String SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            <http://example.org/core#Thing> a rdfs:Class ; rdfs:label "Thing"@en .
            """;

    @TempDir Path directory;

    private DatabasePort databasePort;
    private SavedWorkspaces savedWorkspaces;
    private WorkspaceFileLocations fileLocations;
    private PendingFiles pendingFiles;
    private ExportWorkspaceUseCase export;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset(WORKSPACE);
        try (var transaction = databasePort.beginTransaction(WORKSPACE, ReadWrite.WRITE)) {
            transaction.createGraph("a", RDFParser.fromString(SCHEMA, Lang.TURTLE).toGraph());
            transaction.commit("Add a");
        }
        savedWorkspaces = spy(new SavedWorkspaces(databasePort));
        fileLocations = new WorkspaceFileLocations(databasePort);
        pendingFiles = new PendingFiles();
        export = mock(ExportWorkspaceUseCase.class);
        when(export.exportWorkspace(WORKSPACE)).thenReturn("file".getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    private DesktopSaveService service() {
        return new DesktopSaveService(
                databasePort, export, savedWorkspaces, fileLocations, pendingFiles);
    }

    private String pendingFile() throws Exception {
        var file = Files.writeString(directory.resolve("Draft.rdfa"), "file");
        return pendingFiles.add(file).id();
    }

    @Test
    void markOpenedFromPendingFile_workspaceBeingWritten_keepsThePendingFileForAnotherTry()
            throws Exception {
        var fileId = pendingFile();
        when(savedWorkspaces.markSavedNow(WORKSPACE)).thenReturn(false).thenCallRealMethod();
        var service = service();

        assertThatThrownBy(() -> service.markOpenedFromPendingFile(WORKSPACE, fileId))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(pendingFiles.get(fileId)).isPresent();
        assertThat(fileLocations.locationOf(WORKSPACE)).isEmpty();

        service.markOpenedFromPendingFile(WORKSPACE, fileId);
        assertThat(pendingFiles.get(fileId)).isEmpty();
        assertThat(fileLocations.locationOf(WORKSPACE)).isPresent();
        assertThat(savedWorkspaces.unsavedWorkspaces()).isEmpty();
    }

    @Test
    void markOpenedFromPendingFile_unknownPendingFile_recordsNothing() {
        var service = service();

        assertThatThrownBy(() -> service.markOpenedFromPendingFile(WORKSPACE, "missing"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(savedWorkspaces.unsavedWorkspaces()).containsExactly(WORKSPACE);
    }

    @Test
    void markWorkspaceSaved_versionOfTheDownload_countsAsSaved() {
        var service = service();
        var file = service.getWorkspaceFile(WORKSPACE);

        service.markWorkspaceSaved(WORKSPACE, file.revision().version());

        assertThat(savedWorkspaces.unsavedWorkspaces()).isEmpty();
        assertThat(file.workspaceId()).isEqualTo(databasePort.workspaceId(WORKSPACE));
    }

    @Test
    void markWorkspaceSaved_editingDisabledAfterTheDownload_staysUnsaved() {
        var service = service();
        var file = service.getWorkspaceFile(WORKSPACE);
        databasePort.disableEditing(WORKSPACE);

        service.markWorkspaceSaved(WORKSPACE, file.revision().version());

        assertThat(savedWorkspaces.unsavedWorkspaces()).containsExactly(WORKSPACE);
    }

    @Test
    void markWorkspaceSaved_linkedToAnotherCommitAfterTheDownload_staysUnsaved() {
        var service = service();
        databasePort.setGitLink(WORKSPACE, new GitLink("https://example.com", "main", "", "1"));
        var version = service.getWorkspaceFile(WORKSPACE).revision().version();

        service.markWorkspaceSaved(WORKSPACE, version);
        assertThat(savedWorkspaces.unsavedWorkspaces()).isEmpty();

        databasePort.setGitLink(WORKSPACE, new GitLink("https://example.com", "main", "", "2"));
        service.markWorkspaceSaved(WORKSPACE, version);
        assertThat(savedWorkspaces.unsavedWorkspaces()).containsExactly(WORKSPACE);
    }

    @Test
    void markWorkspaceSaved_notAVersion_isRefused() {
        var service = service();

        assertThatThrownBy(() -> service.markWorkspaceSaved(WORKSPACE, "latest"))
                .isInstanceOf(InvalidDesktopRequestException.class);
        assertThatThrownBy(() -> service.markWorkspaceSaved(WORKSPACE, "nonsense:editable"))
                .isInstanceOf(InvalidDesktopRequestException.class);
    }

    @Test
    void markWorkspaceSaved_fileOfItsOwn_forgetsTheHandedOverFile() throws Exception {
        fileLocations.remember(WORKSPACE, directory.resolve("Draft.rdfa"));

        service().markWorkspaceSaved(WORKSPACE, null);

        assertThat(fileLocations.locationOf(WORKSPACE)).isEmpty();
    }

    @Test
    void markWorkspaceSaved_workspaceBeingWritten_keepsTheHandedOverFile() {
        fileLocations.remember(WORKSPACE, directory.resolve("Draft.rdfa"));
        when(savedWorkspaces.markSavedNow(WORKSPACE)).thenReturn(false);
        var service = service();

        assertThatThrownBy(() -> service.markWorkspaceSaved(WORKSPACE, null))
                .isInstanceOf(ResourceConflictException.class);

        assertThat(fileLocations.locationOf(WORKSPACE)).isPresent();
    }

    @Test
    void saveWorkspaceToFile_handedOverFile_writesItAndCountsAsSaved() throws Exception {
        var file = directory.resolve("Draft.rdfa");
        fileLocations.remember(WORKSPACE, file);

        service().saveWorkspaceToFile(WORKSPACE);

        assertThat(file).hasContent("file");
        assertThat(savedWorkspaces.unsavedWorkspaces()).isEmpty();
    }
}
