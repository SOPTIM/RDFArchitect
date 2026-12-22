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

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** The way to Git repositories. */
public interface GitRepositoryPort {

    /**
     * Reads the files directly in a folder of a branch, without the files in its subfolders.
     *
     * @param source the repository, branch and folder; an empty branch stands for the default
     *     branch of the repository
     * @param credentials the credentials for a private repository
     * @param fileNameFilter which files to read, by file name
     * @param cancelled tells whether the caller no longer wants the files; reading stops then
     * @return the files with the branch and commit they were read from
     * @throws GitImportException if the repository, the branch or the folder cannot be read, or
     *     reading takes longer or downloads more than the adapter allows
     * @throws java.util.concurrent.CancellationException if reading stopped because {@code
     *     cancelled} said so
     */
    GitFolder readFolder(
            GitSource source,
            GitCredentials credentials,
            Predicate<String> fileNameFilter,
            BooleanSupplier cancelled);
}
