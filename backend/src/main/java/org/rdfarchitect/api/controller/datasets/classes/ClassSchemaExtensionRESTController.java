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

package org.rdfarchitect.api.controller.datasets.classes;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.ClassExtensionResultDTO;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.services.ClassExtensionUseCase;
import org.rdfarchitect.services.PreviewClassExtensionUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("api/workspaces/{workspaceName}/classes/extendToSchema")
@RequiredArgsConstructor
public class ClassSchemaExtensionRESTController {

    private static final Logger logger =
            LoggerFactory.getLogger(ClassSchemaExtensionRESTController.class);

    private final ClassExtensionUseCase classExtensionUseCase;
    private final PreviewClassExtensionUseCase previewClassExtensionUseCase;

    /**
     * The classes to extend and where to.
     *
     * @param schemaName the schema the classes are extended into
     * @param classUUIDs the uuids of the classes
     * @param withInheritance whether the superclasses are created as well
     * @param superClassPackage the IRI of the package for the new superclasses, or null for the
     *     default package
     */
    public record ExtendToSchemaRequest(
            String schemaName,
            List<String> classUUIDs,
            boolean withInheritance,
            String superClassPackage) {}

    /**
     * The classes an extension with inheritance is previewed for.
     *
     * @param schemaName the schema the classes would be extended into
     * @param classUUIDs the uuids of the classes
     */
    public record ExtendToSchemaPreviewRequest(String schemaName, List<String> classUUIDs) {}

    @Operation(
            summary = "Extend classes into another schema",
            description =
                    "Creates a stub of every given class in another graph of the same dataset, optionally stubbing their superclasses as well. The classes may come from different graphs and are addressed either by the uuid they carry there or by the uuid of their merged class. Classes that are already defined in the target graph are left untouched. Each stub is placed in the package with the IRI of its source package, which is created where needed. New superclass stubs are all placed in the package that superClassPackage names, created where needed, or in the default package if it is empty.",
            tags = {"class"})
    @PostMapping
    public List<ClassExtensionResultDTO> extendToSchema(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The literal name of the dataset.") @PathVariable
                    String workspaceName,
            @RequestBody ExtendToSchemaRequest request) {
        logger.info(
                "Received POST request: \"/api/workspaces/{{}}/classes/extendToSchema\" from \"{}\".",
                workspaceName,
                originURL);

        var targetGraphIdentifier = new GraphIdentifier(workspaceName, request.schemaName());

        var results =
                classExtensionUseCase.extendClasses(
                        workspaceName,
                        request.classUUIDs(),
                        targetGraphIdentifier,
                        request.withInheritance(),
                        request.superClassPackage());

        logger.info(
                "Sending response to POST request: \"/api/workspaces/{{}}/classes/extendToSchema\" to \"{}\".",
                workspaceName,
                originURL);
        return results;
    }

    @Operation(
            summary = "Preview extending classes with their superclasses",
            description =
                    "Lists the superclasses that extending the given classes with their inheritance would create in another graph, as IRIs sorted by local name. Nothing is changed.",
            tags = {"class"})
    @PostMapping("/preview")
    public List<String> previewExtendToSchema(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The literal name of the dataset.") @PathVariable
                    String workspaceName,
            @RequestBody ExtendToSchemaPreviewRequest request) {
        logger.info(
                "Received POST request: \"/api/workspaces/{{}}/classes/extendToSchema/preview\" from \"{}\".",
                workspaceName,
                originURL);
        return previewClassExtensionUseCase.previewExtension(
                workspaceName,
                request.classUUIDs(),
                new GraphIdentifier(workspaceName, request.schemaName()));
    }
}
