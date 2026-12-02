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
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.PublicApi;
import org.rdfarchitect.api.controller.datasets.ImportJobRESTController.ImportJobCreatedResponse;
import org.rdfarchitect.services.update.graph.ImportJobUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("api/workspaces/{workspaceName}/schemas/content/imports")
@RequiredArgsConstructor
public class GraphBulkContentRESTController {

    private static final Logger logger =
            LoggerFactory.getLogger(GraphBulkContentRESTController.class);

    private final ImportJobUseCase importJobUseCase;

    @Operation(
            summary = "Start importing multiple graphs",
            description =
                    "Starts a background import of one or more rdf graphs into the dataset. Accepts multiple files and/or zip archives containing several graph files, and returns the id of the job to poll for progress at /api/workspaces/{workspaceName}/imports/{jobId}.",
            tags = {"graph"},
            parameters =
                    @Parameter(
                            name = "schemaNames",
                            in = ParameterIn.QUERY,
                            description =
                                    "Optional schema names, one per file. Defaults to the file names without extension.",
                            array = @ArraySchema(schema = @Schema(type = "string"))),
            responses = {
                @ApiResponse(responseCode = "202", description = "Import started"),
                @ApiResponse(
                        responseCode = "409",
                        description = "An import is already running for this session")
            })
    @PublicApi
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportJobCreatedResponse> startImport(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The literal name of the dataset.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The files containing the graph data") @RequestParam("files")
                    List<MultipartFile> files,
            @Parameter(hidden = true) HttpServletRequest request) {
        // read the raw values: Spring splits a single value bound to a List at its commas, which a
        // schema name may hold
        var values = request.getParameterValues("schemaNames");
        var schemaNames = values == null ? null : List.of(values);
        logger.info(
                "Received POST request: \"/api/workspaces/{{}}/schemas/content/imports\" from \"{}\".",
                workspaceName,
                originURL);

        var jobId = importJobUseCase.startImport(workspaceName, files, schemaNames);

        logger.info(
                "Sending response to POST request: \"/api/workspaces/{{}}/schemas/content/imports\" to \"{}\": job {}.",
                workspaceName,
                originURL,
                jobId);
        return ResponseEntity.accepted().body(new ImportJobCreatedResponse(jobId));
    }
}
