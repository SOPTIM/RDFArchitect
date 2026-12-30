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

import org.rdfarchitect.database.ConstraintsFile;

import java.util.UUID;

public interface ImportConstraintsFileUseCase {

    /**
     * Imports an uploaded file as a constraints file. The extension tells the format: Turtle is
     * stored as written without a byte order mark; RDF/XML and N-Triples are stored as Turtle under
     * the upload's base name with {@code .ttl}. A name that is not allowed is made valid, see
     * {@link org.rdfarchitect.database.SchemaNames#fromFileName}. With {@code replaceFileId}, the
     * upload replaces the text of that file instead. Turtle that does not parse is stored with its
     * parse error.
     *
     * @param workspaceName the workspace
     * @param fileName the upload's file name; a path in it is dropped
     * @param content the upload's bytes
     * @param replaceFileId the file to replace, or {@code null} to create one
     * @param replaceRevision the revision the file to replace has to have, given together with
     *     {@code replaceFileId}
     * @return the created or replaced file
     * @throws org.springframework.web.server.ResponseStatusException with 415 for an extension
     *     other than {@code .ttl}, {@code .rdf}, {@code .xml}, {@code .owl} and {@code .nt}, or
     *     with 400 for RDF/XML or N-Triples that does not parse, for Turtle or N-Triples that is
     *     not UTF-8, or for only one of {@code replaceFileId} and {@code replaceRevision}
     * @throws org.rdfarchitect.exception.database.ConstraintsFileNameTakenException if another file
     *     holds the name, or the file to replace has another name
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the file to replace
     *     does not exist
     * @throws org.rdfarchitect.exception.database.RevisionMismatchException if the file to replace
     *     has another revision
     */
    ConstraintsFile importConstraintsFile(
            String workspaceName,
            String fileName,
            byte[] content,
            UUID replaceFileId,
            String replaceRevision);
}
