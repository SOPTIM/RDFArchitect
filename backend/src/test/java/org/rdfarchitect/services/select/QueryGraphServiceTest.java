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

package org.rdfarchitect.services.select;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import static utils.TestUtils.readMultipartFileFromFile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.ClassUMLAdaptedDTO;
import org.rdfarchitect.api.dto.ClassUMLAdaptedMapper;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.rdf.graph.source.builder.implementations.GraphFileSourceBuilderImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import utils.TestWorkspaces;

import java.util.UUID;

@SpringBootTest
class QueryGraphServiceTest {

    private static final String PATH = "src/test/java/org/rdfarchitect/services/select/";
    private static final String PREFIX = "http://example.org#";

    private final GraphIdentifier graphIdentifier =
            new GraphIdentifier("default", "http://example.org/labels");

    @Autowired private ClassUMLAdaptedMapper classMapper;
    @Autowired private PackageMapper packageMapper;

    private QueryGraphService queryGraphService;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        var schemaConfig = new SchemaConfig();
        var databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(schemaConfig));
        queryGraphService =
                new QueryGraphService(databasePort, classMapper, packageMapper, schemaConfig);
        var graphSource =
                new GraphFileSourceBuilderImpl()
                        .setFile(readMultipartFileFromFile(PATH, "several-labels.ttl"))
                        .setGraphName(graphIdentifier.schemaName())
                        .build();
        TestWorkspaces.createGraph(databasePort, graphIdentifier, graphSource.graph());
    }

    @Test
    void listInternalPackages_severalLabelsAndComments_returnsEachPackageOnce() {
        assertThat(queryGraphService.listInternalPackages(graphIdentifier))
                .extracting(PackageDTO::getLabel)
                .containsExactlyInAnyOrder("Core", "ChildPackage", "default");
    }

    @Test
    void getClassList_classesWithSeveralLabels_returnsEachOnceWithIriAndPreferredLabel() {
        var classes = queryGraphService.getClassList(graphIdentifier, true);

        assertThat(classes)
                .extracting(ClassUMLAdaptedDTO::getIri, ClassUMLAdaptedDTO::getLabel)
                .containsExactly(
                        tuple(PREFIX + "Child", "Child"),
                        tuple(PREFIX + "DemoZone", "Bereich"),
                        tuple(PREFIX + "Neutral", "Neutral"),
                        tuple(PREFIX + "Two", "Two"));
    }
}
