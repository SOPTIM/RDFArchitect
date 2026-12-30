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

package org.rdfarchitect.services.git.exporting;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.rdfarchitect.api.dto.git.GitExportRequestDTO;
import org.rdfarchitect.api.dto.git.GitExportResultDTO;
import org.rdfarchitect.api.dto.git.GitLinkDTO;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitAuthor;
import org.rdfarchitect.git.GitCommit;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitExportPort;
import org.rdfarchitect.git.GitExportPort.GitCheckout;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitSource;
import org.rdfarchitect.git.PortableFileNames;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceWithoutGitLinkUseCase;
import org.rdfarchitect.services.archive.importing.InvalidWorkspaceArchiveException;
import org.rdfarchitect.services.archive.importing.WorkspaceArchiveReader;
import org.rdfarchitect.services.git.importing.GitRepositoryUrls;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ExportWorkspaceToGitService implements ExportWorkspaceToGitUseCase {

    private final ExportWorkspaceWithoutGitLinkUseCase exportWorkspace;
    private final GitExportPort git;
    private final DatabasePort databasePort;

    /** Exports run on request threads and each needs disk space for a branch. */
    static final int MAX_EXPORTS = 4;

    /** Git separates name and email by angle brackets and ends the author with the line. */
    private static final Pattern AUTHOR_NAME = Pattern.compile("[^<>\\p{Cntrl}]+");

    private static final Pattern AUTHOR_EMAIL =
            Pattern.compile("[^<>@\\s\\p{Cntrl}]+@[^<>@\\s\\p{Cntrl}]+");

    private static final String REFORMAT_MESSAGE = "Reformat RDFS files";

    private final Semaphore slots = new Semaphore(MAX_EXPORTS);

    @Override
    public GitExportResultDTO exportWorkspaceToGit(
            String workspaceName, GitExportRequestDTO request) {
        var url = GitRepositoryUrls.check(request.repositoryUrl());
        var fileName = fileName(workspaceName, request.fileName());
        var message =
                isBlank(request.message())
                        ? "Export workspace " + workspaceName
                        : request.message().strip();
        var author = author(request.authorName(), request.authorEmail());
        var target = new GitSource(url, request.branch(), request.path());
        if (!slots.tryAcquire()) {
            throw new GitImportException(
                    Problem.TOO_MANY_EXPORTS,
                    "The server is busy with other exports to Git. Try again in a moment.");
        }
        try (var checkout = git.checkOut(target, new GitCredentials(request.token()))) {
            return export(workspaceName, fileName, message, author, request, checkout);
        } finally {
            slots.release();
        }
    }

    private GitExportResultDTO export(
            String workspaceName,
            String fileName,
            String message,
            GitAuthor author,
            GitExportRequestDTO request,
            GitCheckout checkout) {
        var workspaceId = databasePort.workspaceId(workspaceName);
        var oldLink = databasePort.getGitLink(workspaceName);
        var folder = checkout.folder();
        var upToDate = isUpToDate(oldLink, folder, request.repositoryUrl().strip());
        checkTarget(folder, fileName, oldLink, upToDate);

        var workspaceFile =
                new GitFile(fileName, exportWorkspace.exportWorkspaceWithoutGitLink(workspaceName));
        var schemas =
                new GitSchemaExport(
                        folder.files(), baseSchemas(folder, fileName), upToDate, request);
        // Read from the workspace file, so that both show the same state of the workspace.
        schemas.collect(
                WorkspaceArchiveReader.readSchemas(
                        new ByteArrayInputStream(workspaceFile.content())),
                databasePort.getPrefixMapping(workspaceName));
        var files = new ArrayList<>(schemas.files());
        files.add(workspaceFile);
        var commits = new ArrayList<GitCommit>();
        if (Boolean.TRUE.equals(request.separateReformatCommit())
                && !schemas.reformattedFiles().isEmpty()) {
            commits.add(new GitCommit(REFORMAT_MESSAGE, schemas.reformattedFiles()));
        }
        commits.add(new GitCommit(message, files));
        var commitId = checkout.commitAndPush(commits, author);
        var link =
                new GitLink(
                        request.repositoryUrl().strip(),
                        folder.branch(),
                        folder.path(),
                        commitId,
                        fileName);
        // The workspace can be renamed or deleted during the push.
        databasePort.listDatasets().stream()
                .filter(name -> workspaceId.equals(databasePort.workspaceId(name)))
                .findFirst()
                .ifPresent(name -> databasePort.setGitLink(name, link));
        return new GitExportResultDTO(
                GitLinkDTO.of(link),
                schemas.files().stream().map(GitFile::name).toList(),
                schemas.notices());
    }

    /** Returns the schemas of the workspace file in Git, or {@code null} if there is none. */
    private static Map<String, Graph> baseSchemas(GitFolder folder, String fileName) {
        for (var file : folder.files()) {
            if (file.name().equals(fileName)) {
                try {
                    return WorkspaceArchiveReader.readSchemas(
                            new ByteArrayInputStream(file.content()));
                } catch (InvalidWorkspaceArchiveException _) {
                    return Map.of();
                }
            }
        }
        return null;
    }

    private static void checkTarget(
            GitFolder folder, String fileName, GitLink link, boolean upToDate) {
        var names = folder.files().stream().map(GitFile::name).toList();
        // An import opens a folder only if it holds a single workspace file.
        names.stream()
                .filter(name -> GitFile.isWorkspace(name) && !name.equals(fileName))
                .findFirst()
                .ifPresent(
                        other -> {
                            throw new GitImportException(
                                    Problem.OTHER_WORKSPACE_FILE,
                                    "The folder already contains the workspace file \"%s\". Use this file name or choose another folder."
                                            .formatted(other));
                        });
        if (!names.contains(fileName)) {
            return;
        }
        // A link restored from a local workspace file does not name the file in Git.
        if (link == null
                || (link.workspaceFileName() != null
                        && !link.workspaceFileName().equals(fileName))) {
            throw new GitImportException(
                    Problem.FILE_EXISTS,
                    "The file \"%s\" already exists and does not belong to this workspace. Choose another folder or branch."
                            .formatted(fileName));
        }
        if (!upToDate) {
            throw new GitImportException(
                    Problem.FILE_EXISTS,
                    "The file \"%s\" already exists, and the workspace does not come from the newest commit of this folder. Choose another folder or branch, or import the workspace again."
                            .formatted(fileName));
        }
    }

    /**
     * Whether the workspace comes from the folder as it is now. The name of the branch does not
     * matter: a new branch starts at the same commit and has the same files.
     */
    private static boolean isUpToDate(GitLink link, GitFolder folder, String repositoryUrl) {
        return link != null
                && link.repositoryUrl().equals(repositoryUrl)
                && link.path().equals(folder.path())
                && link.commitId().equals(folder.commitId());
    }

    private static String fileName(String workspaceName, String requested) {
        var name =
                isBlank(requested)
                        ? WorkspaceArchiveFormat.fileNameFor(workspaceName)
                        : requested.strip();
        var fileName =
                GitFile.isWorkspace(name) ? name : name + WorkspaceArchiveFormat.FILE_EXTENSION;
        if (!PortableFileNames.isPortable(fileName)) {
            throw new GitImportException(
                    Problem.INVALID_PATH,
                    "Windows does not allow the file name \"%s\". Enter another file name."
                            .formatted(fileName));
        }
        return fileName;
    }

    private static GitAuthor author(String name, String email) {
        if (isBlank(name) && isBlank(email)) {
            return GitAuthor.RDF_ARCHITECT;
        }
        if (isBlank(name) || isBlank(email)) {
            throw new GitImportException(
                    Problem.INVALID_AUTHOR,
                    "Enter both the name and the email of the author, or neither.");
        }
        var author = new GitAuthor(name.strip(), email.strip());
        if (!AUTHOR_NAME.matcher(author.name()).matches()
                || !AUTHOR_EMAIL.matcher(author.email()).matches()) {
            throw new GitImportException(
                    Problem.INVALID_AUTHOR,
                    "Enter a valid email of the author, and a name without angle brackets.");
        }
        return author;
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
