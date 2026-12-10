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

public interface RenameConstraintsFileUseCase {

    /**
     * Renames a constraints file.
     *
     * @param workspaceName the workspace
     * @param fileId the file's id
     * @param newName the new name
     * @return the renamed file
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the file does not
     *     exist
     * @throws org.rdfarchitect.exception.graph.InvalidSchemaNameException if the name is invalid
     * @throws org.rdfarchitect.exception.database.ConstraintsFileNameTakenException if another file
     *     holds the name
     */
    ConstraintsFile renameConstraintsFile(String workspaceName, UUID fileId, String newName);
}
