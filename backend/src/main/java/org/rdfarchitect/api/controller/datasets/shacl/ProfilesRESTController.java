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

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.shacl.ProfileDTO;
import org.rdfarchitect.services.shacl.profiles.ListProfilesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/workspaces/{workspaceName}/shacl/profiles")
@RequiredArgsConstructor
public class ProfilesRESTController {

    private static final Logger logger = LoggerFactory.getLogger(ProfilesRESTController.class);

    private final ListProfilesUseCase listProfilesUseCase;

    @Operation(
            summary = "List profiles",
            description =
                    "Lists the profiles that the PROF files among the constraints files describe,"
                            + " ordered by token, each with the schemas that have its version IRI"
                            + " and the constraints files it names. A file the workspace lacks has"
                            + " no fileId.",
            tags = {"shacl"})
    @GetMapping
    public List<ProfileDTO> listProfiles(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName) {
        logger.info(
                "Received GET request: \"/api/workspaces/{{}}/shacl/profiles\" from \"{}\".",
                workspaceName,
                originURL);
        var profiles = listProfilesUseCase.listProfiles(workspaceName);
        logger.info(
                "Sending response to GET request: \"/api/workspaces/{{}}/shacl/profiles\" to"
                        + " \"{}\".",
                workspaceName,
                originURL);
        return profiles;
    }
}
