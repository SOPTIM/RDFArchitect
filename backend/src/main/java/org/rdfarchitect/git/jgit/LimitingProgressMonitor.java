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
 * Stops a fetch that the caller cancels, that runs out of time or that downloads more than allowed,
 * and keeps the problem to report. JGit asks it between the objects it receives; the size of the
 * repository directory is checked at most every few hundred milliseconds.
 */
final class LimitingProgressMonitor extends EmptyProgressMonitor {

    private static final Duration SIZE_CHECK_INTERVAL = Duration.ofMillis(250);

    private final GitImportProperties properties;
    private final Path directory;
    private final BooleanSupplier cancelled;
    private final Instant end;
    private Instant nextSizeCheck = Instant.now();
    private GitImportException exceededLimit;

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

    @Override
    public boolean isCancelled() {
        if (cancelled.getAsBoolean()) {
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
