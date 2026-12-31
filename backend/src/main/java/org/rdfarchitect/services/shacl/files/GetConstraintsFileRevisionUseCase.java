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

package org.rdfarchitect.services.shacl.files;

import org.rdfarchitect.database.ConstraintsFile;

import java.util.UUID;

public interface GetConstraintsFileRevisionUseCase {

    /**
     * Returns a constraints file with the text of one revision, from the history of the workspace.
     *
     * @param workspaceName the workspace
     * @param fileId the file's id
     * @param revision the revision of the text
     * @return the file at that revision
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the history does not
     *     hold that revision
     */
    ConstraintsFile getConstraintsFileRevision(String workspaceName, UUID fileId, String revision);
}
