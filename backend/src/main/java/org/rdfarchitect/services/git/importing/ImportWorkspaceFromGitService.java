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

import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.impl.PrefixMappingImpl;
import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.api.dto.git.GitImportRequestMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.git.GitSource;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.ImportSource;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceFiles;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceWorkspace;
import org.rdfarchitect.services.update.graph.InMemoryMultipartFile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;
import java.util.function.BooleanSupplier;

@Service
@RequiredArgsConstructor
public class ImportWorkspaceFromGitService implements ImportWorkspaceFromGitUseCase {

    private final GitPreviewStore previews;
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
                workspaceName, cancelled -> readFiles(source, request, cancelled));
    }

    /**
     * Reads the importable files of the folder and links the workspace to them once it is kept.
     * Runs on the thread of the import job.
     */
    private ImportSource readFiles(
            GitSource source, GitImportRequest request, BooleanSupplier cancelled) {
        var folder =
                request.previewId() != null
                        ? previews.consume(request.previewId(), source)
                        : gitRepositoryPort.readFolder(
                                source, request.credentials(), GitFile::isImportable, cancelled);
        if (folder.files().isEmpty()) {
            throw new GitImportException(
                    Problem.NO_IMPORTABLE_FILES,
                    "The folder \"%s\" holds no RDFS files, zip archives or .rdfa workspace files. Subfolders are not searched."
                            .formatted(folder.path().isEmpty() ? "/" : folder.path()));
        }
        var archives =
                folder.files().stream().filter(file -> GitFile.isWorkspace(file.name())).toList();
        if (archives.size() > 1) {
            throw new GitImportException(
                    Problem.MULTIPLE_WORKSPACE_FILES,
                    "The selected folder contains multiple .rdfa files. Choose a folder with at most one workspace file.");
        }
        var gitLink =
                new GitLink(
                        source.repositoryUrl().toString(),
                        folder.branch(),
                        folder.path(),
                        folder.commitId(),
                        archives.isEmpty() ? null : archives.getFirst().name());
        if (!archives.isEmpty()) {
            var comparison = new GitSchemaComparison(folder.files());
            return new SourceWorkspace(
                    toMultipartFile(archives.getFirst()),
                    workspaceName -> {
                        databasePort.setGitLink(workspaceName, gitLink);
                        return comparison.compare(databasePort, workspaceName);
                    });
        }
        var files =
                folder.files().stream()
                        .map(ImportWorkspaceFromGitService::toMultipartFile)
                        .toList();
        return new SourceFiles(
                files,
                workspaceName -> {
                    databasePort.setGitLink(workspaceName, gitLink);
                    keepOnlyPrefixesOfSchemas(workspaceName);
                });
    }

    /** Removes the default prefixes of a new workspace that none of the imported files declares. */
    private void keepOnlyPrefixesOfSchemas(String workspaceName) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var prefixes = new PrefixMappingImpl();
            for (var schemaName : transaction.schemaNames()) {
                prefixes.setNsPrefixes(
                        transaction.graph(schemaName).getRdfGraph().getPrefixMapping());
            }
            transaction.setPrefixes(prefixes);
            transaction.commitWithoutHistory();
        }
    }

    /** Checked before fetching, so that a taken name does not cost a download. */
    private void assertWorkspaceIsNew(String workspaceName) {
        if (databasePort.listDatasets().contains(workspaceName)) {
            throw new ResourceConflictException(
                    "A workspace named \"" + workspaceName + "\" already exists.");
        }
    }

    private static MultipartFile toMultipartFile(GitFile file) {
        return InMemoryMultipartFile.of(file.name(), file.content());
    }
}
