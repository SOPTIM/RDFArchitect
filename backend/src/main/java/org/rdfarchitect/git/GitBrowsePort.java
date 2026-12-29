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

    /**
     * Fetches one revision for a preview.
     *
     * @param source repository and branch
     * @param credentials access to the repository
     * @param cancelled signals cancellation
     * @return a temporary snapshot owned by the caller
     * @throws GitImportException if the revision cannot be read
     * @throws java.util.concurrent.CancellationException when cancelled
     */
    GitSnapshot preview(GitSource source, GitCredentials credentials, BooleanSupplier cancelled);

    record GitBranches(List<String> branches, String defaultBranch) {}

    record GitPreview(String commitId, List<Folder> folders) {
        public record Folder(String path, List<String> files, int zipCount) {}
    }

    interface GitSnapshot extends AutoCloseable {
        /**
         * Indexes the fetched revision once before the selection is made.
         *
         * @return folder paths and candidate file names
         * @throws GitImportException if the index cannot be built or names are ambiguous
         * @throws java.util.concurrent.CancellationException when cancelled
         */
        GitPreview index();

        /**
         * Reads import candidates directly in one folder of the indexed revision.
         *
         * @param path repository-relative folder or empty for root; outer slashes are ignored if no
         *     folder has exactly this path
         * @return files and source revision
         * @throws GitImportException if the folder cannot be read
         */
        GitFolder readFolder(String path);

        /**
         * Measures the disk space of the temporary repository.
         *
         * @return the size in bytes
         */
        long size();

        /** Releases the temporary repository. */
        @Override
        void close();
    }
}
