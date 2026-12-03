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

package org.rdfarchitect.services.desktop;

/** Records that a workspace was opened from a file the operating system handed over. */
public interface MarkOpenedFromPendingFileUseCase {

    /**
     * Records that the workspace holds the content of the pending file, so that it counts as saved
     * and Save writes to that file. Removes the pending file once this is recorded.
     *
     * @param workspaceName the workspace, in the current session
     * @param fileId the pending file, see {@link AddPendingFileUseCase}
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if there is no such
     *     pending file or workspace
     * @throws org.rdfarchitect.exception.database.ResourceConflictException if the workspace is
     *     being written to; the pending file stays for another try
     */
    void markOpenedFromPendingFile(String workspaceName, String fileId);
}
