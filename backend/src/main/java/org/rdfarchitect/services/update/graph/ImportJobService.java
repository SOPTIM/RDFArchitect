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

import jakarta.annotation.PreDestroy;

import lombok.RequiredArgsConstructor;

import org.apache.jena.irix.IRIException;
import org.apache.jena.irix.IRIx;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.context.UserSettings;
import org.rdfarchitect.context.UserSettingsContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.SchemaNames;
import org.rdfarchitect.exception.database.DataAccessException;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.graph.InvalidNamespaceException;
import org.rdfarchitect.exception.graph.InvalidSelectionException;
import org.rdfarchitect.services.archive.importing.ImportWorkspaceUseCase;
import org.rdfarchitect.services.archive.importing.InvalidWorkspaceArchiveException;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.FileSource;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.ImportSource;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceFiles;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceWorkspace;
import org.rdfarchitect.services.update.graph.ImportOutcome.GraphsImported;
import org.rdfarchitect.services.update.graph.ImportOutcome.PackagesScanned;
import org.rdfarchitect.services.update.graph.ImportOutcome.WorkspaceImported;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

@Service
@RequiredArgsConstructor
public class ImportJobService implements ImportJobUseCase, ImportIntoNewWorkspaceUseCase {

    private static final Logger logger = LoggerFactory.getLogger(ImportJobService.class);

    /** How long a finished job stays readable after the last time anyone looked at it. */
    private static final Duration RETENTION = Duration.ofMinutes(10);

    /**
     * How long a job waiting for prefix decisions may go unpolled before it is taken as abandoned.
     * The dialog polls several times a second.
     */
    private static final Duration ABANDONED_AFTER = Duration.ofSeconds(60);

    private final ImportGraphsUseCase importGraphsUseCase;
    private final ImportXmiUseCase importXmiUseCase;
    private final ImportWorkspaceUseCase importWorkspaceUseCase;
    private final DatabasePort databasePort;
    private final Map<UUID, ImportJob> jobs = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    public UUID startImport(
            String workspaceName, List<MultipartFile> files, List<String> schemaNames) {
        return start(
                workspaceName,
                files,
                true,
                ImportKind.GRAPH_IMPORT,
                (job, owned) -> importGraphs(job, owned, schemaNames));
    }

    @Override
    public UUID startImportIntoNewWorkspace(String workspaceName, FileSource source) {
        return start(
                workspaceName,
                List.of(),
                false,
                ImportKind.GRAPH_IMPORT,
                (job, noUpload) -> importIntoNewWorkspace(job, source));
    }

    @Override
    public UUID startWorkspaceImport(String workspaceName, MultipartFile archive) {
        return start(
                workspaceName,
                List.of(archive),
                true,
                ImportKind.WORKSPACE_IMPORT,
                (job, owned) -> importWorkspace(job, owned.getFirst(), null));
    }

    @Override
    public UUID startXmiScan(String workspaceName, List<MultipartFile> files) {
        var jobId = start(workspaceName, files, true, ImportKind.EXPORT_SCAN, this::readExports);
        // Only the newest read of a session is chosen from, so the exports an earlier one kept are
        // of no more use.
        var sessionId = SessionContext.getSessionId();
        jobs.values().stream()
                .filter(job -> job.getSessionId().equals(sessionId) && !job.getId().equals(jobId))
                .forEach(job -> SpooledMultipartFile.discard(job.takeRetainedFiles()));
        return jobId;
    }

    @Override
    public Optional<UUID> startPackageImport(
            String workspaceName,
            UUID readJobId,
            List<SelectedPackageDTO> selection,
            List<String> diagramIds) {
        dropExpiredJobs();
        var readJob = findJob(workspaceName, readJobId).orElse(null);
        if (readJob == null) {
            return Optional.empty();
        }
        // Before the exports are taken over, so that a refused choice leaves the read to try again.
        // Not List.contains: an immutable list refuses to be asked about null.
        if (selection.stream().anyMatch(Objects::isNull)
                || diagramIds.stream().anyMatch(Objects::isNull)) {
            throw InvalidSelectionException.emptyEntry();
        }
        selection.forEach(
                selected -> {
                    assertUsableNamespace(selected.modelNamespace());
                    assertUsableNamespace(selected.extensionNamespace());
                    assertUsableSchemaName(selected.schemaName());
                });
        if (!readJob.isFinished()) {
            throw new ResourceConflictException("The read has not finished yet.");
        }
        var exports = readJob.takeRetainedFiles();
        if (exports.isEmpty()) {
            throw new ResourceConflictException(
                    "The exports this read was made from are gone. Upload them again.");
        }
        var handedOver = false;
        try {
            var importJobId =
                    start(
                            workspaceName,
                            exports,
                            false,
                            ImportKind.PACKAGE_IMPORT,
                            (job, owned) -> importPackages(job, owned, selection, diagramIds));
            handedOver = true;
            return Optional.of(importJobId);
        } finally {
            if (!handedOver) {
                // Starting refuses while the session has another import running. The read has
                // given its exports up by then, so hand them back: otherwise they stay spooled
                // with nobody left to delete them and the read cannot be built from again.
                readJob.retain(exports);
            }
        }
    }

    /**
     * @param takeOverUpload whether the files are an upload the job has to copy before the request
     *     that carried them is answered. They are already the job's own when they come from a job
     *     that kept them
     * @param work what the job does once it is running
     */
    private UUID start(
            String workspaceName,
            List<MultipartFile> files,
            boolean takeOverUpload,
            ImportKind kind,
            BiFunction<ImportJob, List<MultipartFile>, ImportOutcome> work) {
        dropExpiredJobs();

        var sessionId = SessionContext.getSessionId();
        cancelJobs(
                job -> job.getSessionId().equals(sessionId) && job.isAwaitingPrefixResolution(),
                "superseded by a new import of the same session");

        var job = new ImportJob(UUID.randomUUID(), sessionId, workspaceName, kind, Instant.now());
        // Claiming the session and registering the job has to be one step, otherwise two parallel
        // starts both pass the guard and import into the same store with their own reservations.
        synchronized (jobs) {
            if (hasRunningJob(sessionId)) {
                throw new ResourceConflictException(
                        "An import is already running for this session.");
            }
            jobs.put(job.getId(), job);
        }

        var userSettings = UserSettingsContext.get();
        // The servlet container deletes the temporary files of the request once its response is
        // sent, so the job has to take over the uploaded content before that happens.
        var ownedFiles = takeOverUpload ? takeOver(job, files) : files;
        var started = false;
        try {
            executor.execute(() -> runJob(job, ownedFiles, userSettings, work));
            started = true;
        } finally {
            if (!started) {
                // Handing the files to the executor went wrong, so the job never ran and must
                // neither keep blocking the session nor leave its spooled files behind.
                jobs.remove(job.getId());
                SpooledMultipartFile.discard(ownedFiles);
            }
        }

        return job.getId();
    }

    @Override
    public Optional<ImportJobStatus> getStatus(String workspaceName, UUID jobId) {
        dropExpiredJobs();
        return findJob(workspaceName, jobId)
                .map(
                        job -> {
                            job.markPolled(Instant.now());
                            return job.status();
                        });
    }

    @Override
    public boolean resolvePrefixConflicts(
            String workspaceName, UUID jobId, List<PrefixResolutionDTO> resolutions) {
        var job = findJob(workspaceName, jobId).orElse(null);
        if (job == null) {
            return false;
        }
        var folded = ResolvedPrefixes.of(job.pendingPrefixComparison(), resolutions);
        if (!job.applyResolvedPrefixes(folded)) {
            throw new ResourceConflictException(
                    "The import is not waiting for namespace prefix decisions.");
        }
        logger.info(
                "Import job {} continues with {} namespace prefix decision(s).",
                jobId,
                resolutions.size());
        return true;
    }

    @Override
    public boolean cancel(String workspaceName, UUID jobId) {
        var job = findJob(workspaceName, jobId);
        job.ifPresent(
                cancelledJob -> {
                    cancelledJob.requestCancel();
                    // A job that has already finished never notices the request, so the exports a
                    // read keeps for the import that follows it would stay spooled until the job
                    // expires — and an export is a hundred megabytes.
                    SpooledMultipartFile.discard(cancelledJob.takeRetainedFiles());
                    logger.info("Cancellation requested for import job {}.", cancelledJob.getId());
                });
        return job.isPresent();
    }

    /**
     * Runs a job on its own thread. Every throwable ends the job: one left unfinished is never
     * reaped and holds the session's only import slot for as long as the session lives.
     */
    private void runJob(
            ImportJob job,
            List<MultipartFile> files,
            UserSettings userSettings,
            BiFunction<ImportJob, List<MultipartFile>, ImportOutcome> work) {
        // Both contexts live in thread locals that the request thread filled in, and the database
        // is looked up per session, so they have to be re-established on this thread.
        SessionContext.setSessionId(job.getSessionId());
        UserSettingsContext.set(userSettings);
        var keepFiles = false;
        try {
            var outcome = work.apply(job, files);
            // A read is only half of an import: the exports have to survive it, or choosing a
            // profile from them would mean uploading them a second time.
            keepFiles =
                    outcome instanceof PackagesScanned scanned
                            && !scanned.packages().isEmpty()
                            && !job.isCancelled();
            if (keepFiles) {
                job.retain(files);
            }
            job.complete(outcome);
            logger.info("Import job {} finished: {}.", job.getId(), describe(outcome));
        } catch (InvalidWorkspaceArchiveException e) {
            logger.info(
                    "Import job {} rejected the workspace file: {}", job.getId(), e.getProblems());
            job.reject(e.getProblems());
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().is4xxClientError()) {
                logger.info(
                        "Import job {} could not read its files: {}", job.getId(), e.getReason());
                job.fail(e.getReason());
            } else {
                logger.error("Import job {} failed.", job.getId(), e);
                job.fail(e.getMessage());
            }
        } catch (Throwable throwable) {
            logger.error("Import job {} failed.", job.getId(), throwable);
            job.fail(throwable.getMessage());
            if (throwable instanceof Error error) {
                throw error;
            }
        } finally {
            if (!keepFiles) {
                SpooledMultipartFile.discard(files);
            }
            SessionContext.clear();
            UserSettingsContext.clear();
        }
    }

    /**
     * Reads the uploaded exports and reports what they hold. Nothing is stored, because which of
     * the packages become schemas is a decision that has not been made at this point.
     */
    private PackagesScanned readExports(ImportJob job, List<MultipartFile> files) {
        return importXmiUseCase.scanPackages(files, job);
    }

    private GraphsImported importGraphs(
            ImportJob job, List<MultipartFile> files, List<String> schemaNames) {
        var result =
                importGraphsUseCase.importGraphs(job.getWorkspaceName(), files, schemaNames, job);
        return new GraphsImported(
                result.importedSchemaNames(),
                result.importedConstraintsFileNames(),
                result.failedFileNames(),
                result.warnings());
    }

    private ImportOutcome importIntoNewWorkspace(ImportJob job, FileSource source) {
        job.readingSource();
        ImportSource read;
        try {
            read = source.read(job::isCancelled);
        } catch (CancellationException _) {
            return new GraphsImported(List.of(), List.of(), List.of());
        }
        if (job.isCancelled()) {
            return new GraphsImported(List.of(), List.of(), List.of());
        }
        return switch (read) {
            case SourceWorkspace workspace -> {
                job.sourceRead(ImportKind.WORKSPACE_IMPORT);
                yield importWorkspace(job, workspace.archive(), workspace.onWorkspaceKept());
            }
            case SourceFiles files -> {
                job.sourceRead(ImportKind.GRAPH_IMPORT);
                yield importGraphsIntoNewWorkspace(job, files);
            }
        };
    }

    /** Logs a failing callback instead of failing the job, since the files are already stored. */
    private static void keepWorkspace(SourceFiles read, String workspaceName) {
        try {
            read.onWorkspaceKept().accept(workspaceName);
        } catch (RuntimeException e) {
            logger.warn("Could not finish the new workspace {}", workspaceName, e);
        }
    }

    private GraphsImported importGraphsIntoNewWorkspace(ImportJob job, SourceFiles read) {
        var workspaceName = job.getWorkspaceName();
        var existedBefore = databasePort.listDatasets().contains(workspaceName);
        var kept = false;
        try {
            var outcome = importGraphs(job, read.files(), null);
            kept = !job.isCancelled() && !outcome.storedNothing();
            if (kept && !existedBefore) {
                keepWorkspace(read, workspaceName);
            }
            return kept
                    ? outcome
                    : new GraphsImported(List.of(), outcome.failedFileNames(), outcome.warnings());
        } finally {
            if (!kept && !existedBefore) {
                deleteWorkspaceIfPresent(workspaceName);
            }
        }
    }

    private void deleteWorkspaceIfPresent(String workspaceName) {
        try {
            if (!databasePort.listDatasets().contains(workspaceName)) {
                return;
            }
            databasePort.deleteDataset(workspaceName);
            logger.info(
                    "Deleted the workspace \"{}\" of an import that kept nothing.", workspaceName);
        } catch (RuntimeException exception) {
            logger.warn(
                    "Unable to delete the workspace \"{}\": {}",
                    workspaceName,
                    exception.getMessage());
        }
    }

    /** Builds the chosen packages out of the exports the read that found them kept. */
    private GraphsImported importPackages(
            ImportJob job,
            List<MultipartFile> files,
            List<SelectedPackageDTO> selection,
            List<String> diagramIds) {
        var result =
                importXmiUseCase.importPackages(
                        job.getWorkspaceName(), files, selection, diagramIds, job);
        return new GraphsImported(
                result.importedSchemaNames(), result.failedFileNames(), result.warnings());
    }

    private WorkspaceImported importWorkspace(
            ImportJob job, MultipartFile archive, Function<String, SourceReport> verifySource) {
        var name = job.getWorkspaceName();
        SessionContext.startWorkspaceImport(name);
        try (var content = archive.getInputStream()) {
            var result = importWorkspaceUseCase.importWorkspace(name, content, job);
            var notices = new ArrayList<>(result.notices());
            List<String> info = List.of();
            if (!result.cancelled() && verifySource != null) {
                job.checkingSchemas();
                try {
                    var report = verifySource.apply(name);
                    notices.addAll(report.warnings());
                    info = List.copyOf(report.info());
                } catch (RuntimeException e) {
                    logger.warn("Could not finish the new workspace {}", name, e);
                    notices.add("The workspace opened, but its source could not be verified.");
                }
            }
            return new WorkspaceImported(
                    result.importedSchemaNames(), List.copyOf(notices), info, result.cancelled());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            SessionContext.endWorkspaceImport(name);
        }
    }

    /**
     * How a finished job reads in the log. The switch is exhaustive without a default, so a new
     * kind of outcome cannot be added without being accounted for here.
     */
    private static String describe(ImportOutcome outcome) {
        return switch (outcome) {
            case PackagesScanned read -> read.packages().size() + " package(s) found";
            case GraphsImported imported ->
                    "%d graph(s) and %d constraints file(s) imported, %d file(s) failed"
                            .formatted(
                                    imported.schemaNames().size(),
                                    imported.constraintsFileNames().size(),
                                    imported.failedFileNames().size());
            case WorkspaceImported imported ->
                    imported.schemaNames().size() + " graph(s) imported from a workspace file";
        };
    }

    private boolean hasRunningJob(String sessionId) {
        return jobs.values().stream()
                .anyMatch(
                        job -> job.getSessionId().equals(sessionId) && job.blocksFurtherImports());
    }

    /**
     * A job is only reachable through the session that started it and the dataset it imports into.
     */
    private Optional<ImportJob> findJob(String workspaceName, UUID jobId) {
        var job = jobs.get(jobId);
        if (job == null
                || !job.getSessionId().equals(SessionContext.getSessionId())
                || !job.getWorkspaceName().equals(workspaceName)) {
            return Optional.empty();
        }
        return Optional.of(job);
    }

    /** Takes the upload over, and frees the job's session slot again when that fails. */
    private List<MultipartFile> takeOver(ImportJob job, List<MultipartFile> files) {
        var taken = false;
        try {
            var ownedFiles = copyOf(files);
            taken = true;
            return ownedFiles;
        } finally {
            if (!taken) {
                jobs.remove(job.getId());
            }
        }
    }

    private List<MultipartFile> copyOf(List<MultipartFile> files) {
        var ownedFiles = new ArrayList<MultipartFile>(files.size());
        for (var file : files) {
            try {
                ownedFiles.add(SpooledMultipartFile.copyOf(file));
            } catch (IOException | RuntimeException exception) {
                // Whatever was spooled before the failure has nobody left to delete it.
                SpooledMultipartFile.discard(ownedFiles);
                throw new DataAccessException(
                        "Unable to read the uploaded file " + file.getOriginalFilename() + ".",
                        exception);
            }
        }
        return ownedFiles;
    }

    private void dropExpiredJobs() {
        var now = Instant.now();
        cancelJobs(
                job -> job.isAbandoned(now.minus(ABANDONED_AFTER)),
                "nobody is following the namespace prefix question any more");

        var forgottenBefore = now.minus(RETENTION);
        var expired = jobs.values().iterator();
        while (expired.hasNext()) {
            var job = expired.next();
            if (job.isForgotten(forgottenBefore)) {
                SpooledMultipartFile.discard(job.takeRetainedFiles());
                expired.remove();
            }
        }
    }

    private void cancelJobs(Predicate<ImportJob> shouldCancel, String reason) {
        for (var job : jobs.values()) {
            if (shouldCancel.test(job)) {
                logger.info("Cancelling import job {}: {}.", job.getId(), reason);
                job.requestCancel();
            }
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
        jobs.values().forEach(job -> SpooledMultipartFile.discard(job.takeRetainedFiles()));
    }

    /**
     * Refuses a supplied namespace no resource can be named with. {@code null} or blank leaves the
     * export its own and is fine.
     */
    private static void assertUsableNamespace(String namespace) {
        if (namespace == null || namespace.isBlank()) {
            return;
        }
        var stripped = namespace.strip();
        if (!isNamespace(stripped)) {
            throw InvalidNamespaceException.notUsable(stripped);
        }
    }

    /** Refuses a requested schema name the store would not take, by the rule the store applies. */
    private static void assertUsableSchemaName(String schemaName) {
        if (schemaName != null && !schemaName.isBlank()) {
            SchemaNames.validate(schemaName);
        }
    }

    private static boolean isNamespace(String value) {
        if (value.chars().anyMatch(Character::isWhitespace)
                || !(value.endsWith("#") || value.endsWith("/"))) {
            return false;
        }
        try {
            return IRIx.create(value).isReference();
        } catch (IRIException _) {
            return false;
        }
    }
}
