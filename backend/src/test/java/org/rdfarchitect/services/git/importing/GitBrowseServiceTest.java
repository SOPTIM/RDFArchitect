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
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.rdfarchitect.api.dto.git.GitBrowseRequestDTO;
import org.rdfarchitect.api.dto.git.GitPreviewRequestDTO;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitSource;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

@Timeout(20)
class GitBrowseServiceTest {

    private static final String SLOW = "https://git.example.com/slow.git";
    private static final String FAST = "https://git.example.com/fast.git";
    private static final GitBranches BRANCHES = new GitBranches(List.of("main"), "main");
    private static final GitPreview PREVIEW = new GitPreview("1".repeat(40), List.of());

    private final Semaphore started = new Semaphore(0);
    private volatile boolean finishAll;

    private final GitBrowseService service =
            new GitBrowseService(new SlowGit(), new GitPreviewStore(new GitImportProperties()));

    @AfterEach
    void tearDown() {
        finishAll = true;
    }

    @Test
    void listGitBranches_newLookupOfTheSameSession_endsTheOneBefore() throws Exception {
        var first = lookUp("session", SLOW);
        started.acquire();

        assertThat(lookUp("session", FAST).get()).isEqualTo(BRANCHES);

        assertThat(problemOf(first)).isEqualTo(Problem.LOOKUP_REPLACED);
    }

    @Test
    void listGitBranches_tooManySessionsAtOnce_isRefusedUntilOneEnds() throws Exception {
        var running = new ArrayList<CompletableFuture<GitBranches>>();
        for (var index = 0; index < GitBrowseService.MAX_LOOKUPS; index++) {
            running.add(lookUp("session " + index, SLOW));
        }
        started.acquire(GitBrowseService.MAX_LOOKUPS);

        assertThat(problemOf(lookUp("other", FAST))).isEqualTo(Problem.TOO_MANY_LOOKUPS);

        finishAll = true;
        for (var lookup : running) {
            lookup.get();
        }
        assertThat(lookUp("other", FAST).get()).isEqualTo(BRANCHES);
    }

    @Test
    void previewGitBranch_noBranch_leavesTheChoiceToTheRepository() {
        SessionContext.setSessionId("session");
        try {
            var request = new GitPreviewRequestDTO(FAST, "", null);

            assertThat(service.previewGitBranch(UUID.randomUUID(), request)).isEqualTo(PREVIEW);
        } finally {
            SessionContext.clear();
        }
    }

    private CompletableFuture<GitBranches> lookUp(String sessionId, String url) {
        return CompletableFuture.supplyAsync(
                () -> {
                    SessionContext.setSessionId(sessionId);
                    return service.listGitBranches(new GitBrowseRequestDTO(url, null));
                },
                Executors.newVirtualThreadPerTaskExecutor());
    }

    private GitBranches waitUntilCancelled(BooleanSupplier cancelled) {
        started.release();
        while (!finishAll) {
            if (cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            // Parking frees the carrier thread for the other lookups.
            LockSupport.parkNanos(1_000_000);
        }
        return BRANCHES;
    }

    private class SlowGit implements GitBrowsePort {
        @Override
        public GitBranches listBranches(
                URI url, GitCredentials credentials, BooleanSupplier cancelled) {
            return url.toString().equals(SLOW) ? waitUntilCancelled(cancelled) : BRANCHES;
        }

        @Override
        public GitSnapshot preview(
                GitSource source, GitCredentials credentials, BooleanSupplier cancelled) {
            var snapshot = mock(GitSnapshot.class);
            when(snapshot.index()).thenReturn(PREVIEW);
            return snapshot;
        }
    }

    private static Problem problemOf(CompletableFuture<GitBranches> lookup) {
        var failure = catchThrowableOfType(ExecutionException.class, lookup::get);
        return ((GitImportException) failure.getCause()).getProblem();
    }
}
