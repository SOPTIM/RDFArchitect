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

package org.rdfarchitect.database.snapshots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.RDFLanguages;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.sparql.graph.GraphFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.DatabaseConfig;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.ConstraintsFilesGraph;
import org.rdfarchitect.database.DatabaseConnection;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.SchemaIri;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.rdf.TestRDFUtils;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

class FusekiSnapshotAdapterTest {

    private static final String WORKSPACE = "cgmes";

    /** The graphs the stub Fuseki received, by graph IRI. */
    private final Map<String, Model> storedGraphs = new ConcurrentHashMap<>();

    private HttpServer fuseki;

    private DatabasePort databasePort;

    private FusekiSnapshotAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        fuseki = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        fuseki.createContext("/", this::answer);
        fuseki.start();
        var config = new DatabaseConfig();
        config.setHttpEndpoint("http://127.0.0.1:" + fuseki.getAddress().getPort());
        SessionContext.setSessionId("session-a");
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        adapter = new FusekiSnapshotAdapter(databasePort, mock(DatabaseConnection.class), config);
    }

    @AfterEach
    void tearDown() {
        fuseki.stop(0);
        SessionContext.clear();
    }

    /**
     * Answers ping and dataset creation, and keeps each graph put with the Graph Store Protocol.
     */
    private void answer(HttpExchange exchange) throws IOException {
        var query = exchange.getRequestURI().getRawQuery();
        if ("PUT".equals(exchange.getRequestMethod()) && query != null) {
            var graphIri =
                    URLDecoder.decode(query.replaceFirst("^graph=", ""), StandardCharsets.UTF_8);
            var model = ModelFactory.createDefaultModel();
            RDFParser.source(exchange.getRequestBody())
                    .lang(
                            RDFLanguages.contentTypeToLang(
                                    exchange.getRequestHeaders().getFirst("Content-Type")))
                    .parse(model);
            storedGraphs.put(graphIri, model);
        } else {
            exchange.getRequestBody().readAllBytes();
        }
        exchange.sendResponseHeaders(200, -1);
        exchange.close();
    }

    @ParameterizedTest(name = "with files: {0}")
    @ValueSource(booleans = {false, true})
    void createSnapshot_writesTheConstraintsFilesGraphOnlyWhenThereAreFiles(boolean withFiles) {
        var file = new ConstraintsFile(UUID.randomUUID(), "EQ.ttl", "# rules\r\n");
        var schema = GraphFactory.createDefaultGraph();
        schema.add(TestRDFUtils.triple("a a a"));
        databasePort.createWorkspaceIfAbsent(WORKSPACE);
        try (var transaction = databasePort.beginTransaction(WORKSPACE, ReadWrite.WRITE)) {
            transaction.createGraph("EQ", schema);
            if (withFiles) {
                transaction.constraintsFiles().put(file.getId(), file);
            }
            transaction.commit("added the schema and the files");
        }

        adapter.createSnapshot(WORKSPACE);

        if (withFiles) {
            assertThat(storedGraphs)
                    .containsOnlyKeys(SchemaIri.of("EQ"), ConstraintsFilesGraph.IRI);
            assertThat(ConstraintsFilesGraph.read(storedGraphs.get(ConstraintsFilesGraph.IRI)))
                    .isEqualTo(List.of(file));
        } else {
            assertThat(storedGraphs).containsOnlyKeys(SchemaIri.of("EQ"));
        }
    }

    @Test
    void createSnapshot_constraintsFilesWithoutSchema_writesThePrefixes() {
        var file = new ConstraintsFile(UUID.randomUUID(), "EQ.ttl", "# rules\n");
        databasePort.createWorkspaceIfAbsent(WORKSPACE);
        try (var transaction = databasePort.beginTransaction(WORKSPACE, ReadWrite.WRITE)) {
            transaction.setPrefixes(
                    PrefixMapping.Factory.create().setNsPrefix("ex", "http://example.org/ns#"));
            transaction.constraintsFiles().put(file.getId(), file);
            transaction.commit("added the prefix and the file");
        }

        adapter.createSnapshot(WORKSPACE);

        assertThat(storedGraphs).containsOnlyKeys(ConstraintsFilesGraph.IRI);
        assertThat(storedGraphs.get(ConstraintsFilesGraph.IRI).getNsPrefixMap())
                .isEqualTo(Map.of("ex", "http://example.org/ns#"));
    }
}
