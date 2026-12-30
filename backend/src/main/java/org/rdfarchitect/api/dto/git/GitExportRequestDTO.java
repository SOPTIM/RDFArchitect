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

/**
 * Where and how to commit a workspace to Git.
 *
 * @param repositoryUrl the https or http clone URL of the repository, without credentials
 * @param branch an existing branch, empty for the default branch of the repository
 * @param path the folder in the repository, empty for the repository root
 * @param fileName the name of the workspace file, empty for the name of the workspace
 * @param message the commit message, empty for a generated one
 * @param authorName the author of the commit, empty together with the email for RDFArchitect
 * @param authorEmail the email address of the author
 * @param replaceDivergedFiles whether to replace RDFS files whose changes the workspace does not
 *     contain
 * @param separateReformatCommit whether all schema files with another layout than RDFArchitect
 *     writes are first reformatted in a commit of their own, also unchanged ones; {@code null}
 *     refuses the export if a changed file has another layout
 * @param keepLicenseText whether reformatted files keep the comments at their top, {@code null} for
 *     yes
 * @param token an access token with write access to the repository
 */
public record GitExportRequestDTO(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String repositoryUrl,
        String branch,
        String path,
        String fileName,
        String message,
        String authorName,
        String authorEmail,
        Boolean replaceDivergedFiles,
        Boolean separateReformatCommit,
        Boolean keepLicenseText,
        @Schema(format = "password") String token) {

    /** Leaves out the token and the author, so that they cannot end up in a log. */
    @Override
    public String toString() {
        return "GitExportRequestDTO[repositoryUrl=%s, branch=%s, path=%s, fileName=%s, token=%s]"
                .formatted(repositoryUrl, branch, path, fileName, token == null ? null : "***");
    }
}
