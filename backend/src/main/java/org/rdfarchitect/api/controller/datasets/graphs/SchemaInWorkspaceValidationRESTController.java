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

package org.rdfarchitect.api.controller.datasets.graphs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.validation.ValidationReportDTO;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.services.validation.workspace.ValidateNamespacePrefixesUseCase;
import org.rdfarchitect.services.validation.workspace.WorkspaceValidationUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/workspaces/{workspaceName}/schemas/{schemaName}")
@RequiredArgsConstructor
public class SchemaInWorkspaceValidationRESTController {

    private static final Logger logger =
            LoggerFactory.getLogger(SchemaInWorkspaceValidationRESTController.class);

    private final WorkspaceValidationUseCase workspaceValidationUseCase;

    private final ValidateNamespacePrefixesUseCase validateNamespacePrefixesUseCase;

    /**
     * Validates one schema against the other schemas of its workspace.
     *
     * @return the report with the findings that involve this schema
     */
    @Operation(
            summary = "Validate schema in workspace",
            description =
                    "Validates a schema against the other schemas of its workspace and returns the issues that involve the schema.",
            tags = {"graph"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        content =
                                @Content(
                                        mediaType = "application/json",
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                ValidationReportDTO.class)))
            })
    @GetMapping("/validate-workspace")
    public ValidationReportDTO validateSchemaInWorkspace(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The name of the schema.") @PathVariable String schemaName) {
        logger.info(
                "Received GET request: \"/api/workspaces/{{}}/schemas/{{}}/validate-workspace\" from \"{}\".",
                workspaceName,
                schemaName,
                originURL);

        var report =
                workspaceValidationUseCase.validateSchemaInWorkspace(
                        new GraphIdentifier(workspaceName, schemaName));

        logger.info(
                "Sending response to GET request: \"/api/workspaces/{{}}/schemas/{{}}/validate-workspace\" to \"{}\".",
                workspaceName,
                schemaName,
                originURL);
        return report;
    }

    /**
     * Checks which namespaces an RDF/XML export of the schema would write with a generated prefix.
     *
     * @return the report with one finding per namespace that has no prefix
     */
    @Operation(
            summary = "Validate the namespace prefixes of a schema",
            description =
                    "Reports the namespaces that an RDF/XML export of the schema would write with a generated prefix such as j.0. This is the namespace prefix rule of the workspace validation on its own.",
            tags = {"graph"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        content =
                                @Content(
                                        mediaType = "application/json",
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                ValidationReportDTO.class)))
            })
    @GetMapping("/validate-namespace-prefixes")
    public ValidationReportDTO validateNamespacePrefixes(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The name of the schema.") @PathVariable String schemaName) {
        logger.info(
                "Received GET request: \"/api/workspaces/{{}}/schemas/{{}}/validate-namespace-prefixes\" from \"{}\".",
                workspaceName,
                schemaName,
                originURL);

        var report =
                validateNamespacePrefixesUseCase.validateNamespacePrefixes(
                        new GraphIdentifier(workspaceName, schemaName));

        logger.info(
                "Sending response to GET request: \"/api/workspaces/{{}}/schemas/{{}}/validate-namespace-prefixes\" to \"{}\".",
                workspaceName,
                schemaName,
                originURL);
        return report;
    }
}
