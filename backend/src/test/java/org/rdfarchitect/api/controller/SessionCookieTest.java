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

package org.rdfarchitect.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

/** The session cookie as the server sends it with the default configuration. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionCookieTest {

    @LocalServerPort private int port;

    @Test
    void getSession_defaultConfiguration_setsHttpOnlyCookie() {
        var response =
                RestClient.create()
                        .get()
                        .uri("http://localhost:" + port + "/api/session")
                        .retrieve()
                        .toBodilessEntity();

        assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
                .startsWith("RDFA_SESSION_ID=")
                .contains("; HttpOnly");
    }
}
