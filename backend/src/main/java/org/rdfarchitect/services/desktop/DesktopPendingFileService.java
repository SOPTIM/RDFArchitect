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

import org.rdfarchitect.api.dto.desktop.PendingFileDTO;
import org.rdfarchitect.desktop.PendingFiles;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.exception.desktop.InvalidDesktopRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Workspace files the operating system asked the desktop app to open. */
@Service
@Profile("desktop")
public class DesktopPendingFileService implements AddPendingFileUseCase, GetPendingFileUseCase {

    private static final Logger logger = LoggerFactory.getLogger(DesktopPendingFileService.class);

    private final PendingFiles pendingFiles;

    public DesktopPendingFileService(PendingFiles pendingFiles) {
        this.pendingFiles = pendingFiles;
    }

    @Override
    public PendingFileDTO addPendingFile(String path) {
        if (path == null || path.isBlank()) {
            throw new InvalidDesktopRequestException("No file to open.");
        }
        try {
            var pendingFile = pendingFiles.add(Path.of(path));
            return new PendingFileDTO(
                    pendingFile.id(), pendingFile.fileName(), pendingFile.path().toString());
        } catch (IllegalArgumentException e) {
            // InvalidPathException is one as well.
            throw new InvalidDesktopRequestException(e.getMessage());
        }
    }

    @Override
    public PendingFileContent getPendingFile(String fileId) {
        var pendingFile =
                pendingFiles
                        .get(fileId)
                        .orElseThrow(() -> new ResourceNotFoundException("No such pending file."));
        try {
            return new PendingFileContent(
                    pendingFile.fileName(), Files.readAllBytes(pendingFile.path()));
        } catch (IOException e) {
            logger.warn("Could not read {}.", pendingFile.path(), e);
            throw new ResourceNotFoundException("Could not read the file to open.");
        }
    }
}
