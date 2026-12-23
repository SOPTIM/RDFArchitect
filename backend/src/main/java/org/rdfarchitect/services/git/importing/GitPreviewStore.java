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

import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitSource;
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
    private final Duration lifetime;

    GitPreviewStore() {
        this(Duration.ofMinutes(10));
    }

    GitPreviewStore(Duration lifetime) {
        this.lifetime = lifetime;
        expiry.setRemoveOnCancelPolicy(true);
        expiry.scheduleWithFixedDelay(this::expireDiscards, 1, 1, TimeUnit.MINUTES);
    }

    GitPreview create(UUID id, GitSource source, Function<BooleanSupplier, GitSnapshot> fetch) {
        var session = SessionContext.getSessionId();
        var preview = new Preview(id, source);
        var previous = register(session, preview);
        if (previous != null) {
            previous.close();
        }
        GitSnapshot fetched = null;
        try {
            fetched = fetch.apply(() -> sessions.get(session) != preview);
            var index = fetched.index();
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
            }
        }
    }

    // DELETE can arrive before its POST. Check both under the same lock before replacing a preview.
    private synchronized Preview register(String session, Preview preview) {
        var discarded = earlyDiscards.get(session);
        if (discarded != null && discarded.containsKey(preview.id)) {
            throw expired();
        }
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
            preview.close();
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
        try (preview) {
            return preview.snapshot.readFolder(source.path());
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

    /** Cancellation may arrive while JGit still owns the temporary directory. */
    @RequiredArgsConstructor
    private static final class Preview implements AutoCloseable {
        private final UUID id;
        private final GitSource source;
        private volatile GitSnapshot snapshot;
        private ScheduledFuture<?> timer;

        @Override
        public synchronized void close() {
            if (snapshot != null) {
                timer.cancel(false);
                snapshot.close();
            }
        }
    }
}
