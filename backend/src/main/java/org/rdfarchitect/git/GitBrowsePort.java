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

package org.rdfarchitect.git;

import org.rdfarchitect.exception.git.GitImportException;

import java.net.URI;
import java.util.List;
import java.util.function.BooleanSupplier;

public interface GitBrowsePort {
    /**
     * Lists remote branches without fetching their contents.
     *
     * @param url checked repository URL
     * @param credentials access to the repository
     * @param cancelled tells whether the result is no longer needed; closes the connection then
     * @return branches and the default branch, if advertised
     * @throws GitImportException if the remote cannot be read or exceeds the time or size limit
     * @throws java.util.concurrent.CancellationException if the caller cancelled
     */
    GitBranches listBranches(URI url, GitCredentials credentials, BooleanSupplier cancelled);

    record GitBranches(List<String> branches, String defaultBranch) {}
}
