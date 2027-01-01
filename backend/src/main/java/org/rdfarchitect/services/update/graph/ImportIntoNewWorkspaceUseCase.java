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

package org.rdfarchitect.services.update.graph;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

public interface ImportIntoNewWorkspaceUseCase {

    sealed interface ImportSource permits SourceFiles, SourceWorkspace {}

    record SourceReport(List<String> warnings, List<String> info) {}

    /** The callback links the restored workspace to its source and reports the comparison. */
    record SourceWorkspace(MultipartFile archive, Function<String, SourceReport> onWorkspaceKept)
            implements ImportSource {}

    /**
     * The files read from a source.
     *
     * @param files the graph files to import
     * @param onWorkspaceKept called with the workspace name once the import stored a schema or a
     *     constraints file and was not cancelled, before the job reports its end. Not called if the
     *     workspace existed before the job wrote to it
     */
    record SourceFiles(List<MultipartFile> files, Consumer<String> onWorkspaceKept)
            implements ImportSource {}

    /** Reads the files to import, on the job's thread. */
    @FunctionalInterface
    interface FileSource {

        /**
         * Reads the files.
         *
         * @param cancelled tells whether the job was cancelled; a long read should stop then
         * @return the saved workspace or the graph files to import
         * @throws java.util.concurrent.CancellationException if reading stopped because the job was
         *     cancelled
         * @throws org.springframework.web.server.ResponseStatusException with a 4xx status if the
         *     files cannot be read for a reason the user can act on; its reason becomes the error
         *     message of the job
         */
        ImportSource read(BooleanSupplier cancelled);
    }

    /**
     * Starts a job to import a saved workspace or individual graph files into a new workspace. A
     * saved workspace is imported atomically. Individual graph files are kept only if the import
     * stores at least one schema or constraints file and completes without cancellation.
     *
     * @param workspaceName the name of the new workspace, which must not exist yet
     * @param source reads the files while the job is in the state {@code READING_SOURCE}
     * @return the id of the started job, followed like the job of any other import
     * @throws org.rdfarchitect.exception.database.ResourceConflictException if the session already
     *     runs an import
     */
    UUID startImportIntoNewWorkspace(String workspaceName, FileSource source);
}
