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

import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.PublicApi;
import org.springdoc.core.models.GroupedOpenApi;

import java.lang.reflect.Method;
import java.util.Optional;

class APIConfigTest {

    private final GroupedOpenApi publicOperations = new APIConfig().publicOperations();

    @Test
    void publicOperations_publicHandler_isIncluded() throws NoSuchMethodException {
        assertThat(includes(SampleController.class.getDeclaredMethod("publicOperation"))).isTrue();
    }

    @Test
    void publicOperations_internalHandler_isExcluded() throws NoSuchMethodException {
        assertThat(includes(SampleController.class.getDeclaredMethod("internalOperation")))
                .isFalse();
    }

    @Test
    void rdfArchitectOpenAPI_descriptionResource_pointsToPublicApi() {
        var resolver = new AppVersionResolver("1.2.3", Optional::empty, Optional::empty);

        var description = new APIConfig().rdfArchitectOpenAPI(resolver).getInfo().getDescription();

        assertThat(description)
                .contains("**Public API**")
                .contains("https://rdfarchitect.soptim.de/reference/public-api");
    }

    @Test
    void rdfArchitectOpenAPI_links_pointToDocumentationAndGitHub() {
        var resolver = new AppVersionResolver("1.2.3", Optional::empty, Optional::empty);

        var openApi = new APIConfig().rdfArchitectOpenAPI(resolver);

        assertThat(openApi.getExternalDocs().getUrl()).isEqualTo("https://rdfarchitect.soptim.de");
        assertThat(openApi.getInfo().getContact().getUrl())
                .isEqualTo("https://github.com/SOPTIM/RDFArchitect");
    }

    private boolean includes(Method method) {
        return publicOperations.getOpenApiMethodFilters().stream()
                .allMatch(filter -> filter.isMethodToInclude(method));
    }

    static class SampleController {

        @PublicApi
        void publicOperation() {}

        void internalOperation() {}
    }
}
