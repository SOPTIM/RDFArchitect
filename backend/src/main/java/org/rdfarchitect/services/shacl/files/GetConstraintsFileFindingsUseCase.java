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

import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO;

import java.util.UUID;

public interface GetConstraintsFileFindingsUseCase {

    /**
     * Checks the stored text of a constraints file against SHACL and the schemas of its workspace.
     *
     * @param workspaceName the workspace
     * @param fileId the file's id
     * @return the problems found, none if the text does not parse
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the workspace or the
     *     file does not exist
     */
    ConstraintsFileFindingsDTO getConstraintsFileFindings(String workspaceName, UUID fileId);
}
