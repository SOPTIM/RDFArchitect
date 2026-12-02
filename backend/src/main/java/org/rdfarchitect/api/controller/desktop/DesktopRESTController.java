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

import org.rdfarchitect.api.dto.desktop.DesktopInfoDTO;
import org.rdfarchitect.api.dto.desktop.DesktopStatusDTO;
import org.rdfarchitect.api.dto.desktop.PendingFileDTO;
import org.rdfarchitect.api.dto.desktop.RecoveredWorkspaceDTO;
import org.rdfarchitect.api.dto.desktop.SavedVersionDTO;
import org.rdfarchitect.services.desktop.AddPendingFileUseCase;
import org.rdfarchitect.services.desktop.DiscardRecoveredWorkspaceUseCase;
import org.rdfarchitect.services.desktop.GetDesktopInfoUseCase;
import org.rdfarchitect.services.desktop.GetPendingFileUseCase;
import org.rdfarchitect.services.desktop.GetRecoveredWorkspaceUseCase;
import org.rdfarchitect.services.desktop.GetWorkspaceFileUseCase;
import org.rdfarchitect.services.desktop.ListRecoveredWorkspacesUseCase;
import org.rdfarchitect.services.desktop.MarkOpenedFromPendingFileUseCase;
import org.rdfarchitect.services.desktop.MarkRestoredFromCopyUseCase;
import org.rdfarchitect.services.desktop.MarkWorkspaceSavedUseCase;
import org.rdfarchitect.services.desktop.ReportWindowClosedUseCase;
import org.rdfarchitect.services.desktop.ReportWindowOpenUseCase;
import org.rdfarchitect.services.desktop.SaveWorkspaceToFileUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** The part of the API only the desktop app has. */
@RestController
@RequestMapping("api/desktop")
@Profile("desktop")
@RequiredArgsConstructor
public class DesktopRESTController {

    public static final String WORKSPACE_VERSION_HEADER = "X-Workspace-Version";
    public static final String WORKSPACE_ID_HEADER = "X-Workspace-Id";

    private static final String TAG = "desktop";
    private static final MediaType WORKSPACE_FILE = MediaType.parseMediaType("application/zip");

    private static final Logger logger = LoggerFactory.getLogger(DesktopRESTController.class);

    private final GetDesktopInfoUseCase getDesktopInfoUseCase;
    private final ReportWindowOpenUseCase reportWindowOpenUseCase;
    private final ReportWindowClosedUseCase reportWindowClosedUseCase;
    private final GetWorkspaceFileUseCase getWorkspaceFileUseCase;
    private final SaveWorkspaceToFileUseCase saveWorkspaceToFileUseCase;
    private final MarkWorkspaceSavedUseCase markWorkspaceSavedUseCase;
    private final AddPendingFileUseCase addPendingFileUseCase;
    private final GetPendingFileUseCase getPendingFileUseCase;
    private final MarkOpenedFromPendingFileUseCase markOpenedFromPendingFileUseCase;
    private final ListRecoveredWorkspacesUseCase listRecoveredWorkspacesUseCase;
    private final GetRecoveredWorkspaceUseCase getRecoveredWorkspaceUseCase;
    private final DiscardRecoveredWorkspaceUseCase discardRecoveredWorkspaceUseCase;
    private final MarkRestoredFromCopyUseCase markRestoredFromCopyUseCase;

    @Operation(
            summary = "Desktop app",
            description = "Identifies the running desktop app. Only in the desktop app.",
            tags = {TAG})
    @GetMapping
    public DesktopInfoDTO getDesktopInfo() {
        logger.info("Received GET request: \"/api/desktop\".");
        var info = getDesktopInfoUseCase.getDesktopInfo();
        logger.info("Sending response to GET request: \"/api/desktop\".");
        return info;
    }

    @Operation(
            summary = "Window heartbeat",
            description =
                    "Tells the desktop app that a window is still open, and answers which workspaces"
                            + " of the session hold unsaved changes. The app shuts down once no"
                            + " window has sent one for a while. Only in the desktop app.",
            tags = {TAG})
    @PostMapping("/windows/{windowId}/heartbeat")
    public DesktopStatusDTO reportWindowOpen(
            @Parameter(description = "An id the window chose for itself.") @PathVariable
                    String windowId) {
        logger.debug("Received POST request: \"/api/desktop/windows/{{}}/heartbeat\".", windowId);
        return reportWindowOpenUseCase.reportWindowOpen(windowId);
    }

    @Operation(
            summary = "Window closed",
            description =
                    "Tells the desktop app that a window has closed or is reloading. Only in the"
                            + " desktop app.",
            tags = {TAG})
    @PostMapping("/windows/{windowId}/goodbye")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reportWindowClosed(@PathVariable String windowId) {
        logger.debug("Received POST request: \"/api/desktop/windows/{{}}/goodbye\".", windowId);
        reportWindowClosedUseCase.reportWindowClosed(windowId);
    }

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
    @GetMapping("/workspaces/{workspaceName}/file")
    public ResponseEntity<byte[]> getWorkspaceFile(@PathVariable String workspaceName) {
        logger.info("Received GET request: \"/api/desktop/workspaces/{{}}/file\".", workspaceName);
        var file = getWorkspaceFileUseCase.getWorkspaceFile(workspaceName);
        var headers = attachment(file.fileName());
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
                .contentType(WORKSPACE_FILE)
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
    @PostMapping("/workspaces/{workspaceName}/file")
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
    @PutMapping("/workspaces/{workspaceName}/saved")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markWorkspaceSaved(
            @PathVariable String workspaceName,
            @RequestBody(required = false) SavedVersionDTO savedVersion) {
        logger.info("Received PUT request: \"/api/desktop/workspaces/{{}}/saved\".", workspaceName);
        var version = savedVersion != null ? savedVersion.getVersion() : null;
        markWorkspaceSavedUseCase.markWorkspaceSaved(workspaceName, version);
        logger.info(
                "Sending response to PUT request: \"/api/desktop/workspaces/{{}}/saved\".",
                workspaceName);
    }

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
    @PostMapping("/pending-files")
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
    @GetMapping("/pending-files/{fileId}")
    public ResponseEntity<byte[]> getPendingFile(@PathVariable String fileId) {
        logger.info("Received GET request: \"/api/desktop/pending-files/{{}}\".", fileId);
        var file = getPendingFileUseCase.getPendingFile(fileId);
        logger.info(
                "Sending response to GET request: \"/api/desktop/pending-files/{{}}\".", fileId);
        return ResponseEntity.ok()
                .headers(attachment(file.fileName()))
                .contentType(WORKSPACE_FILE)
                .body(file.content());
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
    @PutMapping("/workspaces/{workspaceName}/opened-from/{fileId}")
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

    @Operation(
            summary = "Workspaces kept from the previous run",
            description =
                    "The unsaved workspaces the desktop app kept when it last stopped, newest first."
                            + " Only in the desktop app.",
            tags = {TAG})
    @GetMapping("/recovery")
    public List<RecoveredWorkspaceDTO> listRecoveredWorkspaces() {
        logger.info("Received GET request: \"/api/desktop/recovery\".");
        var recovered = listRecoveredWorkspacesUseCase.listRecoveredWorkspaces();
        logger.info("Sending response to GET request: \"/api/desktop/recovery\".");
        return recovered;
    }

    @Operation(
            summary = "Workspace kept from the previous run",
            description =
                    "The workspace file of a workspace kept from the previous run. Only in the"
                            + " desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        content = @Content(mediaType = "application/zip")),
                @ApiResponse(responseCode = "404", description = "No such copy")
            })
    @GetMapping("/recovery/{id}")
    public ResponseEntity<byte[]> getRecoveredWorkspace(@PathVariable String id) {
        logger.info("Received GET request: \"/api/desktop/recovery/{{}}\".", id);
        var content = getRecoveredWorkspaceUseCase.getRecoveredWorkspace(id);
        logger.info("Sending response to GET request: \"/api/desktop/recovery/{{}}\".", id);
        return ResponseEntity.ok().contentType(WORKSPACE_FILE).body(content);
    }

    @Operation(
            summary = "Discard a workspace kept from the previous run",
            description = "Removes a copy that is not wanted. Only in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(responseCode = "204", description = "Removed"),
                @ApiResponse(responseCode = "404", description = "No such copy")
            })
    @DeleteMapping("/recovery/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discardRecoveredWorkspace(@PathVariable String id) {
        logger.info("Received DELETE request: \"/api/desktop/recovery/{{}}\".", id);
        discardRecoveredWorkspaceUseCase.discardRecoveredWorkspace(id);
        logger.info("Sending response to DELETE request: \"/api/desktop/recovery/{{}}\".", id);
    }

    @Operation(
            summary = "Workspace restored from a kept copy",
            description =
                    "Records that the workspace was restored from a copy kept from the previous run."
                            + " The copy is removed once the app keeps a copy of the restored"
                            + " workspace. 409 while it cannot; the copy stays for another try. Only"
                            + " in the desktop app.",
            tags = {TAG},
            responses = {
                @ApiResponse(responseCode = "204", description = "Recorded"),
                @ApiResponse(responseCode = "404", description = "No such copy"),
                @ApiResponse(
                        responseCode = "409",
                        description = "The restored workspace could not be kept right now")
            })
    @PutMapping("/workspaces/{workspaceName}/restored-from/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRestoredFromCopy(@PathVariable String workspaceName, @PathVariable String id) {
        logger.info(
                "Received PUT request: \"/api/desktop/workspaces/{{}}/restored-from/{{}}\".",
                workspaceName,
                id);
        markRestoredFromCopyUseCase.markRestoredFromCopy(workspaceName, id);
        logger.info(
                "Sending response to PUT request: \"/api/desktop/workspaces/{{}}/restored-from/{{}}\".",
                workspaceName,
                id);
    }

    private static HttpHeaders attachment(String fileName) {
        var headers = new HttpHeaders();
        headers.setContentDisposition(
                ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build());
        return headers;
    }
}
