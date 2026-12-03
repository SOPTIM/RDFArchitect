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

import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;

import org.apache.tomcat.util.buf.EncodedSolidusHandling;
import org.rdfarchitect.api.PublicApi;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.tomcat.TomcatConnectorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class APIConfig {

    private static final String DESCRIPTION =
            """
            REST API of the RDFArchitect backend. RDFArchitect edits RDFS schemas with CIM extensions and their SHACL constraints.

            ## Public and internal operations

            - The definition **Public API** (top right) lists the operations external tools may rely on. They change incompatibly only in a major release.
            - All other operations serve the RDFArchitect frontend. They are internal and may change in any release.
            - Details: [Public API](https://rdfarchitect.soptim.de/reference/public-api)
            """;

    // needed to use encoded special chars in url-parameter
    @Bean
    TomcatConnectorCustomizer connectorCustomizer() {
        return connector ->
                connector.setEncodedSolidusHandling(EncodedSolidusHandling.DECODE.getValue());
    }

    @Bean
    OpenAPI rdfArchitectOpenAPI(AppVersionResolver appVersionResolver) {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("RDFArchitect backend")
                                .version(appVersionResolver.resolveVersion())
                                .description(DESCRIPTION)
                                .license(
                                        new License()
                                                .name("Apache License 2.0")
                                                .url("https://www.apache.org/licenses/LICENSE-2.0"))
                                .contact(
                                        new Contact()
                                                .name("RDFArchitect on GitHub")
                                                .url("https://github.com/SOPTIM/RDFArchitect")))
                .externalDocs(
                        new ExternalDocumentation()
                                .description("Documentation")
                                .url("https://rdfarchitect.soptim.de"))
                .servers(
                        List.of(
                                new Server()
                                        .description("local hosted")
                                        .url("http://localhost:8080/")));
    }

    /** Lists every operation in Swagger UI. Without it, Swagger UI only offers the groups. */
    @Bean
    GroupedOpenApi allOperations() {
        return GroupedOpenApi.builder()
                .group("all")
                .displayName("All operations")
                .pathsToMatch("/**")
                .build();
    }

    /** Lists the {@link PublicApi} operations, served at {@code /v3/api-docs/public}. */
    @Bean
    GroupedOpenApi publicOperations() {
        return GroupedOpenApi.builder()
                .group("public")
                .displayName("Public API")
                .addOpenApiMethodFilter(method -> method.isAnnotationPresent(PublicApi.class))
                .build();
    }
}
