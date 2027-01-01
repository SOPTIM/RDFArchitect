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

package org.rdfarchitect.services.update.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.awaitility.Awaitility.await;

import org.apache.jena.shared.impl.PrefixMappingImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.context.UserSettings;
import org.rdfarchitect.context.UserSettingsContext;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.graph.InvalidPrefixException;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceUseCase;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceUseCase.WorkspaceImportResult;
import org.rdfarchitect.services.archive.importing.InvalidWorkspaceArchiveException;
import org.rdfarchitect.services.update.graph.ImportGraphsUseCase.ImportResult;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceReport;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceWorkspace;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.FileState;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.ImportJobStatus;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.JobState;
import org.rdfarchitect.services.update.graph.ImportOutcome.GraphsImported;
import org.rdfarchitect.services.update.graph.ImportOutcome.WorkspaceImported;
import org.rdfarchitect.services.update.graph.ImportProgressListener.Outcome;
import org.rdfarchitect.services.update.graph.ImportProgressListener.PlannedImport;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

class ImportJobServiceTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final String DATASET = "ds";

    private static final String CIM16 = "http://iec.ch/TC57/2013/CIM-schema-cim16#";
    private static final String CIM18 = "http://iec.ch/TC57/2023/CIM-schema-cim18#";
    private static final String RDFS = "http://www.w3.org/2000/01/rdf-schema#";

    private static final PrefixComparison COMPARISON =
            new PrefixComparison(
                    "cim:",
                    new PrefixBinding(CIM16, List.of()),
                    List.of(new PrefixBinding(CIM18, List.of("first.ttl"))),
                    true);

    private static final PrefixComparison RDFS_COMPARISON =
            new PrefixComparison("rdfs:", new PrefixBinding(RDFS, List.of()), List.of(), false);

    private static final String SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix ex:   <http://example.com#> .

            ex:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .
            """;

    private ImportJobService service;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId("session-a");
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
        UserSettingsContext.clear();
        if (service != null) {
            service.shutdown();
        }
    }

    @Test
    void startImport_realImport_reportsEveryFileAndTheImportedGraphs() {
        service = jobService(realImportService());

        var jobId =
                service.startImport(
                        DATASET, List.of(graphFile("first.ttl"), graphFile("second.ttl")), null);

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(status.files())
                .extracting(file -> file.fileName() + ":" + file.state())
                .containsExactly("first.ttl:IMPORTED", "second.ttl:IMPORTED");
        assertThat(graphsImported(status).schemaNames()).containsExactly("first", "second");
        assertThat(graphsImported(status).failedFileNames()).isEmpty();
    }

    @Test
    void startImport_runsWithTheSessionAndSettingsOfTheRequestThatStartedIt() {
        // The import thread inherits both thread-local contexts from the request.
        UserSettingsContext.set(new UserSettings(true, false));
        var observedSession = new AtomicReference<String>();
        var observedSettings = new AtomicReference<UserSettings>();
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            observedSession.set(SessionContext.getSessionId());
                            observedSettings.set(UserSettingsContext.get());
                            return new ImportResult();
                        });

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        awaitFinished(jobId);
        assertThat(observedSession.get()).isEqualTo("session-a");
        assertThat(observedSettings.get()).isEqualTo(new UserSettings(true, false));
    }

    @Test
    void startImport_uploadedFilesAreTakenOverSoTheySurviveTheRequest() throws Exception {
        var received = new AtomicReference<MultipartFile>();
        var content = new AtomicReference<byte[]>();
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            received.set(files.getFirst());
                            content.set(contentOf(files.getFirst()));
                            return new ImportResult();
                        });

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        awaitFinished(jobId);
        assertThat(received.get()).isInstanceOf(SpooledMultipartFile.class);
        assertThat(content.get()).isEqualTo(SCHEMA.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void startImport_dropsTheSpooledUploadOnceTheJobIsDone() throws Exception {
        var received = new AtomicReference<MultipartFile>();
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            received.set(files.getFirst());
                            return new ImportResult();
                        });

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        awaitFinished(jobId);
        assertThatThrownBy(() -> received.get().getInputStream())
                .isInstanceOf(NoSuchFileException.class);
    }

    /** The service under test, wired with the real export reader and a stubbed graph import. */
    private static ImportJobService jobService(ImportGraphsUseCase importGraphs) {
        return new ImportJobService(
                importGraphs,
                xmiImportService(),
                (workspaceName, archive, listener) -> {
                    throw new UnsupportedOperationException();
                },
                new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig())));
    }

    /** The service under test, wired with a stubbed workspace import. */
    private ImportJobService workspaceJobService(ImportWorkspaceUseCase importWorkspace) {
        return new ImportJobService(
                realImportService(),
                xmiImportService(),
                importWorkspace,
                new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig())));
    }

    private static ImportXmiService xmiImportService() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        return new ImportXmiService(database, new XmiDiagramStore());
    }

    /** Reads an uploaded file while the import still owns it. */
    private static byte[] contentOf(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Test
    void startImport_whileAnotherImportOfTheSameSessionRuns_isRejected() throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service = jobService(blockingImportService(running, release));

        service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        assertThat(running.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(
                        () -> service.startImport(DATASET, List.of(graphFile("second.ttl")), null))
                .isInstanceOf(ResourceConflictException.class);

        release.countDown();
    }

    @Test
    void startImport_racingStartsOfTheSameSession_letOnlyOneThrough() throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service = jobService(blockingImportService(running, release));
        var start = new CountDownLatch(1);
        var accepted = new AtomicInteger();

        var threads = new ArrayList<Thread>();
        for (var i = 0; i < 8; i++) {
            var thread =
                    new Thread(
                            () -> {
                                SessionContext.setSessionId("session-a");
                                try {
                                    start.await();
                                    service.startImport(
                                            DATASET, List.of(graphFile("first.ttl")), null);
                                    accepted.incrementAndGet();
                                } catch (ResourceConflictException expected) {
                                    // The guard turned this start away, which is the point.
                                } catch (InterruptedException exception) {
                                    Thread.currentThread().interrupt();
                                } finally {
                                    SessionContext.clear();
                                }
                            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (var thread : threads) {
            thread.join(TIMEOUT.toMillis());
        }

        // Two imports of one session would write into the same store with reservations neither of
        // them knows about, so the guard has to hold even when the starts arrive together.
        assertThat(accepted.get()).isEqualTo(1);
        release.countDown();
    }

    @Test
    void startImport_whileACancelledImportIsStillOnAFile_isRejectedUntilItStopped()
            throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            listener.planned(List.of(new PlannedImport(0, "first.ttl", 1)));
                            listener.started(0);
                            running.countDown();
                            awaitLatch(release);
                            listener.finished(0, Outcome.IMPORTED, "first");
                            return new ImportResult();
                        });
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        assertThat(running.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(service.cancel(DATASET, jobId)).isTrue();

        assertThatThrownBy(
                        () -> service.startImport(DATASET, List.of(graphFile("second.ttl")), null))
                .isInstanceOf(ResourceConflictException.class);

        release.countDown();
        awaitFinished(jobId);
        assertThat(service.startImport(DATASET, List.of(graphFile("second.ttl")), null))
                .isNotNull();
    }

    @Test
    void startImport_importDyingOnAnError_settlesTheJobAndFreesTheSession() {
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            throw new StackOverflowError("nesting too deep");
                        });

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.FAILED);
        assertThat(service.startImport(DATASET, List.of(graphFile("second.ttl")), null))
                .isNotNull();
    }

    @Test
    void resolvePrefixConflicts_renameOntoAPrefixNobodyGivesUp_isRejected() {
        service =
                jobService(
                        prefixAskingImportService(
                                new AtomicReference<>(), List.of(COMPARISON, RDFS_COMPARISON)));
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        awaitState(jobId, JobState.AWAITING_PREFIX_RESOLUTION);

        assertThatThrownBy(
                        () ->
                                service.resolvePrefixConflicts(
                                        DATASET,
                                        jobId,
                                        List.of(
                                                new PrefixResolutionDTO(
                                                        "cim:",
                                                        CIM18,
                                                        PrefixResolutionDTO.Action.RENAME,
                                                        "rdfs:"))))
                .isInstanceOf(InvalidPrefixException.class);

        service.cancel(DATASET, jobId);
    }

    @Test
    void startImport_whileAnotherSessionImports_isAllowed() throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service = jobService(blockingImportService(running, release));

        service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        assertThat(running.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        SessionContext.setSessionId("session-b");
        assertThat(service.startImport(DATASET, List.of(graphFile("second.ttl")), null))
                .isNotNull();

        release.countDown();
    }

    @Test
    void startImport_importDiesHalfWay_stillReportsWhatItWrote() {
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            listener.planned(
                                    List.of(
                                            new PlannedImport(0, "first.ttl", 1),
                                            new PlannedImport(1, "second.ttl", 1)));
                            listener.finished(0, Outcome.IMPORTED, "first");
                            throw new IllegalStateException("out of memory");
                        });

        var jobId =
                service.startImport(
                        DATASET, List.of(graphFile("first.ttl"), graphFile("second.ttl")), null);

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.FAILED);
        assertThat(status.errorMessage()).isEqualTo("out of memory");
        // The graph is in the store whether the job survived or not, so the caller has to hear
        // about it; otherwise it stays invisible until the workspace is reloaded by hand.
        assertThat(graphsImported(status).schemaNames()).containsExactly("first");
    }

    @Test
    void startImport_importDiesHalfWay_settlesTheFilesItNeverFinished() {
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            listener.planned(
                                    List.of(
                                            new PlannedImport(0, "first.ttl", 1),
                                            new PlannedImport(1, "second.ttl", 1),
                                            new PlannedImport(2, "third.ttl", 1)));
                            listener.finished(0, Outcome.IMPORTED, "first");
                            listener.started(1);
                            throw new IllegalStateException("out of memory");
                        });

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        var status = awaitFinished(jobId);
        // A file left running keeps the dialog spinning on it and its count short of the end.
        assertThat(status.files())
                .extracting(file -> file.fileName() + ":" + file.state())
                .containsExactly("first.ttl:IMPORTED", "second.ttl:FAILED", "third.ttl:SKIPPED");
        assertThat(graphsImported(status).failedFileNames()).containsExactly("second.ttl");
    }

    @Test
    void getStatus_jobOfAnotherSession_isNotVisible() {
        service = jobService(realImportService());
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        awaitFinished(jobId);

        SessionContext.setSessionId("session-b");

        assertThat(service.getStatus(DATASET, jobId)).isEmpty();
        assertThat(service.cancel(DATASET, jobId)).isFalse();
    }

    @Test
    void getStatus_jobOfAnotherDataset_isNotVisible() {
        service = jobService(realImportService());
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        awaitFinished(jobId);

        assertThat(service.getStatus("other", jobId)).isEmpty();
        assertThat(service.cancel("other", jobId)).isFalse();
    }

    @Test
    void getStatus_unknownJob_isEmpty() {
        service = jobService(realImportService());

        assertThat(service.getStatus(DATASET, UUID.randomUUID())).isEmpty();
    }

    @Test
    void cancel_runningImport_stopsItAndReportsTheJobAsCancelled() {
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            listener.planned(List.of(new PlannedImport(0, "first.ttl", 1)));
                            await().pollInSameThread().atMost(TIMEOUT).until(listener::isCancelled);
                            listener.finished(0, ImportProgressListener.Outcome.SKIPPED, null);
                            return new ImportResult();
                        });
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        await().pollInSameThread()
                .atMost(TIMEOUT)
                .until(() -> !service.getStatus(DATASET, jobId).orElseThrow().files().isEmpty());
        assertThat(service.cancel(DATASET, jobId)).isTrue();

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.CANCELLED);
        assertThat(status.files())
                .singleElement()
                .extracting(file -> file.state())
                .isEqualTo(FileState.SKIPPED);
    }

    @Test
    void startImport_importThrowing_reportsTheJobAsFailed() {
        service =
                jobService(
                        (workspaceName, files, schemaNames, listener) -> {
                            throw new IllegalStateException("import blew up");
                        });

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.FAILED);
        assertThat(status.errorMessage()).isEqualTo("import blew up");
    }

    @Test
    void startImportIntoNewWorkspace_importThrowing_deletesTheWorkspaceBeforeTheJobEnds() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        service =
                jobServiceWith(
                        database,
                        (workspaceName, files, schemaNames, listener) -> {
                            database.createWorkspaceIfAbsent(workspaceName);
                            throw new IllegalStateException("import blew up");
                        });

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET, cancelled -> sourceFiles(graphFile("first.ttl")));

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.FAILED);
        assertThat(database.listDatasets()).doesNotContain(DATASET);
    }

    @Test
    void startImportIntoNewWorkspace_workspaceExistedBefore_keepsIt() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        database.createDataset(DATASET);
        service =
                jobServiceWith(
                        database,
                        (workspaceName, files, schemaNames, listener) -> {
                            throw new IllegalStateException("import blew up");
                        });

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET, cancelled -> sourceFiles(graphFile("first.ttl")));

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.FAILED);
        assertThat(database.listDatasets()).contains(DATASET);
    }

    @Test
    void startImportIntoNewWorkspace_workspaceKeptCallbackThrows_completesAndKeepsTheWorkspace() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        service = jobServiceWith(database, new ImportGraphsService(database));

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET,
                        cancelled ->
                                new ImportIntoNewWorkspaceUseCase.SourceFiles(
                                        List.of(graphFile("first.ttl")),
                                        workspaceName -> {
                                            throw new IllegalStateException("renamed meanwhile");
                                        }));

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.COMPLETED);
        assertThat(database.listDatasets()).contains(DATASET);
    }

    @Test
    void startImportIntoNewWorkspace_workspaceCreatedWhileReading_doesNotCallWorkspaceKept() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        service = jobServiceWith(database, new ImportGraphsService(database));
        var keptCalls = new AtomicInteger();

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET,
                        cancelled -> {
                            database.createDataset(DATASET);
                            return new ImportIntoNewWorkspaceUseCase.SourceFiles(
                                    List.of(graphFile("first.ttl")),
                                    workspaceName -> keptCalls.incrementAndGet());
                        });

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.COMPLETED);
        assertThat(keptCalls).hasValue(0);
    }

    @Test
    void startImportIntoNewWorkspace_sourceRefuses_failsWithItsReasonAndLeavesNoWorkspace() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        service = jobServiceWith(database, new ImportGraphsService(database));

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET,
                        cancelled -> {
                            throw new ResponseStatusException(
                                    HttpStatus.UNPROCESSABLE_CONTENT, "The folder does not exist.");
                        });

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.FAILED);
        assertThat(status.errorMessage()).isEqualTo("The folder does not exist.");
        assertThat(database.listDatasets()).doesNotContain(DATASET);
    }

    @Test
    void startImportIntoNewWorkspace_cancelledWhileReading_endsCancelledWithoutWorkspace() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        service = jobServiceWith(database, new ImportGraphsService(database));
        var reading = new CountDownLatch(1);

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET,
                        cancelled -> {
                            reading.countDown();
                            await().atMost(TIMEOUT).until(cancelled::getAsBoolean);
                            throw new CancellationException();
                        });
        awaitLatch(reading);
        assertThat(service.getStatus(DATASET, jobId).orElseThrow().state())
                .isEqualTo(JobState.READING_SOURCE);
        service.cancel(DATASET, jobId);

        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.CANCELLED);
        assertThat(database.listDatasets()).doesNotContain(DATASET);
    }

    @Test
    void startImportIntoNewWorkspace_cancelledAfterConstraintsWereStored_leavesNoWorkspace() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        var importGraphs = new ImportGraphsService(database);
        var stored = new CountDownLatch(1);
        service =
                jobServiceWith(
                        database,
                        (workspaceName, files, schemaNames, listener) -> {
                            var result =
                                    importGraphs.importGraphs(
                                            workspaceName, files, schemaNames, listener);
                            stored.countDown();
                            await().atMost(TIMEOUT).until(listener::isCancelled);
                            return result;
                        });
        var shacl =
                new MockMultipartFile(
                        "files",
                        "rules.ttl",
                        "text/turtle",
                        "<http://ex/s> a <http://www.w3.org/ns/shacl#NodeShape> ."
                                .getBytes(StandardCharsets.UTF_8));
        var keptCalls = new AtomicInteger();

        var jobId =
                service.startImportIntoNewWorkspace(
                        DATASET,
                        cancelled ->
                                new ImportIntoNewWorkspaceUseCase.SourceFiles(
                                        List.of(shacl),
                                        workspaceName -> keptCalls.incrementAndGet()));
        awaitLatch(stored);
        assertThat(database.listDatasets()).contains(DATASET);
        service.cancel(DATASET, jobId);

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.CANCELLED);
        assertThat(graphsImported(status).constraintsFileNames()).isEmpty();
        assertThat(database.listDatasets()).doesNotContain(DATASET);
        assertThat(keptCalls).hasValue(0);
    }

    private static ImportIntoNewWorkspaceUseCase.SourceFiles sourceFiles(MultipartFile file) {
        return new ImportIntoNewWorkspaceUseCase.SourceFiles(List.of(file), workspaceName -> {});
    }

    private static ImportJobService jobServiceWith(
            InMemoryDatabaseAdapter database, ImportGraphsUseCase importGraphs) {
        return new ImportJobService(
                importGraphs,
                xmiImportService(),
                (workspaceName, archive, listener) -> {
                    throw new UnsupportedOperationException();
                },
                database);
    }

    @Test
    void startImport_contestedPrefixes_waitForADecisionWithoutImportingAnything() {
        var received = new AtomicReference<ResolvedPrefixes>();
        service = jobService(prefixAskingImportService(received));

        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);

        var waiting = awaitState(jobId, JobState.AWAITING_PREFIX_RESOLUTION);
        assertThat(waiting.prefixComparison()).containsExactly(COMPARISON);
        assertThat(waiting.outcome()).isNull();
        assertThat(waiting.files())
                .singleElement()
                .extracting(ImportJobUseCase.ImportFileStatus::state)
                .isEqualTo(FileState.PENDING);

        var decisions =
                List.of(
                        new PrefixResolutionDTO(
                                "cim:", CIM18, PrefixResolutionDTO.Action.RENAME, "cim2:"));
        assertThat(service.resolvePrefixConflicts(DATASET, jobId, decisions)).isTrue();

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(status.prefixComparison()).isEmpty();
        assertThat(applyTo(received.get(), CIM18)).containsExactly(entry("cim2", CIM18));
    }

    @Test
    void resolvePrefixConflicts_invalidNewPrefix_isRejectedAndLeavesTheJobWaiting() {
        service = jobService(prefixAskingImportService(new AtomicReference<>()));
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        awaitState(jobId, JobState.AWAITING_PREFIX_RESOLUTION);

        assertThatThrownBy(
                        () ->
                                service.resolvePrefixConflicts(
                                        DATASET,
                                        jobId,
                                        List.of(
                                                new PrefixResolutionDTO(
                                                        "cim:",
                                                        CIM18,
                                                        PrefixResolutionDTO.Action.RENAME,
                                                        "2cim:"))))
                .isInstanceOf(InvalidPrefixException.class);

        assertThat(service.getStatus(DATASET, jobId).orElseThrow().state())
                .isEqualTo(JobState.AWAITING_PREFIX_RESOLUTION);
        service.cancel(DATASET, jobId);
    }

    @Test
    void resolvePrefixConflicts_importThatIsNotWaiting_isRejected() throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service = jobService(blockingImportService(running, release));
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        assertThat(running.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> service.resolvePrefixConflicts(DATASET, jobId, List.of()))
                .isInstanceOf(ResourceConflictException.class);

        release.countDown();
    }

    @Test
    void resolvePrefixConflicts_unknownJob_isNotFound() {
        service = jobService(realImportService());

        assertThat(service.resolvePrefixConflicts(DATASET, UUID.randomUUID(), List.of())).isFalse();
    }

    @Test
    void cancel_importWaitingForADecision_stopsItWithoutImportingAnything() {
        service = jobService(prefixAskingImportService(new AtomicReference<>()));
        var jobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        awaitState(jobId, JobState.AWAITING_PREFIX_RESOLUTION);

        assertThat(service.cancel(DATASET, jobId)).isTrue();

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.CANCELLED);
        assertThat(graphsImported(status).schemaNames()).isEmpty();
        assertThat(status.files())
                .singleElement()
                .extracting(ImportJobUseCase.ImportFileStatus::state)
                .isEqualTo(FileState.SKIPPED);
    }

    @Test
    void startImport_whileAnotherImportOfTheSessionAwaitsADecision_takesItsPlace() {
        service = jobService(prefixAskingImportService(new AtomicReference<>()));
        var abandonedJobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        awaitState(abandonedJobId, JobState.AWAITING_PREFIX_RESOLUTION);

        var jobId = service.startImport(DATASET, List.of(graphFile("second.ttl")), null);

        assertThat(jobId).isNotEqualTo(abandonedJobId);
        assertThat(awaitFinished(abandonedJobId).state()).isEqualTo(JobState.CANCELLED);
    }

    /** What the job wrote, failing the test when it produced some other kind of outcome. */
    private static GraphsImported graphsImported(ImportJobStatus status) {
        assertThat(status.outcome()).isInstanceOf(GraphsImported.class);
        return (GraphsImported) status.outcome();
    }

    /** What the workspace import wrote, failing the test when it produced some other outcome. */
    private static WorkspaceImported workspaceImported(ImportJobStatus status) {
        assertThat(status.outcome()).isInstanceOf(WorkspaceImported.class);
        return (WorkspaceImported) status.outcome();
    }

    /**
     * Awaitility runs a condition on a thread of its own, which would not see the session of this
     * test, so every wait that looks at the job has to poll on the calling thread.
     */
    private ImportJobUseCase.ImportJobStatus awaitFinished(UUID jobId) {
        await().pollInSameThread()
                .atMost(TIMEOUT)
                .until(
                        () ->
                                service.getStatus(DATASET, jobId)
                                        .filter(status -> isFinished(status.state()))
                                        .isPresent());
        return service.getStatus(DATASET, jobId).orElseThrow();
    }

    private ImportJobUseCase.ImportJobStatus awaitState(UUID jobId, JobState state) {
        await().pollInSameThread()
                .atMost(TIMEOUT)
                .until(
                        () ->
                                service.getStatus(DATASET, jobId)
                                        .filter(status -> status.state() == state)
                                        .isPresent());
        return service.getStatus(DATASET, jobId).orElseThrow();
    }

    private static boolean isFinished(JobState state) {
        return state == JobState.COMPLETED
                || state == JobState.CANCELLED
                || state == JobState.FAILED;
    }

    /** Stands in for an import that found contested prefixes and waits for them to be decided. */
    /** The prefixes a file binding {@code cim:} to the given namespace ends up with. */
    private Map<String, String> applyTo(ResolvedPrefixes resolutions, String iri) {
        var prefixes = new PrefixMappingImpl().setNsPrefixes(Map.of("cim", iri));
        resolutions.applyTo(prefixes);
        return prefixes.getNsPrefixMap();
    }

    private ImportGraphsUseCase prefixAskingImportService(
            AtomicReference<ResolvedPrefixes> received) {
        return prefixAskingImportService(received, List.of(COMPARISON));
    }

    private ImportGraphsUseCase prefixAskingImportService(
            AtomicReference<ResolvedPrefixes> received, List<PrefixComparison> comparison) {
        return (workspaceName, files, schemaNames, listener) -> {
            listener.planned(List.of(new PlannedImport(0, "first.ttl", 1)));
            listener.scanningPrefixes();
            received.set(listener.awaitResolvedPrefixes(comparison));
            var result = new ImportResult();
            if (listener.isCancelled()) {
                listener.finished(0, Outcome.SKIPPED, null);
                return result;
            }
            listener.started(0);
            listener.finished(0, Outcome.IMPORTED, "first");
            result.importedSchemaNames().add("first");
            return result;
        };
    }

    @Test
    void startImportIntoNewWorkspace_archive_protectsTheTargetUntilComparisonEnds() {
        var database = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        var finishImport = new CountDownLatch(1);
        var finishCheck = new CountDownLatch(1);
        ImportWorkspaceUseCase restore =
                (name, archive, listener) -> {
                    database.createDataset(name);
                    awaitLatch(finishImport);
                    return new WorkspaceImportResult(List.of(), List.of(), false);
                };
        service = new ImportJobService(realImportService(), xmiImportService(), restore, database);
        var source =
                new SourceWorkspace(
                        archiveFile("archive"),
                        name -> {
                            awaitLatch(finishCheck);
                            return new SourceReport(List.of(), List.of());
                        });
        var jobId = service.startImportIntoNewWorkspace(DATASET, cancelled -> source);

        try {
            await().pollInSameThread()
                    .atMost(TIMEOUT)
                    .until(() -> database.listDatasets().contains(DATASET));
            assertThatThrownBy(() -> database.renameDataset(DATASET, "other"))
                    .isInstanceOf(ResourceConflictException.class);
            finishImport.countDown();
            awaitState(jobId, JobState.CHECKING_SCHEMAS);
            service.cancel(DATASET, jobId);
            assertThatThrownBy(() -> database.deleteDataset(DATASET))
                    .isInstanceOf(ResourceConflictException.class);
        } finally {
            finishImport.countDown();
            finishCheck.countDown();
        }
        assertThat(awaitFinished(jobId).state()).isEqualTo(JobState.COMPLETED);
        database.renameDataset(DATASET, "other");
        assertThat(database.listDatasets()).containsExactly("other");
    }

    @Test
    void startWorkspaceImport_reportsTheImportedGraphsAndTheNotices() {
        var received = new AtomicReference<String>();
        service =
                workspaceJobService(
                        (workspaceName, archive, listener) -> {
                            received.set(
                                    workspaceName
                                            + ":"
                                            + new String(readAll(archive), StandardCharsets.UTF_8));
                            listener.planned(
                                    List.of(new PlannedImport(0, "http://example.org/core", -1)));
                            listener.started(0);
                            listener.finished(0, Outcome.IMPORTED, "http://example.org/core");
                            return new WorkspaceImportResult(
                                    List.of("http://example.org/core"),
                                    List.of("Written by a newer version."),
                                    false);
                        });

        var jobId = service.startWorkspaceImport(DATASET, archiveFile("the archive"));

        var status = awaitFinished(jobId);
        assertThat(received.get()).isEqualTo(DATASET + ":the archive");
        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(status.files())
                .extracting(file -> file.fileName() + ":" + file.state())
                .containsExactly("http://example.org/core:IMPORTED");
        assertThat(workspaceImported(status).schemaNames())
                .containsExactly("http://example.org/core");
        assertThat(workspaceImported(status).notices())
                .containsExactly("Written by a newer version.");
        assertThat(status.problems()).isEmpty();
    }

    @Test
    void startWorkspaceImport_cancelledTooLateToStopIt_isCompleted() {
        service =
                workspaceJobService(
                        (workspaceName, archive, listener) -> {
                            ((ImportJob) listener).requestCancel();
                            return new WorkspaceImportResult(
                                    List.of("http://example.org/core"), List.of(), false);
                        });

        var status = awaitFinished(service.startWorkspaceImport(DATASET, archiveFile("archive")));

        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(workspaceImported(status).schemaNames())
                .containsExactly("http://example.org/core");
    }

    @Test
    void startWorkspaceImport_invalidArchive_failsListingEveryProblem() {
        service =
                workspaceJobService(
                        (workspaceName, archive, listener) -> {
                            throw new InvalidWorkspaceArchiveException(
                                    List.of("manifest.json: first", "colors.json: second"));
                        });

        var status = awaitFinished(service.startWorkspaceImport(DATASET, archiveFile("broken")));

        assertThat(status.state()).isEqualTo(JobState.FAILED);
        assertThat(status.errorMessage()).isEqualTo("The workspace file cannot be imported.");
        assertThat(status.problems())
                .containsExactly("manifest.json: first", "colors.json: second");
        assertThat(workspaceImported(status).schemaNames()).isEmpty();
    }

    @Test
    void startWorkspaceImport_takesTheSessionsOnlyImportSlot() throws Exception {
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service =
                workspaceJobService(
                        (workspaceName, archive, listener) -> {
                            running.countDown();
                            await().atMost(TIMEOUT).until(() -> release.getCount() == 0);
                            return new WorkspaceImportResult(List.of(), List.of(), false);
                        });
        var jobId = service.startWorkspaceImport(DATASET, archiveFile("archive"));
        assertThat(running.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

        assertThatThrownBy(
                        () -> service.startImport(DATASET, List.of(graphFile("first.ttl")), null))
                .isInstanceOf(ResourceConflictException.class);

        release.countDown();
        awaitFinished(jobId);
    }

    private static byte[] readAll(InputStream archive) {
        try {
            return archive.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static MultipartFile archiveFile(String content) {
        return new MockMultipartFile(
                "file", "ws.rdfa", "application/zip", content.getBytes(StandardCharsets.UTF_8));
    }

    private ImportGraphsUseCase realImportService() {
        return new ImportGraphsService(
                new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig())));
    }

    private ImportGraphsUseCase blockingImportService(
            CountDownLatch running, CountDownLatch release) {
        return (workspaceName, files, schemaNames, listener) -> {
            running.countDown();
            awaitLatch(release);
            return new ImportResult();
        };
    }

    private void awaitLatch(CountDownLatch latch) {
        try {
            latch.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    // -------------------------------------------------------------------------
    // Reading exports and choosing from them
    // -------------------------------------------------------------------------

    @Test
    void startXmiScan_reportsThePackagesTheExportHolds() {
        service = jobService(realImportService());

        var jobId = service.startXmiScan(DATASET, List.of(export()));

        var status = awaitFinished(jobId);
        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(((ImportOutcome.PackagesScanned) status.outcome()).packages())
                .extracting(ImportXmiUseCase.ScannedPackage::name)
                .contains("Topology", "TopologyCore", "ExampleStandard");
    }

    @Test
    void startPackageImport_buildsTheChosenPackageFromTheExportTheReadKept() {
        // The whole point of keeping it: a 100 MB export is not uploaded twice.
        service = jobService(realImportService());
        var readJobId = service.startXmiScan(DATASET, List.of(export()));
        awaitFinished(readJobId);

        var importJobId =
                service.startPackageImport(DATASET, readJobId, List.of(topology()), List.of());

        assertThat(importJobId).isPresent();
        var status = awaitFinished(importJobId.orElseThrow());
        assertThat(status.state()).isEqualTo(JobState.COMPLETED);
        assertThat(graphsImported(status).schemaNames()).containsExactly("Topology");
    }

    @Test
    void startPackageImport_reportsTheProgressPerPackageRatherThanPerExport() {
        service = jobService(realImportService());
        var readJobId = service.startXmiScan(DATASET, List.of(export()));
        awaitFinished(readJobId);

        var importJobId =
                service.startPackageImport(DATASET, readJobId, List.of(topology()), List.of());

        assertThat(awaitFinished(importJobId.orElseThrow()).files())
                .extracting(file -> file.fileName() + ":" + file.state())
                .containsExactly("Topology:IMPORTED", "Diagrams:IMPORTED");
    }

    @Test
    void startPackageImport_aSecondTimeIsRejected() {
        // The exports went with the first one, and a read that kept nothing cannot be chosen from
        // again without saying so.
        service = jobService(realImportService());
        var readJobId = service.startXmiScan(DATASET, List.of(export()));
        awaitFinished(readJobId);
        awaitFinished(
                service.startPackageImport(DATASET, readJobId, List.of(topology()), List.of())
                        .orElseThrow());

        assertThatThrownBy(
                        () ->
                                service.startPackageImport(
                                        DATASET, readJobId, List.of(topology()), List.of()))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void startPackageImport_refusedWhileAnotherImportRuns_leavesTheReadItsExports()
            throws Exception {
        // The read gives its exports up before the second job claims the session. Refused there,
        // they have to go back: otherwise they are spooled with nobody left to delete them, and
        // the read the user is standing on cannot be built from at all.
        var running = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        service = jobService(blockingImportService(running, release));
        var readJobId = service.startXmiScan(DATASET, List.of(export()));
        awaitFinished(readJobId);
        var blockingJobId = service.startImport(DATASET, List.of(graphFile("first.ttl")), null);
        assertThat(running.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(
                        () ->
                                service.startPackageImport(
                                        DATASET, readJobId, List.of(topology()), List.of()))
                .isInstanceOf(ResourceConflictException.class);

        release.countDown();
        awaitFinished(blockingJobId);
        var importJobId =
                service.startPackageImport(DATASET, readJobId, List.of(topology()), List.of());
        assertThat(importJobId).isPresent();
        assertThat(awaitFinished(importJobId.orElseThrow()).state()).isEqualTo(JobState.COMPLETED);
    }

    @Test
    void cancel_readThatIsThroughAlready_letsGoOfTheExportsItKept() {
        // Closing the dialog on the package choice cancels the read, which has long finished. The
        // request has to free the export all the same: nothing else reclaims it until the job
        // expires, and an export is a hundred megabytes.
        service = jobService(realImportService());
        var readJobId = service.startXmiScan(DATASET, List.of(export()));
        awaitFinished(readJobId);

        assertThat(service.cancel(DATASET, readJobId)).isTrue();

        assertThatThrownBy(
                        () ->
                                service.startPackageImport(
                                        DATASET, readJobId, List.of(topology()), List.of()))
                .isInstanceOf(ResourceConflictException.class);
    }

    @Test
    void startPackageImport_forAJobTheSessionDoesNotHave_isEmpty() {
        service = jobService(realImportService());

        assertThat(
                        service.startPackageImport(
                                DATASET, UUID.randomUUID(), List.of(topology()), List.of()))
                .isEmpty();
    }

    private static SelectedPackageDTO topology() {
        return new SelectedPackageDTO(
                0,
                "EAPK_TOPOLOGY",
                "Topology",
                null,
                null,
                null,
                "http://example.com/ns/Extension#");
    }

    @Test
    void startXmiScan_marksThePackagesThatDeclareAProfile() {
        // DomainProfile is not among them although it is named like one: its metadata class
        // states a baseUML and a date, and neither is a uri.
        service = jobService(realImportService());

        var jobId = service.startXmiScan(DATASET, List.of(export()));

        var status = awaitFinished(jobId);
        assertThat(((ImportOutcome.PackagesScanned) status.outcome()).packages())
                .filteredOn(ImportXmiUseCase.ScannedPackage::profile)
                .extracting(ImportXmiUseCase.ScannedPackage::name)
                .containsExactlyInAnyOrder("Topology", "Me\u00dfwerte", "CoreEquipment-EU");
    }

    private MultipartFile export() {
        try {
            return new MockMultipartFile(
                    "files",
                    "profiles-export.xml",
                    "text/xml",
                    java.nio.file.Files.readAllBytes(
                            java.nio.file.Path.of(
                                    "src/test/java/org/rdfarchitect/xmi/read/testdata/profiles-export.xml")));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private MultipartFile graphFile(String fileName) {
        return new MockMultipartFile(
                "files", fileName, "text/turtle", SCHEMA.getBytes(StandardCharsets.UTF_8));
    }
}
