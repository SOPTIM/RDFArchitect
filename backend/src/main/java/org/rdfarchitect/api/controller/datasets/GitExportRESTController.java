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

import org.rdfarchitect.api.dto.git.GitExportRequestDTO;
import org.rdfarchitect.api.dto.git.GitExportResultDTO;
import org.rdfarchitect.services.git.exporting.ExportWorkspaceToGitUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/workspaces/{workspaceName}")
@RequiredArgsConstructor
@ConditionalOnBooleanProperty("git.import.enabled")
@Slf4j
public class GitExportRESTController {

    private final ExportWorkspaceToGitUseCase exportWorkspaceToGitUseCase;

    @Operation(
            summary = "Export a workspace to Git",
            description =
                    "Writes the workspace as a .rdfa file, and its new and changed schemas as RDFS files, to a folder of an existing branch and pushes them. Existing files are only replaced if the workspace comes from the newest commit of the branch. RDFS files changed by others since the last export are only replaced with replaceDivergedFiles. If replaced files have another layout than RDFArchitect writes, separateReformatCommit decides whether an additional first commit only reformats them and all other schema files with such a layout. keepLicenseText keeps the comments at their top. Without a needed decision the answer is a CONFIRMATION_REQUIRED problem with the properties divergedFiles, reformattedFiles, reformattedUnchangedFiles and licenseTextFound. Schemas in ZIP archives are not updated. notices lists them and the RDFS files without a schema. Returns once the Git host has accepted the push. The token needs write access, is used for this export only and is not stored. authorName and authorEmail set the author and committer of the commits and are not stored. Without them it is RDFArchitect.",
            tags = {"dataset"},
            responses = {
                @ApiResponse(responseCode = "200"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid repository URL, folder, file name or author",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "403",
                        description = "Git host not allowed",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "409",
                        description =
                                "The export needs a confirmation or would replace files of others, the folder contains another workspace file or several files for one schema, or the branch changed",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "422",
                        description =
                                "The branch cannot be read, a limit is exceeded or the Git host refused the push",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "429",
                        description = "The server is busy with other exports",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PostMapping("/git-exports")
    public GitExportResultDTO exportWorkspaceToGit(
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @RequestBody GitExportRequestDTO request) {
        log.info("Received POST request: \"/api/workspaces/{{}}/git-exports\".", workspaceName);

        var result = exportWorkspaceToGitUseCase.exportWorkspaceToGit(workspaceName, request);

        log.info(
                "Sending response to POST request: \"/api/workspaces/{{}}/git-exports\": commit {}.",
                workspaceName,
                result.git().commitId());
        return result;
    }
}
