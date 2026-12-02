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

import io.swagger.v3.oas.models.Operation;

import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.PublicApi;
import org.springframework.web.method.HandlerMethod;

class PublicApiOperationCustomizerTest {

    private final PublicApiOperationCustomizer customizer = new PublicApiOperationCustomizer();

    @Test
    void customize_publicHandler_addsExtension() throws NoSuchMethodException {
        var operation = customizer.customize(new Operation(), handler("publicOperation"));

        assertThat(operation.getExtensions()).containsEntry(PublicApi.OPENAPI_EXTENSION, true);
    }

    @Test
    void customize_internalHandler_addsNoExtension() throws NoSuchMethodException {
        var operation = customizer.customize(new Operation(), handler("internalOperation"));

        assertThat(operation.getExtensions()).isNull();
    }

    private static HandlerMethod handler(String name) throws NoSuchMethodException {
        var controller = new SampleController();
        return new HandlerMethod(controller, SampleController.class.getDeclaredMethod(name));
    }

    static class SampleController {

        @PublicApi
        void publicOperation() {}

        void internalOperation() {}
    }
}
