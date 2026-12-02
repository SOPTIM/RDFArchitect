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

import org.apache.jena.query.ReadWrite;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.desktop.AtomicFiles;
import org.rdfarchitect.desktop.PendingFiles;
import org.rdfarchitect.desktop.SavedWorkspaces;
import org.rdfarchitect.desktop.WorkspaceFileLocations;
import org.rdfarchitect.desktop.WorkspaceRevision;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Saves workspaces to files in the desktop app and records which version each file holds. The
 * browser writes a file of the user's choosing itself and reports it; a file the operating system
 * handed over is written here.
 */
@Service
@Profile("desktop")
public class DesktopSaveService
        implements GetWorkspaceFileUseCase,
                SaveWorkspaceToFileUseCase,
                MarkWorkspaceSavedUseCase,
                MarkOpenedFromPendingFileUseCase {

    private static final Logger logger = LoggerFactory.getLogger(DesktopSaveService.class);

    private static final String BUSY = "The workspace is being changed right now.";

    private final DatabasePort databasePort;
    private final ExportWorkspaceUseCase exportWorkspaceUseCase;
    private final SavedWorkspaces savedWorkspaces;
    private final WorkspaceFileLocations fileLocations;
    private final PendingFiles pendingFiles;

    /** Makes two saves from two windows record the version the file ends up holding. */
    private final Object saveLock = new Object();

    public DesktopSaveService(
            DatabasePort databasePort,
            ExportWorkspaceUseCase exportWorkspaceUseCase,
            SavedWorkspaces savedWorkspaces,
            WorkspaceFileLocations fileLocations,
            PendingFiles pendingFiles) {
        this.databasePort = databasePort;
        this.exportWorkspaceUseCase = exportWorkspaceUseCase;
        this.savedWorkspaces = savedWorkspaces;
        this.fileLocations = fileLocations;
        this.pendingFiles = pendingFiles;
    }

    /** Reads the version in the same transaction as the file, so no change falls in between. */
    @Override
    public WorkspaceFile getWorkspaceFile(String workspaceName) {
        try (var _ = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            return new WorkspaceFile(
                    exportWorkspaceUseCase.exportWorkspace(workspaceName),
                    WorkspaceArchiveFormat.fileNameFor(workspaceName),
                    WorkspaceRevision.current(databasePort, workspaceName),
                    databasePort.workspaceId(workspaceName));
        }
    }

    @Override
    public void saveWorkspaceToFile(String workspaceName) {
        var path =
                fileLocations
                        .locationOf(workspaceName)
                        .orElseThrow(
                                () ->
                                        new ResourceConflictException(
                                                "The workspace has no file to save to."));
        synchronized (saveLock) {
            var file = getWorkspaceFile(workspaceName);
            try {
                AtomicFiles.write(path, file.content());
            } catch (IOException e) {
                throw new UncheckedIOException("Could not write " + path, e);
            }
            savedWorkspaces.markSaved(workspaceName, file.revision());
        }
        logger.info("Saved workspace \"{}\" to {}.", workspaceName, path);
    }

    @Override
    public void markWorkspaceSaved(String workspaceName, String version) {
        var revision = version != null ? WorkspaceRevision.ofVersion(version) : null;
        synchronized (saveLock) {
            if (revision != null) {
                savedWorkspaces.markSaved(workspaceName, revision);
            } else if (!savedWorkspaces.markSavedNow(workspaceName)) {
                throw new ResourceConflictException(BUSY);
            }
            fileLocations.forget(workspaceName);
        }
    }

    @Override
    public void markOpenedFromPendingFile(String workspaceName, String fileId) {
        var pendingFile =
                pendingFiles
                        .get(fileId)
                        .orElseThrow(() -> new ResourceNotFoundException("No such pending file."));
        synchronized (saveLock) {
            if (!savedWorkspaces.markSavedNow(workspaceName)) {
                throw new ResourceConflictException(BUSY);
            }
            fileLocations.remember(workspaceName, pendingFile.path());
        }
        pendingFiles.remove(fileId);
    }
}
