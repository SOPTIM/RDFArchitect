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

package org.rdfarchitect.services.archive;

import org.rdfarchitect.models.git.GitLink;

/** The Git link of a workspace as it is stored in the manifest. */
public record ArchivedGitLink(String repositoryUrl, String branch, String path, String commitId) {

    /** Returns the stored form of a Git link, or {@code null} if there is none. */
    public static ArchivedGitLink of(GitLink gitLink) {
        if (gitLink == null) {
            return null;
        }
        return new ArchivedGitLink(
                gitLink.repositoryUrl(), gitLink.branch(), gitLink.path(), gitLink.commitId());
    }

    public GitLink toGitLink() {
        return new GitLink(repositoryUrl, branch, path, commitId);
    }
}
