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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.controller.DownloadHeaders;
import org.rdfarchitect.services.desktop.GetWorkspaceFileUseCase;
import org.rdfarchitect.services.desktop.MarkOpenedFromPendingFileUseCase;
import org.rdfarchitect.services.desktop.MarkWorkspaceSavedUseCase;
import org.rdfarchitect.services.desktop.SaveWorkspaceToFileUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Saving workspaces to files in the desktop app. */
@RestController
@RequestMapping("api/desktop/workspaces/{workspaceName}")
@Profile("desktop")
@RequiredArgsConstructor
public class DesktopWorkspaceFileRESTController {

    public static final String WORKSPACE_VERSION_HEADER = "X-Workspace-Version";
    public static final String WORKSPACE_ID_HEADER = "X-Workspace-Id";

    private static final String TAG = "desktop";

    private static final Logger logger =
            LoggerFactory.getLogger(DesktopWorkspaceFileRESTController.class);

    private final GetWorkspaceFileUseCase getWorkspaceFileUseCase;
    private final MarkOpenedFromPendingFileUseCase markOpenedFromPendingFileUseCase;
    private final MarkWorkspaceSavedUseCase markWorkspaceSavedUseCase;
    private final SaveWorkspaceToFileUseCase saveWorkspaceToFileUseCase;

    @Operation(
            summary = "Workspace file",
            description =
                    "The workspace as a workspace file, as File → Export → Workspace writes it. The"
                            + " X-Workspace-Version header names the version it holds, to be passed"
                            + " to PUT .../saved once the file is written, and X-Workspace-Id the"
                            + " workspace. Only in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        content = @Content(mediaType = "application/zip"))
            })
    @GetMapping("/file")
    public ResponseEntity<byte[]> getWorkspaceFile(@PathVariable String workspaceName) {
        logger.info("Received GET request: \"/api/desktop/workspaces/{{}}/file\".", workspaceName);
        var file = getWorkspaceFileUseCase.getWorkspaceFile(workspaceName);
        var headers = DownloadHeaders.attachment(file.fileName());
        headers.set(WORKSPACE_VERSION_HEADER, file.revision().version());
        headers.set(WORKSPACE_ID_HEADER, file.workspaceId().toString());
        headers.setAccessControlExposeHeaders(
                List.of(
                        HttpHeaders.CONTENT_DISPOSITION,
                        WORKSPACE_VERSION_HEADER,
                        WORKSPACE_ID_HEADER));
        logger.info(
                "Sending response to GET request: \"/api/desktop/workspaces/{{}}/file\".",
                workspaceName);
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(file.content());
    }

    @Operation(
            summary = "Save a workspace to its file",
            description =
                    "Writes the workspace to the file it was opened from on this computer and records"
                            + " it as saved. 409 if it has no such file. Only in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(responseCode = "204", description = "Saved"),
                @ApiResponse(responseCode = "409", description = "The workspace has no file")
            })
    @PostMapping("/file")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveWorkspaceToFile(@PathVariable String workspaceName) {
        logger.info("Received POST request: \"/api/desktop/workspaces/{{}}/file\".", workspaceName);
        saveWorkspaceToFileUseCase.saveWorkspaceToFile(workspaceName);
        logger.info(
                "Sending response to POST request: \"/api/desktop/workspaces/{{}}/file\".",
                workspaceName);
    }

    @Operation(
            summary = "Workspace saved",
            description =
                    "Records that the workspace was saved to a file, at the version given or, without"
                            + " one, as it stands now. 409 while it is being changed and no version"
                            + " is given. Only in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(responseCode = "204", description = "Recorded"),
                @ApiResponse(responseCode = "400", description = "Not a version"),
                @ApiResponse(
                        responseCode = "409",
                        description = "The workspace is being changed right now")
            })
    @PutMapping("/saved")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markWorkspaceSaved(
            @PathVariable String workspaceName,
            @Parameter(
                            description =
                                    "The version the file holds, as X-Workspace-Version named it."
                                            + " Without it, the version the workspace stands on now.")
                    @RequestParam(required = false)
                    String version) {
        logger.info("Received PUT request: \"/api/desktop/workspaces/{{}}/saved\".", workspaceName);
        markWorkspaceSavedUseCase.markWorkspaceSaved(workspaceName, version);
        logger.info(
                "Sending response to PUT request: \"/api/desktop/workspaces/{{}}/saved\".",
                workspaceName);
    }

    @Operation(
            summary = "Workspace opened from a registered file",
            description =
                    "Records that the workspace was opened from a pending file: it is"
                            + " saved, and Save writes to that file. The pending file is removed once"
                            + " this is recorded. 409 while the workspace is being changed; the"
                            + " pending file stays for another try. Only in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(responseCode = "204", description = "Recorded"),
                @ApiResponse(responseCode = "404", description = "No such pending file"),
                @ApiResponse(
                        responseCode = "409",
                        description = "The workspace is being changed right now")
            })
    @PutMapping("/opened-from/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markOpenedFromPendingFile(
            @PathVariable String workspaceName, @PathVariable String fileId) {
        logger.info(
                "Received PUT request: \"/api/desktop/workspaces/{{}}/opened-from/{{}}\".",
                workspaceName,
                fileId);
        markOpenedFromPendingFileUseCase.markOpenedFromPendingFile(workspaceName, fileId);
        logger.info(
                "Sending response to PUT request: \"/api/desktop/workspaces/{{}}/opened-from/{{}}\".",
                workspaceName,
                fileId);
    }
}
