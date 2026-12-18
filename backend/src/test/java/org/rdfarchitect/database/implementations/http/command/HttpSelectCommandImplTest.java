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

package org.rdfarchitect.database.implementations.http.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;

import org.apache.jena.query.QueryFactory;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

class HttpSelectCommandImplTest {

    private static final String LARGE_TEXT = "x".repeat(1_000_000);

    private final List<String> messages = new CopyOnWriteArrayList<>();

    private HttpServer server;

    private Logger logger;

    private Level previousLevel;

    private AbstractAppender appender;

    @BeforeEach
    void captureDebugMessages() {
        logger = (Logger) LogManager.getLogger(HttpSelectCommandImpl.class);
        previousLevel = logger.getLevel();
        appender =
                new AbstractAppender("captured", null, null, true, Property.EMPTY_ARRAY) {
                    @Override
                    public void append(LogEvent event) {
                        messages.add(event.getMessage().getFormattedMessage());
                    }
                };
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
    }

    @AfterEach
    void tearDown() {
        logger.removeAppender(appender);
        appender.stop();
        logger.setLevel(previousLevel);
        if (server != null) {
            server.stop(0);
        }
    }

    /** A SPARQL endpoint for the workspace {@code ws} that answers every query with the body. */
    private String endpointAnswering(String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(
                "/ws",
                exchange -> {
                    exchange.getRequestBody().readAllBytes();
                    var bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders()
                            .add("Content-Type", "application/sparql-results+json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (var out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void execute_resultWithLargeLiteral_keepsDebugMessagesShort() throws IOException {
        var endpoint =
                endpointAnswering(
                        """
                        {"head": {"vars": ["s", "o"]}, "results": {"bindings": [
                          {"s": {"type": "uri", "value": "urn:large"},
                           "o": {"type": "literal", "value": "%s"}},
                          {"s": {"type": "uri", "value": "urn:small"},
                           "o": {"type": "literal", "value": "small"}}
                        ]}}
                        """
                                .formatted(LARGE_TEXT));
        var command =
                new HttpSelectCommandImpl()
                        .setEndpoint(endpoint)
                        .setWorkspaceName("ws")
                        .setQuery(QueryFactory.create("SELECT ?s ?o WHERE { ?s ?p ?o }"));

        var result = command.execute().asResultSet();

        assertThat(result.next().getLiteral("o").getString()).isEqualTo(LARGE_TEXT);
        assertThat(result.next().getLiteral("o").getString()).isEqualTo("small");
        assertThat(result.hasNext()).isFalse();
        assertThat(messages)
                .isNotEmpty()
                .allSatisfy(message -> assertThat(message).hasSizeLessThan(10_000))
                .anySatisfy(message -> assertThat(message).contains("2 rows"));
    }
}
