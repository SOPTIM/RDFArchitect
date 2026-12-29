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

import org.rdfarchitect.api.dto.git.GitBrowseRequestDTO;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;

public interface ListGitBranchesUseCase {
    /**
     * Lists branches without downloading their contents. A session has one lookup at a time: a new
     * one ends the one before.
     *
     * @param request repository and optional token
     * @return advertised branches and the default if available
     * @throws org.rdfarchitect.exception.git.GitImportException if the repository cannot be read, a
     *     newer lookup of the session replaced this one, or too many lookups are running
     */
    GitBranches listGitBranches(GitBrowseRequestDTO request);
}
