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

import org.rdfarchitect.api.dto.workspace.WorkspaceColorDataDTO;
import org.rdfarchitect.services.workspace.WorkspaceColorUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces/{workspaceName}/colors")
@RequiredArgsConstructor
public class WorkspaceColorRESTController {

    private static final Logger logger =
            LoggerFactory.getLogger(WorkspaceColorRESTController.class);

    private final WorkspaceColorUseCase colorUseCase;

    @Operation(
            summary = "List schema colors",
            description =
                    "Get the colors that the schemas of a specified workspace are displayed as.",
            tags = {"workspace"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        content =
                                @Content(
                                        mediaType = "application/json",
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                WorkspaceColorDataDTO.class)))
            })
    @GetMapping
    public WorkspaceColorDataDTO getWorkspaceColors(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName) {
        logger.info(
                "Received GET request: \"/api/workspaces/{{}}/colors\" from \"{}\"",
                workspaceName,
                originURL);

        var result = colorUseCase.getWorkspaceColors(workspaceName);

        logger.info(
                "Sending response to GET request: \"/api/workspaces/{{}}/colors\" from \"{}\"",
                workspaceName,
                originURL);
        return result;
    }

    @Operation(
            summary = "Replace schema colors",
            description = "Replace all schema colors of a specified workspace.",
            tags = {"workspace"},
            responses = {@ApiResponse(responseCode = "200")})
    @PutMapping
    public void updateWorkspaceColors(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @RequestBody WorkspaceColorDataDTO colorData) {

        logger.info(
                "Received PUT request: \"/api/workspaces/{{}}/colors\" from \"{}\"",
                workspaceName,
                originURL);

        colorUseCase.replaceWorkspaceColors(workspaceName, colorData);

        logger.info(
                "Sending response to PUT request: \"/api/workspaces/{{}}/colors\" from \"{}\"",
                workspaceName,
                originURL);
    }
}
