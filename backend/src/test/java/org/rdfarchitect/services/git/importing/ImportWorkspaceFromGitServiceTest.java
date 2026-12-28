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

package org.rdfarchitect.services.git.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import org.apache.jena.query.ReadWrite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.api.dto.git.GitImportRequestMapper;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.update.graph.ImportGraphsService;
import org.rdfarchitect.services.update.graph.ImportJobService;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.ImportJobStatus;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.JobState;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

class ImportWorkspaceFromGitServiceTest {

    private static final String WORKSPACE = "ws";

    private static final GitImportRequestDTO REQUEST =
            new GitImportRequestDTO("https://example.com/profiles.git", "main", "RDFS", null);

    private static final String CIM16_SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cim:  <http://iec.ch/TC57/2013/CIM-schema-cim16#> .

            cim:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .
            """;

    private static final Set<JobState> RUNNING_STATES =
            EnumSet.of(JobState.READING_SOURCE, JobState.RUNNING, JobState.SCANNING_PREFIXES);

    private DatabasePort database;
    private ImportJobService jobService;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId("session-a");
        var schemaConfig = new SchemaConfig();
        schemaConfig.setNamespaces(Map.of("cim", "http://iec.ch/TC57/CIM100#"));
        database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(schemaConfig));
        jobService = new ImportJobService(new ImportGraphsService(database), null, null, database);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void importWorkspaceFromGit_prefixDiffersFromDefaultPrefixes_importsWithoutAsking() {
        var jobId =
                service(folderWith("Profile.ttl", CIM16_SCHEMA))
                        .importWorkspaceFromGit(WORKSPACE, REQUEST);

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.COMPLETED);
        assertThat(database.listDatasets()).contains(WORKSPACE);
    }

    @Test
    void importWorkspaceFromGit_schemaImported_linksTheWorkspaceToTheCommit() {
        var jobId =
                service(folderWith("Profile.ttl", CIM16_SCHEMA))
                        .importWorkspaceFromGit(WORKSPACE, REQUEST);

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.COMPLETED);
        assertThat(database.getGitLink(WORKSPACE))
                .isEqualTo(
                        new GitLink(
                                "https://example.com/profiles.git",
                                "main",
                                "RDFS",
                                "0".repeat(40)));
    }

    @Test
    void importWorkspaceFromGit_nothingImported_leavesNoWorkspace() {
        var jobId =
                service(folderWith("Broken.rdf", "not rdf"))
                        .importWorkspaceFromGit(WORKSPACE, REQUEST);

        awaitFinished(jobId);
        assertThat(database.listDatasets()).doesNotContain(WORKSPACE);
    }

    @Test
    void importWorkspaceFromGit_folderWithoutSchemaFiles_failsTheJobWithAMessage() {
        GitRepositoryPort emptyFolder =
                (source, credentials, fileNameFilter, cancelled) ->
                        new GitFolder(source.branch(), source.path(), "0".repeat(40), List.of());

        var jobId = service(emptyFolder).importWorkspaceFromGit(WORKSPACE, REQUEST);

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.FAILED);
        assertThat(status.errorMessage()).contains("holds no RDFS files");
        assertThat(database.listDatasets()).doesNotContain(WORKSPACE);
    }

    @Test
    void importWorkspaceFromGit_nameTaken_throwsConflictBeforeFetching() {
        database.createDataset(WORKSPACE);
        GitRepositoryPort unreachable =
                (source, credentials, fileNameFilter, cancelled) -> {
                    throw new AssertionError("fetched although the name is taken");
                };

        assertThatThrownBy(() -> service(unreachable).importWorkspaceFromGit(WORKSPACE, REQUEST))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void importWorkspaceFromGit_onlyShaclFiles_keepsAndLinksTheWorkspaceWithTheConstraintsFiles() {
        var shacl =
                "@prefix sh: <http://www.w3.org/ns/shacl#> . <http://example.com/a> a sh:NodeShape .";

        var jobId =
                service(folderWith("Rules.ttl", shacl)).importWorkspaceFromGit(WORKSPACE, REQUEST);

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(status.files().getFirst().constraintsFileName()).isEqualTo("Rules.ttl");
        assertThat(database.listSchemaNames(WORKSPACE)).isEmpty();
        assertThat(database.getGitLink(WORKSPACE).commitId()).isEqualTo("0".repeat(40));
        try (var transaction = database.beginTransaction(WORKSPACE, ReadWrite.READ)) {
            assertThat(transaction.constraintsFiles().values())
                    .singleElement()
                    .satisfies(file -> assertThat(file.text()).isEqualTo(shacl));
        }
    }

    private ImportWorkspaceFromGitService service(GitRepositoryPort gitRepositoryPort) {
        return new ImportWorkspaceFromGitService(
                gitRepositoryPort,
                database,
                jobService,
                Mappers.getMapper(GitImportRequestMapper.class));
    }

    private static GitRepositoryPort folderWith(String fileName, String content) {
        var file = new GitFile(fileName, content.getBytes(StandardCharsets.UTF_8));
        return (source, credentials, fileNameFilter, cancelled) ->
                new GitFolder(source.branch(), source.path(), "0".repeat(40), List.of(file));
    }

    /** Waits until the job ends or asks about prefixes, which it does instead of ending. */
    private ImportJobStatus awaitFinished(UUID jobId) {
        await().pollInSameThread()
                .atMost(Duration.ofSeconds(10))
                .until(
                        () ->
                                jobService
                                        .getStatus(WORKSPACE, jobId)
                                        .filter(status -> !RUNNING_STATES.contains(status.state()))
                                        .isPresent());
        return jobService.getStatus(WORKSPACE, jobId).orElseThrow();
    }
}
