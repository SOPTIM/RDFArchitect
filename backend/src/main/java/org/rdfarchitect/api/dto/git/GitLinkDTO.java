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

package org.rdfarchitect.api.dto.git;

import io.swagger.v3.oas.annotations.media.Schema;

import org.rdfarchitect.models.git.GitLink;

/**
 * The place in Git a workspace was last imported from or exported to.
 *
 * @param repositoryUrl the clone URL of the repository
 * @param branch the name of the branch
 * @param path the folder in the repository, empty for the repository root
 * @param commitId the full id of the commit
 * @param workspaceFileName the workspace file, or null if the workspace was imported from schema
 *     files
 */
public record GitLinkDTO(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String repositoryUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String branch,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String path,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String commitId,
        @Schema(types = {"string", "null"}) String workspaceFileName) {

    /** Returns the DTO of a Git link, or {@code null} if there is none. */
    public static GitLinkDTO of(GitLink gitLink) {
        return gitLink == null
                ? null
                : new GitLinkDTO(
                        gitLink.repositoryUrl(),
                        gitLink.branch(),
                        gitLink.path(),
                        gitLink.commitId(),
                        gitLink.workspaceFileName());
    }
}
