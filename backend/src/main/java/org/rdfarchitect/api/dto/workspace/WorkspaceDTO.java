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

package org.rdfarchitect.api.dto.workspace;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.AllArgsConstructor;
import lombok.Data;

import org.rdfarchitect.api.dto.NamespaceDTO;
import org.rdfarchitect.api.dto.git.GitLinkDTO;
import org.rdfarchitect.models.cim.data.dto.CIMPrefixPair;

import java.util.List;

@Data
@AllArgsConstructor
public class WorkspaceDTO {
    private String name;
    private boolean readOnly;

    /**
     * The namespaces of the workspace with the prefix in {@code substitutedPrefix} and the URI in
     * {@code prefix}.
     *
     * @deprecated Use {@link #namespaces}. Removed in the next major release.
     */
    @Deprecated
    @Schema(deprecated = true)
    private List<CIMPrefixPair> prefixes;

    private List<NamespaceDTO> namespaces;

    @Schema(
            description =
                    "Where the workspace was imported from in Git, null if it did not come from Git.")
    private GitLinkDTO git;
}
