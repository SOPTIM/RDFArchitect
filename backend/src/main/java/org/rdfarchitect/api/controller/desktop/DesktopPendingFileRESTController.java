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

package org.rdfarchitect.api.controller.desktop;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.controller.DownloadHeaders;
import org.rdfarchitect.api.dto.desktop.PendingFileDTO;
import org.rdfarchitect.services.desktop.AddPendingFileUseCase;
import org.rdfarchitect.services.desktop.GetPendingFileUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Workspace files the operating system asked the desktop app to open. */
@RestController
@RequestMapping("api/desktop/pending-files")
@Profile("desktop")
@RequiredArgsConstructor
public class DesktopPendingFileRESTController {

    private static final String TAG = "desktop";

    private static final Logger logger =
            LoggerFactory.getLogger(DesktopPendingFileRESTController.class);

    private final AddPendingFileUseCase addPendingFileUseCase;
    private final GetPendingFileUseCase getPendingFileUseCase;

    @Operation(
            summary = "Open a workspace file",
            description =
                    "Registers a workspace file on this computer to be opened, as the launcher does"
                            + " for a double-clicked .rdfa file. A window opened at"
                            + " /mainpage?open=<id> then opens it. Only in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(responseCode = "201", description = "Registered"),
                @ApiResponse(responseCode = "400", description = "No readable workspace file")
            })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PendingFileDTO addPendingFile(@RequestBody PendingFileDTO request) {
        logger.info("Received POST request: \"/api/desktop/pending-files\".");
        var pendingFile = addPendingFileUseCase.addPendingFile(request.getPath());
        logger.info("Sending response to POST request: \"/api/desktop/pending-files\".");
        return pendingFile;
    }

    @Operation(
            summary = "Workspace file to open",
            description =
                    "The content of a workspace file registered to be opened. Only in the desktop"
                            + " app.",
            tags = {TAG},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        content = @Content(mediaType = "application/zip")),
                @ApiResponse(
                        responseCode = "404",
                        description = "No such pending file, or it cannot be read")
            })
    @GetMapping("/{fileId}")
    public ResponseEntity<byte[]> getPendingFile(@PathVariable String fileId) {
        logger.info("Received GET request: \"/api/desktop/pending-files/{{}}\".", fileId);
        var file = getPendingFileUseCase.getPendingFile(fileId);
        logger.info(
                "Sending response to GET request: \"/api/desktop/pending-files/{{}}\".", fileId);
        return ResponseEntity.ok()
                .headers(DownloadHeaders.attachment(file.fileName()))
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(file.content());
    }
}
