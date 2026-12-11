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

package org.rdfarchitect.api.controller.datasets;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.controller.datasets.ImportJobRESTController.ImportJobCreatedResponse;
import org.rdfarchitect.api.dto.git.GitImportErrorDTO;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.services.git.GitImportException;
import org.rdfarchitect.services.git.ImportWorkspaceFromGitUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/workspaces/{workspaceName}/git-imports")
@RequiredArgsConstructor
@ConditionalOnBooleanProperty("git.import.enabled")
public class GitImportRESTController {

    private static final Logger logger = LoggerFactory.getLogger(GitImportRESTController.class);

    private final ImportWorkspaceFromGitUseCase importWorkspaceFromGitUseCase;

    @Operation(
            summary = "Import a workspace from Git",
            description =
                    "Reads the RDFS files and zip archives directly in a folder of a Git repository, creates the workspace with a link to the repository and starts importing the files. Returns the id of the job to poll at /api/workspaces/{workspaceName}/imports/{jobId}. The token is used for this request only and is not stored.",
            tags = {"dataset"},
            responses = {
                @ApiResponse(responseCode = "202", description = "Import started"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid repository URL",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = GitImportErrorDTO.class))),
                @ApiResponse(
                        responseCode = "403",
                        description = "Host not allowed by the server",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = GitImportErrorDTO.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Repository, branch or folder not found",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = GitImportErrorDTO.class))),
                @ApiResponse(
                        responseCode = "409",
                        description =
                                "The workspace exists or an import is already running for this session"),
                @ApiResponse(
                        responseCode = "413",
                        description = "Size limit exceeded",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = GitImportErrorDTO.class))),
                @ApiResponse(
                        responseCode = "422",
                        description = "No importable files in the folder",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = GitImportErrorDTO.class))),
                @ApiResponse(
                        responseCode = "502",
                        description = "Git host not reachable",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = GitImportErrorDTO.class))),
                @ApiResponse(
                        responseCode = "504",
                        description = "Time limit exceeded",
                        content =
                                @Content(
                                        schema = @Schema(implementation = GitImportErrorDTO.class)))
            })
    @PostMapping
    public ResponseEntity<ImportJobCreatedResponse> importWorkspaceFromGit(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The literal name of the new workspace.") @PathVariable
                    String workspaceName,
            @RequestBody GitImportRequestDTO request) {
        logger.info(
                "Received POST request: \"/api/workspaces/{{}}/git-imports\" from \"{}\".",
                workspaceName,
                originURL);

        var jobId = importWorkspaceFromGitUseCase.importWorkspaceFromGit(workspaceName, request);

        logger.info(
                "Sending response to POST request: \"/api/workspaces/{{}}/git-imports\" to \"{}\": job {}.",
                workspaceName,
                originURL,
                jobId);
        return ResponseEntity.accepted().body(new ImportJobCreatedResponse(jobId));
    }

    @ExceptionHandler(GitImportException.class)
    ResponseEntity<GitImportErrorDTO> handleGitImportException(GitImportException e) {
        logger.info("Import from Git refused: {} {}", e.getReason(), e.getMessage());
        return ResponseEntity.status(e.getReason().getStatus())
                .body(new GitImportErrorDTO(e.getReason(), e.getMessage()));
    }
}
