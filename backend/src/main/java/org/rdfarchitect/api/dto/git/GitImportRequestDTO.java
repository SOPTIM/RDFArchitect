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

import java.util.UUID;

/**
 * What to import a workspace from.
 *
 * @param repositoryUrl the https or http clone URL of the repository, without credentials
 * @param branch the branch to import, empty for the default branch of the repository
 * @param path the folder in the repository, empty for the repository root
 * @param previewId optional session preview to import instead of fetching the branch
 * @param token the access token for a private repository, empty for a public one
 */
public record GitImportRequestDTO(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String repositoryUrl,
        String branch,
        String path,
        @Schema(format = "password") String token,
        UUID previewId) {

    /** Leaves the token out, so that the request cannot end up in a log with it. */
    @Override
    public String toString() {
        return "GitImportRequestDTO[repositoryUrl=%s, branch=%s, path=%s, token=%s]"
                .formatted(repositoryUrl, branch, path, token == null ? null : "***");
    }
}
