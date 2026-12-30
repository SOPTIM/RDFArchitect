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

import org.rdfarchitect.api.dto.git.GitPreviewRequestDTO;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;

import java.util.UUID;

public interface PreviewGitBranchUseCase {
    /**
     * Indexes a branch for a subsequent import in this session.
     *
     * @param previewId unique identifier for this preview
     * @param request repository, branch (empty for the default branch) and optional token
     * @return candidate file names grouped by folder
     * @throws org.rdfarchitect.exception.git.GitImportException if the branch cannot be read
     */
    GitPreview previewGitBranch(UUID previewId, GitPreviewRequestDTO request);
}
