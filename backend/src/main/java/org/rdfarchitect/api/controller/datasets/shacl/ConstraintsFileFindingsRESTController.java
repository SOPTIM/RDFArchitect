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

package org.rdfarchitect.api.controller.datasets.shacl;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO;
import org.rdfarchitect.services.shacl.files.GetConstraintsFileFindingsUseCase;
import org.rdfarchitect.services.shacl.files.ListConstraintsFileFindingsUseCase;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceName}/shacl")
@RequiredArgsConstructor
public class ConstraintsFileFindingsRESTController {

    private static final String CHECKS =
            " Jena reads the shapes, with the sh:declare prefix declarations of the other files,"
                    + " and the terms and the embedded SPARQL are checked against all schemas of"
                    + " the workspace. A file that does not parse has no findings.";

    private final GetConstraintsFileFindingsUseCase getConstraintsFileFindingsUseCase;
    private final ListConstraintsFileFindingsUseCase listConstraintsFileFindingsUseCase;

    @Operation(
            summary = "Check a constraints file",
            description = "Checks the stored text of a constraints file." + CHECKS,
            tags = {"shacl"},
            responses = {
                @ApiResponse(responseCode = "200"),
                @ApiResponse(
                        responseCode = "404",
                        description = "The workspace or the file is unknown.")
            })
    @GetMapping("/files/{fileId}/findings")
    public ConstraintsFileFindingsDTO getConstraintsFileFindings(
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The id of the file.") @PathVariable UUID fileId) {
        return getConstraintsFileFindingsUseCase.getConstraintsFileFindings(workspaceName, fileId);
    }

    @Operation(
            summary = "Check all constraints files",
            description =
                    "Checks the stored text of every constraints file, ordered by file name."
                            + CHECKS,
            tags = {"shacl"},
            responses = {
                @ApiResponse(responseCode = "200"),
                @ApiResponse(responseCode = "404", description = "The workspace is unknown.")
            })
    @GetMapping("/findings")
    public List<ConstraintsFileFindingsDTO> listConstraintsFileFindings(
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName) {
        return listConstraintsFileFindingsUseCase.listConstraintsFileFindings(workspaceName);
    }
}
