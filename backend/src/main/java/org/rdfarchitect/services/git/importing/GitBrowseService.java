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

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.git.GitBrowseRequestDTO;
import org.rdfarchitect.api.dto.git.GitPreviewRequestDTO;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitSource;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
@RequiredArgsConstructor
public class GitBrowseService
        implements ListGitBranchesUseCase, PreviewGitBranchUseCase, DiscardGitPreviewUseCase {

    /** Lookups run on request threads, so slow Git hosts must not take all of them. */
    static final int MAX_LOOKUPS = 8;

    /** Long enough for a replaced lookup of the same session to end. */
    private static final long SLOT_WAIT_SECONDS = 1;

    private final GitBrowsePort git;
    private final GitPreviewStore previews;

    private final Semaphore slots = new Semaphore(MAX_LOOKUPS);

    /** The running lookup of each session, as the flag that cancels it. */
    private final Map<String, AtomicBoolean> lookups = new ConcurrentHashMap<>();

    @Override
    public GitBranches listGitBranches(GitBrowseRequestDTO request) {
        var url = GitRepositoryUrls.check(request.repositoryUrl());
        var sessionId = SessionContext.getSessionId();
        var replaced = new AtomicBoolean();
        var previous = lookups.put(sessionId, replaced);
        if (previous != null) {
            previous.set(true);
        }
        try {
            acquireSlot();
            try {
                return git.listBranches(url, new GitCredentials(request.token()), replaced::get);
            } finally {
                slots.release();
            }
        } catch (CancellationException e) {
            throw new GitImportException(
                    Problem.LOOKUP_REPLACED,
                    "Loading the branches was stopped by a newer request.",
                    e);
        } finally {
            lookups.remove(sessionId, replaced);
        }
    }

    private void acquireSlot() {
        try {
            if (slots.tryAcquire(SLOT_WAIT_SECONDS, TimeUnit.SECONDS)) {
                return;
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
        throw new GitImportException(
                Problem.TOO_MANY_LOOKUPS,
                "The server is busy with other Git repositories. Try again in a moment.");
    }

    @Override
    public GitPreview previewGitBranch(UUID previewId, GitPreviewRequestDTO request) {
        var url = GitRepositoryUrls.check(request.repositoryUrl());
        var source = new GitSource(url, request.branch(), "");
        if (source.branch().isEmpty()) {
            throw new GitImportException(Problem.BRANCH_NOT_FOUND, "Choose a branch.");
        }
        var credentials = new GitCredentials(request.token());
        return previews.create(
                previewId, source, cancelled -> git.preview(source, credentials, cancelled));
    }

    @Override
    public void discardGitPreview(UUID previewId) {
        previews.discard(previewId);
    }
}
