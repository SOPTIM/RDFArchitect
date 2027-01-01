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

import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO;

public interface GetConstraintsVocabularyUseCase {

    /**
     * Returns the classes, properties and enum entries of all schemas of a workspace, and the SHACL
     * vocabulary. A term that several schemas declare has the label and the comment of the first
     * schema by name that has one.
     *
     * @param workspaceName the workspace
     * @return the vocabulary
     */
    ConstraintsVocabularyDTO getConstraintsVocabulary(String workspaceName);
}
