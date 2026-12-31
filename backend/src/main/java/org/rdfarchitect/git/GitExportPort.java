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

import java.util.List;

/** Writes to Git repositories. */
public interface GitExportPort {

    /**
     * Fetches the newest commit of a branch to build on.
     *
     * @param target the repository, branch and folder; an empty branch stands for the default
     *     branch of the repository
     * @param credentials the credentials with write access to the repository
     * @return the fetched state, owned by the caller
     * @throws GitImportException if the repository or branch cannot be read or a limit is exceeded
     */
    GitCheckout checkOut(GitSource target, GitCredentials credentials);

    /** The newest commit of a branch, with one folder to write to. */
    interface GitCheckout extends AutoCloseable {

        /**
         * Reads the files directly in the folder that an import could use.
         *
         * @return the folder as it is in the fetched commit, without files if it does not exist
         * @throws GitImportException if the files cannot be read or are larger than allowed
         */
        GitFolder folder();

        /**
         * Commits files to the folder in one commit and pushes it. Replaces existing files, creates
         * missing folders and leaves everything else as it is.
         *
         * @param files the files to write
         * @param message the commit message
         * @param author the author and committer of the commit
         * @return the full id of the new commit
         * @throws GitImportException if Git does not allow a path, a limit is exceeded, the branch
         *     moved since it was fetched or the Git host refuses the push
         */
        String commitAndPush(List<GitFile> files, String message, GitAuthor author);

        /** Deletes the fetched files. */
        @Override
        void close();
    }
}
