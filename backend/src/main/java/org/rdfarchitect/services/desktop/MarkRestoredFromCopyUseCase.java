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

/** Records that a workspace was restored from a copy the desktop app kept from its previous run. */
public interface MarkRestoredFromCopyUseCase {

    /**
     * Records that the workspace was restored from a copy, and removes the copy once the app keeps
     * a copy of the restored workspace.
     *
     * @param workspaceName the workspace, in the current session
     * @param id the id {@link ListRecoveredWorkspacesUseCase} names the copy by
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if there is no such
     *     copy
     * @throws org.rdfarchitect.exception.database.ResourceConflictException if the app cannot keep
     *     the restored workspace yet; the copy stays for another try
     */
    void markRestoredFromCopy(String workspaceName, String id);
}
