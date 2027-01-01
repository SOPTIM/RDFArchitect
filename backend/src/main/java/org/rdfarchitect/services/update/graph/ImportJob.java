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

import lombok.Getter;

import org.rdfarchitect.services.update.graph.ImportJobUseCase.FileState;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.ImportFileStatus;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.ImportJobStatus;
import org.rdfarchitect.services.update.graph.ImportJobUseCase.JobState;
import org.rdfarchitect.services.update.graph.ImportOutcome.GraphsImported;
import org.rdfarchitect.services.update.graph.ImportOutcome.PackagesScanned;
import org.rdfarchitect.services.update.graph.ImportOutcome.WorkspaceImported;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The state of one background import. Written by the thread running the import through the {@link
 * GraphImportListener} it implements and read by the requests polling for progress, so every access
 * is synchronized and {@link #status()} hands out an immutable copy.
 *
 * <p>What the job produces is one {@link ImportOutcome}, whichever kind its {@link ImportKind}
 * calls for. The job itself is the same either way: a plan of files, a progress per file, and the
 * rules about sessions, cancelling and being given up on.
 */
class ImportJob implements GraphImportListener {

    @Getter private final UUID id;
    @Getter private final String sessionId;
    @Getter private final String workspaceName;
    private ImportKind kind;

    private JobState state = JobState.RUNNING;
    private final List<FileProgress> files = new ArrayList<>();
    private ImportOutcome outcome;
    private String errorMessage;
    private List<String> problems = List.of();
    private boolean cancelRequested;
    private boolean startedAFile;
    private Instant finishedAt;
    private List<PrefixComparison> prefixComparison = List.of();
    private ResolvedPrefixes resolvedPrefixes;
    private Instant lastPolledAt;
    private List<MultipartFile> retainedFiles = List.of();

    ImportJob(UUID id, String sessionId, String workspaceName, ImportKind kind, Instant startedAt) {
        this.id = id;
        this.sessionId = sessionId;
        this.workspaceName = workspaceName;
        this.kind = kind;
        this.lastPolledAt = startedAt;
    }

    // -------------------------------------------------------------------------
    // GraphImportListener
    // -------------------------------------------------------------------------

    @Override
    public synchronized void planned(List<PlannedImport> plannedImports) {
        files.clear();
        for (var plannedImport : plannedImports) {
            files.add(new FileProgress(plannedImport));
        }
    }

    /** Records that the files to import are being read from their source. */
    synchronized void readingSource() {
        state = JobState.READING_SOURCE;
    }

    /** Records that the files have been read from their source and the import begins. */
    synchronized void sourceRead(ImportKind kind) {
        this.kind = kind;
        state = JobState.RUNNING;
    }

    synchronized void checkingSchemas() {
        state = JobState.CHECKING_SCHEMAS;
    }

    @Override
    public synchronized void scanningPrefixes() {
        state = JobState.SCANNING_PREFIXES;
    }

    @Override
    public synchronized ResolvedPrefixes awaitResolvedPrefixes(List<PrefixComparison> comparison) {
        if (comparison.isEmpty()) {
            return ResolvedPrefixes.none();
        }
        prefixComparison = List.copyOf(comparison);
        state = JobState.AWAITING_PREFIX_RESOLUTION;
        while (resolvedPrefixes == null && !cancelRequested) {
            try {
                wait();
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                cancelRequested = true;
            }
        }
        prefixComparison = List.of();
        state = JobState.RUNNING;
        return cancelRequested ? ResolvedPrefixes.none() : resolvedPrefixes;
    }

    @Override
    public synchronized void started(int index) {
        state = JobState.RUNNING;
        startedAFile = true;
        fileAt(index).state = FileState.RUNNING;
    }

    @Override
    public synchronized void progressed(int index, long done, long total) {
        var file = fileAt(index);
        file.done = done;
        file.total = total;
    }

    @Override
    public synchronized void finished(int index, Outcome outcome, String schemaName) {
        var file = fileAt(index);
        file.state =
                switch (outcome) {
                    case IMPORTED -> FileState.IMPORTED;
                    case SCANNED -> FileState.SCANNED;
                    case FAILED -> FileState.FAILED;
                    case SKIPPED -> FileState.SKIPPED;
                };
        file.schemaName = schemaName;
        file.reason = null;
    }

    @Override
    public synchronized void storedAsConstraintsFile(int index, String constraintsFileName) {
        fileAt(index).constraintsFileName = constraintsFileName;
    }

    @Override
    public synchronized void failed(int index, String reason) {
        finished(index, Outcome.FAILED, null);
        fileAt(index).reason = reason;
    }

    @Override
    public synchronized boolean isCancelled() {
        return cancelRequested;
    }

    // -------------------------------------------------------------------------
    // Job lifecycle
    // -------------------------------------------------------------------------

    /** Asks the job to stop, and wakes it if it is waiting on a prefix decision to do so. */
    synchronized void requestCancel() {
        cancelRequested = true;
        notifyAll();
    }

    /**
     * Whether an import of the same session would have to wait for this one. A cancellation only
     * takes effect between files, so a job that has begun on one may still be writing; one that
     * never got that far writes nothing from here on.
     */
    synchronized boolean blocksFurtherImports() {
        return finishedAt == null && (!cancelRequested || startedAFile);
    }

    /**
     * Hands over the decisions the import is waiting for.
     *
     * @return {@code false} if the job is not waiting for any
     */
    synchronized boolean applyResolvedPrefixes(ResolvedPrefixes resolved) {
        if (state != JobState.AWAITING_PREFIX_RESOLUTION) {
            return false;
        }
        resolvedPrefixes = resolved;
        notifyAll();
        return true;
    }

    /**
     * Keeps the uploaded files once the job is through with them, so that a job started from this
     * one works on the same bytes instead of asking for them again. They belong to the job until
     * someone takes them over or it expires.
     */
    synchronized void retain(List<MultipartFile> files) {
        retainedFiles = List.copyOf(files);
    }

    /**
     * Hands the retained files over, leaving the job with none. Whoever takes them is responsible
     * for discarding them, and a second caller gets nothing: one import per read.
     */
    synchronized List<MultipartFile> takeRetainedFiles() {
        var taken = retainedFiles;
        retainedFiles = List.of();
        return taken;
    }

    /** Records that someone is still following this job; see {@link #isAbandoned(Instant)}. */
    synchronized void markPolled(Instant polledAt) {
        lastPolledAt = polledAt;
    }

    /**
     * Whether the job has finished and nobody has looked at it since {@code lastInterestBefore}.
     *
     * <p>Counted from the last poll rather than from the end of the job, because what a finished
     * job is kept for is being read — and what it holds can be substantial: a read keeps the
     * exports it was made from, and an export is a hundred megabytes. A dialog that is still open
     * says so with every poll; one that was closed stops saying it.
     */
    synchronized boolean isForgotten(Instant lastInterestBefore) {
        return finishedAt != null && lastPolledAt.isBefore(lastInterestBefore);
    }

    /**
     * Whether the job waits for decisions that nobody is going to make any more, because the caller
     * stopped following it. Such a job would otherwise hold its files and its session for good.
     */
    synchronized boolean isAbandoned(Instant abandonedBefore) {
        return isAwaitingPrefixResolution() && lastPolledAt.isBefore(abandonedBefore);
    }

    synchronized boolean isFinished() {
        return finishedAt != null;
    }

    /** Whether the job is waiting for decisions, and has therefore imported nothing so far. */
    synchronized boolean isAwaitingPrefixResolution() {
        return state == JobState.AWAITING_PREFIX_RESOLUTION;
    }

    /** The comparison the job wants decided, or empty when it is waiting for none. */
    synchronized List<PrefixComparison> pendingPrefixComparison() {
        return prefixComparison;
    }

    /**
     * Ends the job with what it produced. A workspace import keeps everything or nothing, so a
     * cancellation that came too late to stop it leaves a completed import.
     */
    synchronized void complete(ImportOutcome producedOutcome) {
        outcome = producedOutcome;
        var stopped =
                producedOutcome instanceof WorkspaceImported imported
                        ? imported.cancelled()
                        : cancelRequested;
        state = stopped ? JobState.CANCELLED : JobState.COMPLETED;
        finishedAt = Instant.now();
    }

    synchronized void reject(List<String> problems) {
        this.problems = List.copyOf(problems);
        fail("The workspace file cannot be imported.");
    }

    synchronized void fail(String message) {
        // The import stopped where it stood: the file it was on never finished and the ones behind
        // it never started. Left as they are, the dialog keeps spinning on a file that is gone and
        // its file count never reaches the end.
        for (var file : files) {
            if (file.state == FileState.RUNNING) {
                file.state = FileState.FAILED;
            } else if (file.state == FileState.PENDING) {
                file.state = FileState.SKIPPED;
            } else if (storesAtTheEnd() && file.state == FileState.IMPORTED) {
                // Built, not stored: a package or workspace import stores everything in one
                // transaction at the end, so a job that fails has stored nothing.
                file.state = FileState.FAILED;
                file.schemaName = null;
            }
        }
        // The outcome died with the exception, but every file that made it through reported how it
        // ended, so what a graph import did manage to do is still recoverable from the progress. A
        // package import, a workspace import or a scan recovers nothing, having stored nothing.
        outcome =
                switch (kind) {
                    case GRAPH_IMPORT ->
                            new GraphsImported(
                                    fileNamesWhere(
                                            file ->
                                                    file.state == FileState.IMPORTED
                                                            && file.schemaName != null,
                                            file -> file.schemaName),
                                    fileNamesWhere(
                                            file -> file.constraintsFileName != null,
                                            file -> file.constraintsFileName),
                                    fileNamesWhere(
                                            file -> file.state == FileState.FAILED,
                                            file -> file.plannedImport.fileName()),
                                    List.of());
                    case PACKAGE_IMPORT ->
                            new GraphsImported(
                                    fileNamesWhere(
                                            file ->
                                                    file.state == FileState.IMPORTED
                                                            && file.schemaName != null,
                                            file -> file.schemaName),
                                    fileNamesWhere(
                                            file -> file.state == FileState.FAILED,
                                            file -> file.plannedImport.fileName()),
                                    List.of());
                    case EXPORT_SCAN -> PackagesScanned.nothing();
                    case WORKSPACE_IMPORT -> WorkspaceImported.nothing();
                };
        errorMessage = message;
        state = JobState.FAILED;
        finishedAt = Instant.now();
    }

    synchronized ImportJobStatus status() {
        return new ImportJobStatus(
                id,
                workspaceName,
                state,
                files.stream().map(FileProgress::toStatus).toList(),
                prefixComparison,
                outcome,
                errorMessage,
                problems);
    }

    private boolean storesAtTheEnd() {
        return kind == ImportKind.PACKAGE_IMPORT || kind == ImportKind.WORKSPACE_IMPORT;
    }

    private List<String> fileNamesWhere(
            Predicate<FileProgress> matches, Function<FileProgress, String> name) {
        return files.stream().filter(matches).map(name).toList();
    }

    private FileProgress fileAt(int index) {
        if (index < 0 || index >= files.size()) {
            throw new IllegalArgumentException("No planned file at index " + index);
        }
        return files.get(index);
    }

    /** Mutable progress of a single file; only touched while holding the job's monitor. */
    private static final class FileProgress {

        private final PlannedImport plannedImport;
        private FileState state = FileState.PENDING;
        private String schemaName;
        private String constraintsFileName;
        private String reason;
        private long done;
        private long total;

        private FileProgress(PlannedImport plannedImport) {
            this.plannedImport = plannedImport;
        }

        private ImportFileStatus toStatus() {
            return new ImportFileStatus(
                    plannedImport.index(),
                    plannedImport.fileName(),
                    plannedImport.sizeBytes(),
                    state,
                    schemaName,
                    done,
                    total,
                    reason,
                    constraintsFileName);
        }
    }
}
