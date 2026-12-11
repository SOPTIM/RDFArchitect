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

package org.rdfarchitect.api.dto;

import org.rdfarchitect.models.git.GitLink;

/**
 * Where a workspace was imported from in Git.
 *
 * @param repositoryUrl the clone URL of the repository
 * @param branch the name of the branch
 * @param path the folder in the repository, empty for the repository root
 * @param commitId the full id of the imported commit
 */
public record GitLinkDTO(String repositoryUrl, String branch, String path, String commitId) {

    /**
     * Returns the DTO of a Git link.
     *
     * @param gitLink the Git link, may be {@code null}
     * @return the DTO, or {@code null} if there is no Git link
     */
    public static GitLinkDTO of(GitLink gitLink) {
        if (gitLink == null) {
            return null;
        }
        return new GitLinkDTO(
                gitLink.repositoryUrl(), gitLink.branch(), gitLink.path(), gitLink.commitId());
    }
}
