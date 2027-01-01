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
import org.rdfarchitect.api.dto.git.GitBrowseRequestDTO;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.api.dto.git.GitPreviewRequestDTO;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.services.git.importing.DiscardGitPreviewUseCase;
import org.rdfarchitect.services.git.importing.ImportWorkspaceFromGitUseCase;
import org.rdfarchitect.services.git.importing.ListGitBranchesUseCase;
import org.rdfarchitect.services.git.importing.PreviewGitBranchUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("api")
@RequiredArgsConstructor
@ConditionalOnBooleanProperty("git.import.enabled")
@Slf4j
public class GitImportRESTController {

    private final ImportWorkspaceFromGitUseCase importWorkspaceFromGitUseCase;

    private final ListGitBranchesUseCase branches;
    private final PreviewGitBranchUseCase previews;
    private final DiscardGitPreviewUseCase discard;

    public record GitBranches(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> branches,
            @Schema(types = {"string", "null"}) String defaultBranch) {}

    @Operation(
            summary = "List remote Git branches and the default branch",
            tags = {"dataset"},
            responses = {
                @ApiResponse(responseCode = "200"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid repository URL",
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
                        description = "A newer request of the same session replaced this one",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "422",
                        description =
                                "Cannot list remote branches, or the time or size limit is exceeded",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "429",
                        description = "The server is listing the branches of too many repositories",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PostMapping("/git/branches")
    public GitBranches listGitBranches(@RequestBody GitBrowseRequestDTO request) {
        var result = branches.listGitBranches(request);
        return new GitBranches(result.branches(), result.defaultBranch());
    }

    @Operation(
            summary = "Preview a Git branch for import",
            description =
                    "Fetches a branch and lists its folders and candidate filenames. Supply a fresh UUID. The preview replaces this session's previous preview and expires after ten minutes.",
            tags = {"dataset"},
            responses = {
                @ApiResponse(responseCode = "200"),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid repository URL",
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
                                "The previous preview of the same session is still being stopped",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "422",
                        description =
                                "Cannot read the branch, a limit is exceeded, or the preview was replaced",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class))),
                @ApiResponse(
                        responseCode = "429",
                        description = "The previews of all sessions take too much disk space",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PostMapping("/git/previews/{previewId}")
    public GitPreview previewGitBranch(
            @PathVariable UUID previewId, @RequestBody GitPreviewRequestDTO request) {
        return previews.previewGitBranch(previewId, request);
    }

    @Operation(
            summary = "Cancel or release a Git preview",
            tags = {"dataset"})
    @DeleteMapping("/git/previews/{previewId}")
    public void discardGitPreview(@PathVariable UUID previewId) {
        discard.discardGitPreview(previewId);
    }

    @Operation(
            summary = "Import a workspace from Git",
            description =
                    "Starts a job that reads the RDFS files, SHACL files and zip archives directly in a folder of a branch of a Git repository and imports them into a new workspace, and returns at once with the id of the job to poll at /api/workspaces/{workspaceName}/imports/{jobId}. While the repository is read, the job is in the state READING_SOURCE and can be cancelled. Problems with the repository, the branch, the folder, the host or the limits end the job as FAILED, with a message for the user in errorMessage. SHACL files become constraints files of the workspace. The workspace is created when the files are stored and deleted again if the import is cancelled, fails or stores neither a schema nor a constraints file. Pass previewId to read the selected revision from a session preview without fetching again. Otherwise the optional token is used for this import only and is not stored.",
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
                        responseCode = "409",
                        description =
                                "The workspace exists or an import is already running for this session",
                        content =
                                @Content(
                                        mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                        schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PostMapping("/workspaces/{workspaceName}/git-imports")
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
