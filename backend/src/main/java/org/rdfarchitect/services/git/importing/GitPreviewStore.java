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

import jakarta.annotation.PreDestroy;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Owns one pending fetch or ready snapshot per session until import, discard or expiry. */
@Component
final class GitPreviewStore {
    private static final int MAX_EARLY_DISCARDS_PER_SESSION = 16;
    private final Map<String, LinkedHashMap<UUID, Instant>> earlyDiscards = new HashMap<>();
    private final ConcurrentHashMap<String, Preview> sessions = new ConcurrentHashMap<>();
    private final ScheduledThreadPoolExecutor expiry =
            new ScheduledThreadPoolExecutor(1, Thread.ofVirtual().factory());
    private final GitImportProperties properties;
    private final Duration lifetime;
    private final Duration stopWait;

    /** The fetch of each session that is running or still stopping after a cancellation. */
    private final Map<String, Preview> fetches = new HashMap<>();

    /** The disk space of all previews in bytes. */
    private long storage;

    @Autowired
    GitPreviewStore(GitImportProperties properties) {
        this(properties, Duration.ofMinutes(10), Duration.ofSeconds(5));
    }

    GitPreviewStore(GitImportProperties properties, Duration lifetime, Duration stopWait) {
        this.properties = properties;
        this.stopWait = stopWait;
        this.lifetime = lifetime;
        expiry.setRemoveOnCancelPolicy(true);
        expiry.scheduleWithFixedDelay(this::expireDiscards, 1, 1, TimeUnit.MINUTES);
    }

    GitPreview create(UUID id, GitSource source, Function<BooleanSupplier, GitSnapshot> fetch) {
        var session = SessionContext.getSessionId();
        var preview = new Preview(id, source);
        var previous = register(session, preview);
        if (previous != null) {
            close(previous);
        }
        GitSnapshot fetched = null;
        try {
            beginFetch(session, preview);
            fetched = fetch.apply(() -> sessions.get(session) != preview);
            var index = fetched.index();
            resize(preview, fetched.size());
            // Publish only if the dialog still owns this fetch.
            synchronized (preview) {
                if (sessions.get(session) != preview) {
                    throw expired();
                }
                preview.timer =
                        expiry.schedule(
                                () -> release(session, preview),
                                lifetime.toMillis(),
                                TimeUnit.MILLISECONDS);
                preview.snapshot = fetched;
            }
            return index;
        } catch (CancellationException ignored) {
            throw expired();
        } finally {
            if (preview.snapshot == null) {
                sessions.remove(session, preview);
                if (fetched != null) {
                    fetched.close();
                }
                resize(preview, 0);
            }
            endFetch(session, preview);
        }
    }

    /**
     * Waits until the previous fetch of the session has deleted its files, then reserves the disk
     * space for the new one.
     */
    private synchronized void beginFetch(String session, Preview preview) {
        var end = System.nanoTime() + stopWait.toNanos();
        while (fetches.containsKey(session)) {
            var remaining = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
            if (remaining <= 0) {
                throw new GitImportException(
                        Problem.PREVIEW_STILL_RUNNING,
                        "The previous preview is still being stopped. Try again in a moment.");
            }
            try {
                wait(remaining);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                throw expired();
            }
            if (sessions.get(session) != preview) {
                throw expired();
            }
        }
        var maxSize = properties.getMaxSize().toBytes();
        var limit = Math.max(maxSize, properties.getMaxPreviewStorage().toBytes());
        if (storage + maxSize > limit) {
            throw new GitImportException(
                    Problem.TOO_MANY_PREVIEWS,
                    "The server has no space for another preview at the moment. Try again later.");
        }
        fetches.put(session, preview);
        resize(preview, maxSize);
    }

    private synchronized void endFetch(String session, Preview preview) {
        fetches.remove(session, preview);
        notifyAll();
    }

    private synchronized void resize(Preview preview, long bytes) {
        storage += bytes - preview.size;
        preview.size = bytes;
    }

    // DELETE can arrive before its POST. Check both under the same lock before replacing a preview.
    private synchronized Preview register(String session, Preview preview) {
        var discarded = earlyDiscards.get(session);
        if (discarded != null && discarded.containsKey(preview.id)) {
            throw expired();
        }
        // A replaced request that still waits for its turn gives up.
        notifyAll();
        return sessions.put(session, preview);
    }

    void discard(UUID previewId) {
        var session = SessionContext.getSessionId();
        Preview preview;
        synchronized (this) {
            preview = sessions.get(session);
            if (preview == null || !preview.id.equals(previewId)) {
                var discarded =
                        earlyDiscards.computeIfAbsent(session, ignored -> new LinkedHashMap<>());
                discarded.putLast(previewId, Instant.now());
                if (discarded.size() > MAX_EARLY_DISCARDS_PER_SESSION) {
                    discarded.pollFirstEntry();
                }
                return;
            }
        }
        release(session, preview);
    }

    private synchronized void expireDiscards() {
        var cutoff = Instant.now().minusSeconds(60);
        earlyDiscards.values().forEach(ids -> ids.values().removeIf(t -> t.isBefore(cutoff)));
        earlyDiscards.values().removeIf(Map::isEmpty);
    }

    private void release(String session, Preview preview) {
        if (sessions.remove(session, preview)) {
            close(preview);
        }
    }

    /** Has no effect during a fetch, because JGit still owns the temporary directory. */
    private void close(Preview preview) {
        synchronized (preview) {
            if (preview.snapshot != null) {
                preview.timer.cancel(false);
                preview.snapshot.close();
                resize(preview, 0);
            }
        }
    }

    GitFolder consume(UUID previewId, GitSource source) {
        var session = SessionContext.getSessionId();
        var preview = sessions.get(session);
        if (preview == null
                || preview.snapshot == null
                || !preview.id.equals(previewId)
                || !preview.source.repositoryUrl().equals(source.repositoryUrl())
                || !preview.source.branch().equals(source.branch())
                || !sessions.remove(session, preview)) {
            throw expired();
        }
        try {
            return preview.snapshot.readFolder(source.path());
        } finally {
            close(preview);
        }
    }

    @PreDestroy
    void shutdown() {
        expiry.shutdownNow();
        sessions.forEach(this::release);
    }

    private static GitImportException expired() {
        return new GitImportException(
                Problem.PREVIEW_EXPIRED,
                "The preview is no longer available. Choose Next to reload the branch.");
    }

    @RequiredArgsConstructor
    private static final class Preview {
        private final UUID id;
        private final GitSource source;
        private volatile GitSnapshot snapshot;
        private ScheduledFuture<?> timer;

        /** The disk space it takes in bytes, guarded by the store. */
        private long size;
    }
}
