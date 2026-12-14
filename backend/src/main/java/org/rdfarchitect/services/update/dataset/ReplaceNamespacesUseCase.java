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

package org.rdfarchitect.services.update.dataset;

import org.rdfarchitect.api.dto.NamespaceDTO;

import java.util.List;

public interface ReplaceNamespacesUseCase {

    /**
     * Replaces all namespaces in the given dataset with the provided list of namespaces.
     *
     * @param workspaceName the name of the dataset
     * @param namespaces the list of namespaces to set
     * @throws IllegalArgumentException if a prefix occurs twice or a namespace has no URI
     */
    void replaceNamespaces(String workspaceName, List<NamespaceDTO> namespaces);
}
