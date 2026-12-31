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

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import lombok.extern.slf4j.Slf4j;

import org.eclipse.jgit.util.FileUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Creates the directories of temporary repositories in a parent directory of this server process.
 * The process holds a lock on a file in its parent directory. The operating system releases the
 * lock when the process is killed, so the next start recognizes and deletes abandoned directories
 * without touching those of other running servers.
 */
@Component
@Slf4j
class GitTempDirectories {

    private static final String PREFIX = "rdfa-git-import-";
    private static final String LOCK_FILE = ".lock";

    private final Path base;
    private Path parent;
    private FileChannel lock;

    GitTempDirectories() {
        this(Path.of(System.getProperty("java.io.tmpdir")));
    }

    GitTempDirectories(Path base) {
        this.base = base;
    }

    /** Returns a new, empty directory. */
    synchronized Path create() {
        try {
            if (parent == null || !Files.isDirectory(parent)) {
                openParent();
            }
            return Files.createTempDirectory(parent, "repository-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void openParent() throws IOException {
        closeLock();
        parent = Files.createTempDirectory(base, PREFIX);
        lock =
                FileChannel.open(
                        parent.resolve(LOCK_FILE),
                        StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE);
        lock.lock();
    }

    /** Deletes the directories of servers that ended without cleaning up. */
    @PostConstruct
    void deleteAbandoned() {
        try (var candidates = Files.newDirectoryStream(base, PREFIX + "*")) {
            for (var candidate : candidates) {
                if (isAbandoned(candidate)) {
                    log.info("Deleting the abandoned Git directory {}.", candidate);
                    deleteQuietly(candidate);
                }
            }
        } catch (IOException e) {
            log.warn("Could not look for abandoned Git directories in {}.", base, e);
        }
    }

    /** Returns false without a lock file, because another server can be about to create it. */
    private static boolean isAbandoned(Path directory) {
        var lockFile = directory.resolve(LOCK_FILE);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(lockFile, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (var channel =
                        FileChannel.open(
                                lockFile, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                var acquired = channel.tryLock()) {
            return acquired != null;
        } catch (IOException | OverlappingFileLockException _) {
            return false;
        }
    }

    @PreDestroy
    synchronized void deleteParent() {
        if (parent != null) {
            closeLock();
            deleteQuietly(parent);
            parent = null;
        }
    }

    private void closeLock() {
        if (lock == null) {
            return;
        }
        try {
            lock.close();
        } catch (IOException e) {
            log.warn("Could not release the lock of {}.", parent, e);
        }
        lock = null;
    }

    static void deleteQuietly(Path directory) {
        try {
            FileUtils.delete(
                    directory.toFile(),
                    FileUtils.RECURSIVE | FileUtils.RETRY | FileUtils.SKIP_MISSING);
        } catch (IOException e) {
            log.warn("Could not delete the temporary directory {}.", directory, e);
        }
    }
}
