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

import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.api.dto.git.GitImportRequestMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.git.GitSource;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.services.update.graph.ImportJobUseCase;
import org.rdfarchitect.services.update.graph.InMemoryMultipartFile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ImportWorkspaceFromGitService implements ImportWorkspaceFromGitUseCase {

    private static final String ZIP_EXTENSION = ".zip";

    private final GitRepositoryPort gitRepositoryPort;
    private final DatabasePort databasePort;
    private final ImportJobUseCase importJobUseCase;
    private final GitImportRequestMapper gitImportRequestMapper;

    @Override
    public UUID importWorkspaceFromGit(String workspaceName, GitImportRequestDTO requestDTO) {
        var request = gitImportRequestMapper.toGitImportRequest(requestDTO);
        var source =
                new GitSource(
                        GitRepositoryUrls.check(request.repositoryUrl()),
                        request.branch(),
                        withoutOuterSlashes(request.path()));
        assertWorkspaceIsNew(workspaceName);
        var folder =
                gitRepositoryPort.readFolder(source, ImportWorkspaceFromGitService::isImportable);
        if (folder.files().isEmpty()) {
            throw new GitImportException(
                    "The repository could not be read. Check URL, branch and path.");
        }
        var files =
                folder.files().stream()
                        .map(ImportWorkspaceFromGitService::toMultipartFile)
                        .toList();

        // The job creates the workspace at its first write, so an import that stores nothing
        // leaves none behind.
        return importJobUseCase.startImport(workspaceName, files, null);
    }

    /** Checked before fetching, so that a taken name does not cost a download. */
    private void assertWorkspaceIsNew(String workspaceName) {
        if (databasePort.listDatasets().contains(workspaceName)) {
            throw new ResourceConflictException(
                    "A workspace named \"" + workspaceName + "\" already exists.");
        }
    }

    /** The folder as JGit expects it: without surrounding white space and slashes. */
    private static String withoutOuterSlashes(String path) {
        return path == null ? "" : path.strip().replaceAll("^/+|/+$", "");
    }

    /** Whether the schema import accepts the file: an RDFS file or a zip archive. */
    private static boolean isImportable(String fileName) {
        return RDFFileLanguages.of(fileName) != null
                || fileName.toLowerCase(Locale.ROOT).endsWith(ZIP_EXTENSION);
    }

    private static MultipartFile toMultipartFile(GitFile file) {
        return InMemoryMultipartFile.of(file.name(), file.content());
    }
}
