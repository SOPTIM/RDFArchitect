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

package org.rdfarchitect.git.jgit;

import org.apache.commons.io.file.PathUtils;
import org.eclipse.jgit.lib.EmptyProgressMonitor;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Checks cancellation and limits during a fetch and the subsequent preview walk. JGit checks
 * between received objects. Directory size checks are throttled until the fetch finishes.
 */
final class LimitingProgressMonitor extends EmptyProgressMonitor {

    // A small pack can reference the same tree many times.
    private static final int MAX_PREVIEW_ENTRIES = 100_000;
    private static final int MAX_PREVIEW_PATH_BYTES = 4 * 1024 * 1024;
    private static final Duration SIZE_CHECK_INTERVAL = Duration.ofMillis(250);

    private final GitImportProperties properties;
    private final Path directory;
    private final BooleanSupplier cancelled;
    private final Instant end;
    private Instant nextSizeCheck = Instant.now();
    private GitImportException exceededLimit;
    private int previewEntries;
    private long previewPathBytes;

    LimitingProgressMonitor(
            GitImportProperties properties, Path directory, BooleanSupplier cancelled) {
        this.properties = properties;
        this.directory = directory;
        this.cancelled = cancelled;
        this.end = Instant.now().plus(properties.getTimeout());
    }

    /**
     * Returns the problem of the limit the fetch ran out of, or {@code null} if it stayed within.
     */
    GitImportException exceededLimit() {
        return exceededLimit;
    }

    /** Returns how much of the time limit is left, zero or less if it is exceeded. */
    Duration remainingTime() {
        return Duration.between(Instant.now(), end);
    }

    /**
     * Throws if the caller cancelled the read.
     *
     * @throws CancellationException if it did
     */
    void stopIfCancelled() {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException("The read from Git was cancelled.");
        }
    }

    /** Final check even when a short fetch finishes between two progress callbacks. */
    void checkAfterFetch() {
        nextSizeCheck = Instant.MIN;
        checkLimits();
    }

    void checkPreviewEntry(int pathBytes) {
        checkLimits();
        previewEntries++;
        previewPathBytes += pathBytes;
        if (previewEntries > MAX_PREVIEW_ENTRIES || previewPathBytes > MAX_PREVIEW_PATH_BYTES) {
            throw new GitImportException(
                    GitImportException.Problem.PREVIEW_TOO_LARGE,
                    "The branch contains too many paths to preview. Enter the folder path instead.");
        }
    }

    /**
     * Stops JGit if the read is cancelled or exceeds a limit. While JGit resolves deltas, it
     * reports progress but does not ask {@link #isCancelled()}.
     */
    @Override
    public void update(int completed) {
        if (isCancelled()) {
            throw new CancellationException("The read from Git was stopped.");
        }
    }

    private void checkLimits() {
        if (isCancelled()) {
            stopIfCancelled();
            throw exceededLimit;
        }
    }

    @Override
    public boolean isCancelled() {
        if (exceededLimit != null || cancelled.getAsBoolean()) {
            return true;
        }
        var now = Instant.now();
        if (now.isAfter(end)) {
            exceededLimit = GitImportProblems.timeLimitExceeded(properties);
            return true;
        }
        if (now.isAfter(nextSizeCheck)) {
            nextSizeCheck = now.plus(SIZE_CHECK_INTERVAL);
            if (sizeOf(directory) > properties.getMaxSize().toBytes()) {
                exceededLimit = GitImportProblems.sizeLimitExceeded(properties);
                return true;
            }
        }
        return false;
    }

    /** Returns 0 if the size cannot be read, e.g. while JGit renames a file. */
    private static long sizeOf(Path directory) {
        try {
            return PathUtils.sizeOfDirectory(directory);
        } catch (IOException | UncheckedIOException _) {
            return 0;
        }
    }
}
