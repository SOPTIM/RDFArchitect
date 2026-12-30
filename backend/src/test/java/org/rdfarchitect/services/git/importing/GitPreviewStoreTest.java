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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitSource;
import org.springframework.util.unit.DataSize;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

class GitPreviewStoreTest {
    private static final GitSource SOURCE =
            new GitSource(URI.create("https://example.org/repo.git"), "main", "");

    private final UUID id = UUID.randomUUID();
    private final GitSnapshot snapshot = mock(GitSnapshot.class);
    private final GitImportProperties properties = new GitImportProperties();
    private final GitPreviewStore previews = new GitPreviewStore(properties);

    @AfterEach
    void tearDown() {
        previews.shutdown();
        SessionContext.clear();
    }

    @Test
    void create_discardBeforeRegistration_keepsNewerPreview() {
        previews.discard(id);
        var next = UUID.randomUUID();
        var folder = new GitFolder("main", "", "1".repeat(40), List.of());
        when(snapshot.readFolder("")).thenReturn(folder);
        previews.create(next, SOURCE, ignored -> snapshot);

        assertThatThrownBy(
                        () ->
                                previews.create(
                                        id,
                                        SOURCE,
                                        ignored -> {
                                            throw new AssertionError(
                                                    "A cancelled request must not fetch the branch");
                                        }))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(Problem.PREVIEW_EXPIRED));
        assertThat(previews.consume(next, SOURCE)).isEqualTo(folder);
    }

    @Test
    void create_discardedDuringFetch_closesLateSnapshot() {
        assertThatThrownBy(
                        () ->
                                previews.create(
                                        id,
                                        SOURCE,
                                        cancelled -> {
                                            previews.discard(id);
                                            assertThat(cancelled.getAsBoolean()).isTrue();
                                            return snapshot;
                                        }))
                .isInstanceOf(GitImportException.class);
        assertExpired(previews);
        verify(snapshot).close();
    }

    @Test
    void create_replacedPreview_onlyNewSnapshotCanBeConsumed() {
        previews.create(id, SOURCE, ignored -> snapshot);
        var next = UUID.randomUUID();
        var replacement = mock(GitSnapshot.class);
        var folder = new GitFolder("main", "", "1".repeat(40), List.of());
        when(replacement.readFolder("")).thenReturn(folder);

        previews.create(next, SOURCE, ignored -> replacement);
        previews.discard(id);

        assertExpired(previews);
        assertThat(previews.consume(next, SOURCE)).isEqualTo(folder);
        verify(snapshot).close();
        verify(replacement).close();
    }

    @Test
    void consume_expiredPreview_releasesSnapshotAndRejectsImport() {
        var expiring = new GitPreviewStore(properties, Duration.ZERO, Duration.ZERO);
        try {
            expiring.create(id, SOURCE, ignored -> snapshot);
            await().untilAsserted(() -> verify(snapshot).close());
            assertExpired(expiring);
        } finally {
            expiring.shutdown();
        }
    }

    @Test
    void create_storageOfAllSessionsUsed_refusesUntilAPreviewIsReleased() {
        properties.setMaxSize(DataSize.ofMegabytes(10));
        properties.setMaxPreviewStorage(DataSize.ofMegabytes(25));
        when(snapshot.size()).thenReturn(DataSize.ofMegabytes(8).toBytes());
        SessionContext.setSessionId("first");
        previews.create(id, SOURCE, ignored -> snapshot);
        SessionContext.setSessionId("second");
        previews.create(UUID.randomUUID(), SOURCE, ignored -> snapshot);

        SessionContext.setSessionId("third");
        assertProblem(() -> create(previews), Problem.TOO_MANY_PREVIEWS);

        SessionContext.setSessionId("first");
        previews.consume(id, SOURCE);
        SessionContext.setSessionId("third");
        assertThatCode(() -> create(previews)).doesNotThrowAnyException();
    }

    @Test
    void create_fetchFails_releasesItsStorage() {
        properties.setMaxPreviewStorage(properties.getMaxSize());
        assertThatThrownBy(
                        () ->
                                previews.create(
                                        id,
                                        SOURCE,
                                        ignored -> {
                                            throw new IllegalStateException();
                                        }))
                .isInstanceOf(IllegalStateException.class);

        assertThatCode(() -> create(previews)).doesNotThrowAnyException();
    }

    @Test
    @Timeout(20)
    void create_manyRequestsOfOneSession_runOneFetchAtATime() throws Exception {
        var running = new AtomicInteger();
        var mostRunning = new AtomicInteger();
        var results = new ArrayList<Future<?>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var index = 0; index < 20; index++) {
                results.add(
                        executor.submit(
                                () -> {
                                    SessionContext.setSessionId("session");
                                    return previews.create(
                                            UUID.randomUUID(),
                                            SOURCE,
                                            cancelled -> {
                                                mostRunning.accumulateAndGet(
                                                        running.incrementAndGet(), Math::max);
                                                // JGit notices a cancellation late.
                                                pause();
                                                running.decrementAndGet();
                                                return snapshot;
                                            });
                                }));
            }
        }

        assertThat(mostRunning).hasValue(1);
        assertThat(results).filteredOn(r -> r.state() == Future.State.SUCCESS).hasSize(1);
    }

    @Test
    @Timeout(20)
    void create_previousFetchDoesNotStop_failsWithPreviewStillRunning() throws Exception {
        var impatient =
                new GitPreviewStore(properties, Duration.ofMinutes(1), Duration.ofMillis(50));
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            executor.submit(
                    () -> {
                        SessionContext.setSessionId("session");
                        return impatient.create(
                                id,
                                SOURCE,
                                ignored -> {
                                    started.countDown();
                                    awaitLatch(finish);
                                    return snapshot;
                                });
                    });
            started.await();
            SessionContext.setSessionId("session");
            try {
                assertProblem(() -> create(impatient), Problem.PREVIEW_STILL_RUNNING);
            } finally {
                finish.countDown();
            }
        } finally {
            impatient.shutdown();
        }
    }

    private void create(GitPreviewStore store) {
        store.create(UUID.randomUUID(), SOURCE, ignored -> snapshot);
    }

    private static void pause() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertProblem(ThrowingCallable call, Problem problem) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(problem));
    }

    private void assertExpired(GitPreviewStore store) {
        assertThatThrownBy(() -> store.consume(id, SOURCE))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(Problem.PREVIEW_EXPIRED));
    }
}
