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

import org.rdfarchitect.api.dto.git.GitExportRequestDTO;
import org.rdfarchitect.api.dto.git.GitExportResultDTO;

public interface ExportWorkspaceToGitUseCase {

    /**
     * Writes a workspace as workspace file, and its new and changed schemas as RDFS files, to a
     * folder of a Git repository, as one commit. Existing files are only replaced if the workspace
     * comes from the newest commit of the branch. The workspace is linked to the new commit. The
     * token is not stored.
     *
     * @param workspaceName the workspace to export
     * @param request the repository, branch, folder, file name, commit message, author and token
     * @return the place and the files the export wrote
     * @throws org.rdfarchitect.exception.git.GitImportException if the request is invalid, the
     *     repository cannot be read, the export would replace files of others, or the Git host
     *     refuses the push
     */
    GitExportResultDTO exportWorkspaceToGit(String workspaceName, GitExportRequestDTO request);
}
