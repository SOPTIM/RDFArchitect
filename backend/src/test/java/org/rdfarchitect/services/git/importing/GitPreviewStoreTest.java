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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitSource;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

class GitPreviewStoreTest {
    private static final GitSource SOURCE =
            new GitSource(URI.create("https://example.org/repo.git"), "main", "");

    private final UUID id = UUID.randomUUID();
    private final GitSnapshot snapshot = mock(GitSnapshot.class);
    private final GitPreviewStore previews = new GitPreviewStore();

    @AfterEach
    void tearDown() {
        previews.shutdown();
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
        var expiring = new GitPreviewStore(Duration.ZERO);
        try {
            expiring.create(id, SOURCE, ignored -> snapshot);
            await().untilAsserted(() -> verify(snapshot).close());
            assertExpired(expiring);
        } finally {
            expiring.shutdown();
        }
    }

    private void assertExpired(GitPreviewStore store) {
        assertThatThrownBy(() -> store.consume(id, SOURCE))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(Problem.PREVIEW_EXPIRED));
    }
}
