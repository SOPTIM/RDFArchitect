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
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.git.GitSource;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceFiles;
import org.rdfarchitect.services.update.graph.InMemoryMultipartFile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;

@Service
@RequiredArgsConstructor
public class ImportWorkspaceFromGitService implements ImportWorkspaceFromGitUseCase {

    private static final String ZIP_EXTENSION = ".zip";

    private final GitRepositoryPort gitRepositoryPort;
    private final DatabasePort databasePort;
    private final ImportIntoNewWorkspaceUseCase importIntoNewWorkspaceUseCase;
    private final GitImportRequestMapper gitImportRequestMapper;

    @Override
    public UUID importWorkspaceFromGit(String workspaceName, GitImportRequestDTO requestDTO) {
        var request = gitImportRequestMapper.toGitImportRequest(requestDTO);
        var source =
                new GitSource(
                        GitRepositoryUrls.check(request.repositoryUrl()),
                        request.branch(),
                        request.path());
        assertWorkspaceIsNew(workspaceName);
        return importIntoNewWorkspaceUseCase.startImportIntoNewWorkspace(
                workspaceName, cancelled -> readFiles(source, request.credentials(), cancelled));
    }

    /**
     * Reads the importable files of the folder and links the workspace to them once it is kept.
     * Runs on the thread of the import job.
     */
    private SourceFiles readFiles(
            GitSource source, GitCredentials credentials, BooleanSupplier cancelled) {
        var folder =
                gitRepositoryPort.readFolder(
                        source,
                        credentials,
                        ImportWorkspaceFromGitService::isImportable,
                        cancelled);
        if (folder.files().isEmpty()) {
            throw new GitImportException(
                    Problem.NO_IMPORTABLE_FILES,
                    "The folder \"%s\" holds no RDFS files, SHACL files or zip archives. Subfolders are not searched."
                            .formatted(folder.path().isEmpty() ? "/" : folder.path()));
        }
        var files =
                folder.files().stream()
                        .map(ImportWorkspaceFromGitService::toMultipartFile)
                        .toList();
        var gitLink =
                new GitLink(
                        source.repositoryUrl().toString(),
                        folder.branch(),
                        folder.path(),
                        folder.commitId());
        return new SourceFiles(
                files, workspaceName -> databasePort.setGitLink(workspaceName, gitLink));
    }

    /** Checked before fetching, so that a taken name does not cost a download. */
    private void assertWorkspaceIsNew(String workspaceName) {
        if (databasePort.listDatasets().contains(workspaceName)) {
            throw new ResourceConflictException(
                    "A workspace named \"" + workspaceName + "\" already exists.");
        }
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
