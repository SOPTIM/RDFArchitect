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

public interface CreateConstraintsFileUseCase {

    /**
     * Creates a constraints file. Text that does not parse is stored with its parse error.
     *
     * @param workspaceName the workspace
     * @param name the file's name
     * @param text the file's text
     * @return the new file
     * @throws org.rdfarchitect.exception.graph.InvalidSchemaNameException if the name is invalid
     * @throws org.rdfarchitect.exception.database.ConstraintsFileNameTakenException if another file
     *     holds the name
     */
    ConstraintsFile createConstraintsFile(String workspaceName, String name, String text);
}
