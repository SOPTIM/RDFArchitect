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

package org.rdfarchitect.services.git;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.update.graph.ImportJobUseCase;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ImportWorkspaceFromGitService implements ImportWorkspaceFromGitUseCase {

    private final GitRepositoryUrls repositoryUrls;
    private final GitFolderReader folderReader;
    private final DatabasePort databasePort;
    private final ImportJobUseCase importJobUseCase;

    @Override
    public UUID importWorkspaceFromGit(String workspaceName, GitImportRequestDTO request) {
        var repositoryUrl = repositoryUrls.check(request.repositoryUrl());
        assertWorkspaceIsNew(workspaceName);
        var folder =
                folderReader.read(repositoryUrl, request.branch(), request.path(), request.token());

        databasePort.createDataset(workspaceName);
        var started = false;
        try {
            databasePort.setGitLink(
                    workspaceName,
                    new GitLink(
                            repositoryUrl.toString(),
                            folder.branch(),
                            folder.path(),
                            folder.commitId()));
            var jobId = importJobUseCase.startImport(workspaceName, folder.files(), null);
            started = true;
            return jobId;
        } finally {
            if (!started) {
                databasePort.deleteDataset(workspaceName);
            }
        }
    }

    /** Checked before fetching, so that a taken name does not cost a download. */
    private void assertWorkspaceIsNew(String workspaceName) {
        if (databasePort.listDatasets().contains(workspaceName)) {
            throw new ResourceConflictException(
                    "A workspace named \"" + workspaceName + "\" already exists.");
        }
    }
}
