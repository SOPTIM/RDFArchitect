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
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitSource;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GitBrowseService
        implements ListGitBranchesUseCase, PreviewGitBranchUseCase, DiscardGitPreviewUseCase {
    private final GitBrowsePort git;
    private final GitPreviewStore previews;

    @Override
    public GitBranches listGitBranches(GitBrowseRequestDTO request) {
        return git.listBranches(
                GitRepositoryUrls.check(request.repositoryUrl()),
                new GitCredentials(request.token()));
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
