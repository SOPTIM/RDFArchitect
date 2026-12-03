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

package org.rdfarchitect.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.PublicApi;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

import java.util.HashSet;
import java.util.Set;

/** Checks the OpenAPI documents that springdoc serves, not the customizer alone. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"springdoc.api-docs.enabled=true", "snapshots.enabled=true"})
class PublicApiOpenApiDocumentsTest {

    @LocalServerPort private int port;

    @Test
    void publicGroup_everyOperation_isMarkedPublic() throws Exception {
        var publicDocument = fetch("/v3/api-docs/public");

        assertThat(operations(publicDocument, false)).isNotEmpty();
        assertThat(operations(publicDocument, true))
                .containsExactlyInAnyOrderElementsOf(operations(publicDocument, false));
    }

    @Test
    void allGroup_publicOperations_areMarkedPublic() throws Exception {
        var publicOperations = operations(fetch("/v3/api-docs/public"), false);

        var markedInAll = operations(fetch("/v3/api-docs/all"), true);

        assertThat(markedInAll).containsExactlyInAnyOrderElementsOf(publicOperations);
    }

    private JsonNode fetch(String path) throws Exception {
        var body =
                RestClient.create()
                        .get()
                        .uri("http://127.0.0.1:" + port + path)
                        .retrieve()
                        .body(String.class);
        return new ObjectMapper().readTree(body);
    }

    /** Returns "METHOD path" of every operation, or only of those marked public. */
    private static Set<String> operations(JsonNode document, boolean markedOnly) {
        var operations = new HashSet<String>();
        document.path("paths")
                .properties()
                .forEach(
                        path ->
                                path.getValue()
                                        .properties()
                                        .forEach(
                                                operation -> {
                                                    var marked =
                                                            operation
                                                                    .getValue()
                                                                    .path(
                                                                            PublicApi
                                                                                    .OPENAPI_EXTENSION)
                                                                    .asBoolean(false);
                                                    if (!markedOnly || marked) {
                                                        operations.add(
                                                                operation.getKey().toUpperCase()
                                                                        + " "
                                                                        + path.getKey());
                                                    }
                                                }));
        return operations;
    }
}
