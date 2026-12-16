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

package org.rdfarchitect.services.select;

import org.rdfarchitect.api.dto.workspace.AvailableNamespaceDTO;

import java.util.List;

public interface ListAvailableNamespacesUseCase {

    /**
     * Lists the namespaces that the schemas of a workspace use or that the application configures,
     * regardless of whether the workspace defines a prefix for them.
     *
     * <p>A schema uses a namespace if an IRI in subject, predicate or object position of its RDF
     * graph belongs to it. Predicates are split like the RDF/XML writer splits them. Custom SHACL
     * shapes are not taken into account. Configured namespaces are always listed.
     *
     * <p>For each namespace it also tells whether RDF/XML exports write it with a generated prefix.
     *
     * @param workspaceName the workspace to inspect
     * @param schemaName the schema to inspect, or {@code null} to inspect all schemas of the
     *     workspace
     * @return the namespaces, sorted by IRI
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the schema does not
     *     exist
     */
    List<AvailableNamespaceDTO> listAvailableNamespaces(String workspaceName, String schemaName);
}
