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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.rdfarchitect.services.archive.ArchiveFiles.turtle;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.RDFFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.api.dto.git.GitImportRequestMapper;
import org.rdfarchitect.api.dto.git.GitPreviewRequestDTO;
import org.rdfarchitect.config.AppVersionResolver;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.git.GitBrowsePort;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.git.GitSource;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceService;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceService;
import org.rdfarchitect.services.select.QueryGraphService;
import org.rdfarchitect.services.update.graph.ImportGraphsService;
import org.rdfarchitect.services.update.graph.ImportJobService;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.ImportJobStatus;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.JobState;
import org.rdfarchitect.services.update.graph.ImportOutcome.WorkspaceImported;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.URI;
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
            new GitImportRequestDTO("https://example.com/profiles.git", "main", "RDFS", null, null);

    private static final String CIM16_SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cim:  <http://iec.ch/TC57/2013/CIM-schema-cim16#> .

            cim:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .
            """;

    private static final Set<JobState> RUNNING_STATES =
            EnumSet.of(
                    JobState.READING_SOURCE,
                    JobState.RUNNING,
                    JobState.SCANNING_PREFIXES,
                    JobState.CHECKING_SCHEMAS);

    private final GitBrowsePort git = mock(GitBrowsePort.class);
    private final GitPreviewStore previews = new GitPreviewStore(new GitImportProperties());
    private final GitBrowseService browse = new GitBrowseService(git, previews);
    private DatabasePort database;
    private ImportJobService jobService;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId("session-a");
        var schemaConfig = new SchemaConfig();
        schemaConfig.setNamespaces(Map.of("cim", "http://iec.ch/TC57/CIM100#"));
        database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(schemaConfig));
        jobService =
                new ImportJobService(
                        new ImportGraphsService(database),
                        null,
                        new ImportWorkspaceService(database),
                        database);
    }

    @AfterEach
    void tearDown() {
        previews.shutdown();
        SessionContext.clear();
    }

    @Test
    void importWorkspaceFromGit_previewBelongsToSession_importsOnlyOnceFromThatSession() {
        var id = UUID.randomUUID();
        var source = new GitSource(URI.create(REQUEST.repositoryUrl()), "main", "RDFS");
        var snapshot = mock(GitSnapshot.class);
        when(git.preview(any(), any(), any())).thenReturn(snapshot);
        var file = new GitFile("Profile.ttl", CIM16_SCHEMA.getBytes(StandardCharsets.UTF_8));
        when(snapshot.readFolder("RDFS"))
                .thenReturn(new GitFolder("main", "RDFS", "1".repeat(40), List.of(file)));
        browse.previewGitBranch(
                id, new GitPreviewRequestDTO(REQUEST.repositoryUrl(), " main ", null));

        SessionContext.setSessionId("session-b");
        browse.discardGitPreview(id);
        assertThatThrownBy(() -> previews.consume(id, source))
                .isInstanceOf(GitImportException.class);
        SessionContext.setSessionId("session-a");
        var request = new GitImportRequestDTO(REQUEST.repositoryUrl(), " main ", "RDFS", null, id);
        var jobId =
                service(folderWith("Unused.ttl", "invalid"))
                        .importWorkspaceFromGit(WORKSPACE, request);
        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.COMPLETED);
        assertThat(database.getGitLink(WORKSPACE).commitId()).isEqualTo("1".repeat(40));
        assertThatThrownBy(() -> previews.consume(id, source))
                .isInstanceOf(GitImportException.class);
    }

    @Test
    void importWorkspaceFromGit_workspaceOnly_restoresSavedDiagramAndLinksRevision()
            throws IOException {
        var resource =
                new ClassPathResource(
                        "org/rdfarchitect/services/archive/workspace-format-1.0.rdfa");
        var status = importFolder(new GitFile("Saved.RDFA", resource.getContentAsByteArray()));

        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(database.getGitLink(WORKSPACE).workspaceFileName()).isEqualTo("Saved.RDFA");
        try (var tx = database.beginTransaction(WORKSPACE, ReadWrite.READ)) {
            assertThat(tx.diagrams()).hasSize(1);
        }
    }

    @Test
    void importWorkspaceFromGit_mixedExports_warnsOnlyForAffectedSchemas() {
        var names =
                List.of(
                        "Original",
                        "Export",
                        "Comment",
                        "Language",
                        "Unprefixed",
                        "Changed",
                        "Moved",
                        "Missing",
                        "Ambiguous",
                        "Broken");
        var schema =
                CIM16_SCHEMA
                        + """
                @prefix cims: <%s> .
                @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .
                cim:Package_Grid a cims:ClassCategory ; rdfs:label "Grid"@en .
                cim:Package_Grid rdfs:comment "<b>Grid</b>"^^xsd:string .
                cim:Gadget rdfs:comment "See &lt;md:Model.created&gt;"^^xsd:string .
                cim:Gadget rdfs:comment "Zero"^^xsd:string .
                cim:Gadget.size a rdf:Property ; <https://schema.org/domainIncludes> cim:Gadget .
                cim:Gadget cims:belongsToCategory cim:Package_Grid ; cim:property [ rdfs:label "Length" ] .
                """
                                .formatted(CIMS.namespace);
        var twoLoadPackages =
                schema
                        + """
                cim:Package_Load a cims:ClassCategory ; rdfs:label "Load"@en .
                cim:Load a cims:ClassCategory ; rdfs:label "Load"@en .
                """;
        database.createDataset("original");
        try (var tx = database.beginTransaction("original", ReadWrite.WRITE)) {
            names.stream()
                    .filter(name -> !name.equals("Moved"))
                    .forEach(name -> tx.createGraph(name, turtle(schema)));
            tx.createGraph("Moved", turtle(twoLoadPackages + "cim:Load rdfs:comment \"Peak\" ."));
            tx.commitWithoutHistory();
        }
        database.setGitLink(
                "original", new GitLink("https://example.com/old.git", "old", "", "abc"));
        var archive =
                new ExportWorkspaceService(database, new AppVersionResolver("test"))
                        .exportWorkspace("original");
        var rdf =
                new QueryGraphService(database, null, null, null)
                        .getSchema(new GraphIdentifier("original", "Export"), RDFFormat.RDFXML);
        var status =
                importFolder(
                        new GitFile("Saved.rdfa", archive),
                        file("Original.ttl", schema),
                        file("Original.trig", schema),
                        file("Comment.ttl", schema.replace("^^xsd:string", "^^rdf:XMLLiteral")),
                        file("Language.ttl", schema.replace("^^xsd:string", "@en")),
                        new GitFile("Export.rdf", rdf.toByteArray()),
                        file("Unprefixed.ttl", schema.replace("Package_", "")),
                        file(
                                "Changed.ttl",
                                schema.replace("Package_", "").replace("Length", "Width")),
                        file(
                                "Moved.ttl",
                                twoLoadPackages + "cim:Package_Load rdfs:comment \"Peak\" ."),
                        file("Missing.nq", "<urn:s> <urn:p> <urn:o> <urn:g> ."),
                        file("Ambiguous.ttl", CIM16_SCHEMA),
                        file("Ambiguous.rdf", ""),
                        file("Broken.ttl", "invalid turtle"),
                        file("Extra.ttl", CIM16_SCHEMA));

        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(database.getGitLink(WORKSPACE).repositoryUrl())
                .isEqualTo(REQUEST.repositoryUrl());
        assertThat(database.listSchemaNames(WORKSPACE)).containsExactlyInAnyOrderElementsOf(names);
        var outcome = (WorkspaceImported) status.outcome();
        assertThat(outcome.info())
                .containsExactlyInAnyOrder(
                        "\"Export.rdf\" differs only in the use of the Package_ prefix.",
                        "\"Unprefixed.ttl\" differs only in the use of the Package_ prefix.");
        assertThat(outcome.notices())
                .containsExactlyInAnyOrder(
                        "\"Changed.ttl\" differs from the saved workspace.",
                        "\"Language.ttl\" differs from the saved workspace.",
                        "\"Moved.ttl\" differs from the saved workspace.",
                        "No RDFS file was found for schema \"Missing\".",
                        "Multiple RDFS files match schema \"Ambiguous\".",
                        "Could not read \"Broken.ttl\".");
        try (var tx = database.beginTransaction(WORKSPACE, ReadWrite.READ)) {
            var saved = GraphUtils.deepCopy(tx.graph("Changed").getRdfGraph());
            GraphUtils.removeUUIDs(saved);
            CIMModifyingUtils.removeInternalStatements(saved);
            assertThat(saved.isIsomorphicWith(turtle(schema))).isTrue();
        }
    }

    @Test
    void importWorkspaceFromGit_multipleWorkspaceFiles_rejectsFolder() {
        var status = importFolder(file("First.rdfa", ""), file("Second.RDFA", ""));
        assertThat(status.errorMessage()).contains("multiple .rdfa");
        assertThat(database.listDatasets()).doesNotContain(WORKSPACE);
    }

    @Test
    void importWorkspaceFromGit_invalidArchive_doesNotFallBackToSchemas() {
        var status =
                importFolder(file("Broken.rdfa", "invalid"), file("Profile.ttl", CIM16_SCHEMA));
        assertThat(status.problems()).isNotEmpty();
        assertThat(database.listDatasets()).doesNotContain(WORKSPACE);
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
                previews,
                gitRepositoryPort,
                database,
                jobService,
                Mappers.getMapper(GitImportRequestMapper.class));
    }

    private ImportJobStatus importFolder(GitFile... files) {
        return awaitFinished(service(folderWith(files)).importWorkspaceFromGit(WORKSPACE, REQUEST));
    }

    private static GitFile file(String name, String content) {
        return new GitFile(name, content.getBytes(StandardCharsets.UTF_8));
    }

    private static GitRepositoryPort folderWith(String fileName, String content) {
        return folderWith(file(fileName, content));
    }

    private static GitRepositoryPort folderWith(GitFile... files) {
        return (source, credentials, fileNameFilter, cancelled) ->
                new GitFolder(source.branch(), source.path(), "0".repeat(40), List.of(files));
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
