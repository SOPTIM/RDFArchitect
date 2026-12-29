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

package org.rdfarchitect.services.git.importing;

import org.rdfarchitect.git.GitCredentials;

import java.util.UUID;

/**
 * What to import a workspace from, as the user entered it.
 *
 * @param repositoryUrl the https or http clone URL of the repository, not yet checked
 * @param branch the branch to import, empty or {@code null} for the default branch
 * @param path the folder in the repository, empty or {@code null} for the repository root
 * @param previewId optional session preview to import
 * @param credentials the access token for a private repository
 */
public record GitImportRequest(
        String repositoryUrl,
        String branch,
        String path,
        GitCredentials credentials,
        UUID previewId) {}
