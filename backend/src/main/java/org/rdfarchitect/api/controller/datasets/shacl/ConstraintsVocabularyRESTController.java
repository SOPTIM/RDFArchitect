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

import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO;
import org.rdfarchitect.services.shacl.files.GetConstraintsVocabularyUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces/{workspaceName}/shacl/vocabulary")
@RequiredArgsConstructor
public class ConstraintsVocabularyRESTController {

    private static final String VOCABULARY_PATH = "/api/workspaces/{{}}/shacl/vocabulary";

    private static final Logger logger =
            LoggerFactory.getLogger(ConstraintsVocabularyRESTController.class);

    private final GetConstraintsVocabularyUseCase getConstraintsVocabularyUseCase;

    @Operation(
            summary = "Get the vocabulary for constraints files",
            description =
                    "Returns the classes, properties and enum entries of all schemas of the"
                            + " workspace, and the SHACL vocabulary, with their labels and"
                            + " comments.",
            tags = {"shacl"})
    @GetMapping
    public ConstraintsVocabularyDTO getConstraintsVocabulary(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName) {
        logger.info(
                "Received GET request: \"" + VOCABULARY_PATH + "\" from \"{}\".",
                workspaceName,
                originURL);
        var vocabulary = getConstraintsVocabularyUseCase.getConstraintsVocabulary(workspaceName);
        logger.info(
                "Sending response to GET request: \"" + VOCABULARY_PATH + "\" to \"{}\".",
                workspaceName,
                originURL);
        return vocabulary;
    }
}
