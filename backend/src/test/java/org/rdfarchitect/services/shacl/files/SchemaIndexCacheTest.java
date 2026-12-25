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

package org.rdfarchitect.services.shacl.files;

import static org.assertj.core.api.Assertions.assertThat;

import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationApi;

import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;

import java.util.UUID;

class SchemaIndexCacheTest {

    private static final String SCHEMA =
            """
            @prefix cim: <http://iec.ch/TC57/CIM100#> .
            @prefix dcat: <http://www.w3.org/ns/dcat#> .
            @prefix owl: <http://www.w3.org/2002/07/owl#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            <http://example.org/Test> a owl:Ontology ;
                owl:versionIRI <http://example.org/Test/1.0> ;
                dcat:keyword "TST" .
            cim:Thing a rdfs:Class ; rdfs:label "Thing"@en .
            """;

    private DatabasePort databasePort;
    private SchemaIndexCache cache;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        cache = new SchemaIndexCache();
        addWorkspace("ws");
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void get_constraintsFileSaved_keepsTheIndex() {
        var before = index("ws");
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            var file = new ConstraintsFile(UUID.randomUUID(), "a.ttl", "");
            transaction.constraintsFiles().put(file.getId(), file);
            transaction.commit("Created a.ttl");
        }

        assertThat(index("ws")).isSameAs(before);
    }

    @Test
    void get_schemaChanged_buildsTheIndexAgain() {
        var before = index("ws");
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            transaction
                    .graph("Test")
                    .getRdfGraph()
                    .add(
                            Triple.create(
                                    NodeFactory.createURI("http://iec.ch/TC57/CIM100#Other"),
                                    RDF.type.asNode(),
                                    RDFS.Class.asNode()));
            transaction.commit("Added Other");
        }

        var after = index("ws");

        assertThat(after).isNotSameAs(before);
        assertThat(after.schemaIndex().allClasses())
                .contains(NodeFactory.createURI("http://iec.ch/TC57/CIM100#Other"));
    }

    @Test
    void get_moreWorkspacesThanEntries_dropsTheLeastRecentlyUsedIndex() {
        cache = new SchemaIndexCache(2);
        addWorkspace("ws2");
        addWorkspace("ws3");
        var first = index("ws");
        var second = index("ws2");
        index("ws");

        index("ws3");

        assertThat(index("ws")).isSameAs(first);
        assertThat(index("ws2")).isNotSameAs(second);
    }

    private void addWorkspace(String workspaceName) {
        databasePort.createDataset(workspaceName);
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            transaction.createGraph("Test", RDFParser.fromString(SCHEMA, Lang.TURTLE).toGraph());
            transaction.commit("Added Test");
        }
    }

    private SparqlValidationApi index(String workspaceName) {
        var workspaceId = databasePort.workspaceId(workspaceName);
        SchemaIndexCache.Lookup lookup;
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            lookup = cache.lookUp(workspaceId, transaction);
        }
        return cache.resolve(lookup).api();
    }
}
