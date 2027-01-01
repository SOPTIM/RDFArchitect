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

package org.rdfarchitect.services.shacl.files;

import org.rdfarchitect.api.dto.shacl.ReplacedRevisionDTO;
import org.rdfarchitect.database.ConstraintsFile;

import java.util.List;

public interface ImportConstraintsFilesUseCase {

    /**
     * An uploaded file.
     *
     * @param fileName the upload's file name; a path in it is dropped
     * @param content the upload's bytes
     */
    record Upload(String fileName, byte[] content) {}

    /**
     * Imports uploaded files as constraints files in one change, all of them or none. The extension
     * tells the format: Turtle is stored as written without a byte order mark; RDF/XML and
     * N-Triples are stored as Turtle under the upload's base name with {@code .ttl}. A name that is
     * not allowed is made valid, see {@link org.rdfarchitect.database.SchemaNames#fromFileName}.
     * Turtle that does not parse is stored with its parse error.
     *
     * @param workspaceName the workspace
     * @param uploads the files to import
     * @param replaced the files whose text the upload of the same name replaces, each with the name
     *     and the revision it has to have
     * @return the created and replaced files, in the order of the uploads
     * @throws org.rdfarchitect.exception.database.ConstraintsFilesRefusedException if an upload has
     *     an extension other than {@code .ttl}, {@code .rdf}, {@code .xml}, {@code .owl} and {@code
     *     .nt}, is RDF/XML or N-Triples that does not parse, is Turtle or N-Triples that is not
     *     UTF-8, or would be stored under the same name as another upload
     * @throws org.rdfarchitect.exception.database.ConstraintsFileNamesTakenException if files that
     *     are not in {@code replaced} hold names of uploads
     * @throws org.rdfarchitect.exception.database.RevisionMismatchException if a file to replace
     *     has another name or revision, does not hold the name of an upload or does not exist
     */
    List<ConstraintsFile> importConstraintsFiles(
            String workspaceName, List<Upload> uploads, List<ReplacedRevisionDTO> replaced);
}
