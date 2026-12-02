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

import org.rdfarchitect.api.dto.desktop.RecoveredWorkspaceDTO;
import org.rdfarchitect.services.desktop.DiscardRecoveredWorkspaceUseCase;
import org.rdfarchitect.services.desktop.GetRecoveredWorkspaceUseCase;
import org.rdfarchitect.services.desktop.ListRecoveredWorkspacesUseCase;
import org.rdfarchitect.services.desktop.MarkRestoredFromCopyUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Unsaved workspaces the desktop app kept from its previous run. */
@RestController
@RequestMapping("api/desktop")
@Profile("desktop")
@RequiredArgsConstructor
public class DesktopRecoveryRESTController {

    private static final String TAG = "desktop";

    private static final Logger logger =
            LoggerFactory.getLogger(DesktopRecoveryRESTController.class);

    private final DiscardRecoveredWorkspaceUseCase discardRecoveredWorkspaceUseCase;
    private final GetRecoveredWorkspaceUseCase getRecoveredWorkspaceUseCase;
    private final ListRecoveredWorkspacesUseCase listRecoveredWorkspacesUseCase;
    private final MarkRestoredFromCopyUseCase markRestoredFromCopyUseCase;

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
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(content);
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
}
