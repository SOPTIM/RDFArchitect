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

package org.rdfarchitect.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/**
 * Pins the public REST operations. A change to this list changes the public API and has to be
 * reflected in docs/content/reference/public-api.md.
 */
class PublicApiTest {

    private static final String WORKSPACE = "/api/workspaces/{workspaceName}";
    private static final String IMPORTS = WORKSPACE + "/imports";

    private static final Set<String> PUBLIC_OPERATIONS =
            Set.of(
                    "GET /api/session",
                    "GET /api/workspaces",
                    "GET " + WORKSPACE + "/schemas",
                    "GET " + WORKSPACE + "/schemas/{schemaName}/content",
                    "GET " + WORKSPACE + "/changes",
                    "POST " + WORKSPACE + "/schemas/content/imports",
                    "GET " + IMPORTS + "/{jobId}",
                    "DELETE " + IMPORTS + "/{jobId}",
                    "PUT " + IMPORTS + "/{jobId}/prefix-resolutions",
                    "DELETE " + WORKSPACE + "/readonly",
                    "POST /api/snapshots",
                    "GET /api/snapshots/{base64Token}");

    @Test
    void publicApi_annotatedHandlers_matchDocumentedOperations() {
        assertThat(annotatedOperations()).containsExactlyInAnyOrderElementsOf(PUBLIC_OPERATIONS);
    }

    private static Set<String> annotatedOperations() {
        // Includes controllers that a property can switch off, such as the snapshot controllers.
        var environment = new MockEnvironment().withProperty("snapshots.enabled", "true");
        var scanner = new ClassPathScanningCandidateComponentProvider(false, environment);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        var operations = new HashSet<String>();
        for (var candidate : scanner.findCandidateComponents("org.rdfarchitect")) {
            var controller =
                    ClassUtils.resolveClassName(
                            candidate.getBeanClassName(), PublicApiTest.class.getClassLoader());
            var basePath =
                    firstPath(
                            AnnotatedElementUtils.findMergedAnnotation(
                                    controller, RequestMapping.class));
            for (Method method : controller.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(PublicApi.class)) {
                    continue;
                }
                assertThat(method.isAnnotationPresent(Deprecated.class))
                        .as("@PublicApi on deprecated %s", method)
                        .isFalse();
                var mapping =
                        AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                assertThat(mapping)
                        .as("@PublicApi on %s without a request mapping", method)
                        .isNotNull();
                assertThat(mapping.method())
                        .as("@PublicApi on %s needs exactly one HTTP method", method)
                        .hasSize(1);
                operations.add(mapping.method()[0].name() + " " + basePath + firstPath(mapping));
            }
        }
        return operations;
    }

    private static String firstPath(RequestMapping mapping) {
        if (mapping == null || mapping.path().length == 0 || mapping.path()[0].isEmpty()) {
            return "";
        }
        var path = mapping.path()[0];
        return path.startsWith("/") ? path : "/" + path;
    }
}
