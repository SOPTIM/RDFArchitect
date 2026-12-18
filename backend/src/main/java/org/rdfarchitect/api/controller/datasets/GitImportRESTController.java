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
import lombok.extern.slf4j.Slf4j;

import org.rdfarchitect.api.controller.datasets.ImportJobRESTController.ImportJobCreatedResponse;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.services.git.importing.ImportWorkspaceFromGitUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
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
@Slf4j
public class GitImportRESTController {

    private final ImportWorkspaceFromGitUseCase importWorkspaceFromGitUseCase;

    @Operation(
            summary = "Import a workspace from Git",
            description =
                    "Reads the RDFS files and zip archives directly in a folder of a branch of a Git repository, and starts importing the files into a new workspace. The workspace is created when the first schema is stored and deleted again if the import is cancelled, fails or imports no schema. Returns the id of the job to poll at /api/workspaces/{workspaceName}/imports/{jobId}. The token is used for this request only and is not stored. Errors are problem details with the message in detail and the kind of problem in problem.",
            tags = {"dataset"},
            responses = {
                @ApiResponse(responseCode = "202", description = "Import started"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid repository URL, or credentials in the URL",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "403",
                        description = "The server does not allow the Git host",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "409",
                        description =
                                "The workspace exists or an import is already running for this session",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "422",
                        description =
                                "The repository, branch or folder cannot be read, holds no importable files, or a limit is exceeded",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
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
        log.info(
                "Received POST request: \"/api/workspaces/{{}}/git-imports\" from \"{}\".",
                workspaceName,
                originURL);

        var jobId = importWorkspaceFromGitUseCase.importWorkspaceFromGit(workspaceName, request);

        log.info(
                "Sending response to POST request: \"/api/workspaces/{{}}/git-imports\" to \"{}\": job {}.",
                workspaceName,
                originURL,
                jobId);
        return ResponseEntity.accepted().body(new ImportJobCreatedResponse(jobId));
    }
}
