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

public interface ReplaceConstraintsFileTextUseCase {

    /**
     * Replaces the text of a constraints file, provided it still has the expected revision. Text
     * that does not parse is stored with its parse error.
     *
     * @param workspaceName the workspace
     * @param fileId the file's id
     * @param expectedRevision the revision the file has to have, or {@code null} for any
     * @param text the new text
     * @return the changed file
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the file does not
     *     exist
     * @throws org.rdfarchitect.exception.database.RevisionMismatchException if the file has another
     *     revision
     */
    ConstraintsFile replaceConstraintsFileText(
            String workspaceName, UUID fileId, String expectedRevision, String text);
}
