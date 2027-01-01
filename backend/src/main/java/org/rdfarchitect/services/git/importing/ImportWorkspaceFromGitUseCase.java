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

import org.rdfarchitect.api.dto.git.GitImportRequestDTO;
import org.rdfarchitect.exception.git.GitImportException;

import java.util.UUID;

public interface ImportWorkspaceFromGitUseCase {

    /**
     * Starts an import job that reads the RDFS and SHACL files of a folder of a Git repository and
     * imports them into a new workspace, and returns at once. Problems with the repository, the
     * branch, the folder or the limits end the job as failed, with a message for the user. The job
     * creates the workspace when it stores the files, and links it to the repository, branch,
     * folder and commit it was read from. The token is used for this import only and is not stored.
     *
     * @param workspaceName the name of the new workspace
     * @param request the repository, branch, folder and preview ID or token to read the files with
     * @return the id of the import job, to be followed like any other import
     * @throws GitImportException if the repository URL is invalid
     * @throws org.rdfarchitect.exception.database.ResourceConflictException if the workspace exists
     *     or the session already runs an import
     */
    UUID importWorkspaceFromGit(String workspaceName, GitImportRequestDTO request);
}
