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

package org.rdfarchitect.models.git;

/**
 * The place in a Git repository a workspace was last imported from or exported to. Holds no
 * credentials.
 *
 * @param repositoryUrl the clone URL of the repository, without user name or token
 * @param branch the name of the branch, e.g. {@code main}
 * @param path the folder in the repository, empty for the repository root
 * @param commitId the full id of the commit
 * @param workspaceFileName the workspace file in this revision, or null for a schema import or a
 *     link restored from a portable workspace file
 */
public record GitLink(
        String repositoryUrl,
        String branch,
        String path,
        String commitId,
        String workspaceFileName) {
    public GitLink(String repositoryUrl, String branch, String path, String commitId) {
        this(repositoryUrl, branch, path, commitId, null);
    }
}
