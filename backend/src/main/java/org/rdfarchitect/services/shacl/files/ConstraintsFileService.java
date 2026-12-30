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

import lombok.RequiredArgsConstructor;

import org.apache.commons.io.FilenameUtils;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RDFWriter;
import org.apache.jena.riot.system.ErrorHandlerFactory;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.SchemaNames;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.exception.database.ConstraintsFileNameTakenException;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.exception.database.RevisionMismatchException;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ConstraintsFileService
        implements ListConstraintsFilesUseCase,
                CreateConstraintsFileUseCase,
                ImportConstraintsFileUseCase,
                GetConstraintsFileTextUseCase,
                GetConstraintsFileRevisionUseCase,
                ReplaceConstraintsFileTextUseCase,
                RenameConstraintsFileUseCase,
                DeleteConstraintsFileUseCase {

    private static final Set<Lang> IMPORTED_LANGUAGES =
            Set.of(Lang.TURTLE, Lang.RDFXML, Lang.NTRIPLES);

    private static final String BYTE_ORDER_MARK = "\uFEFF";

    private static final String FALL_BACK_NAME = "constraints";

    private final DatabasePort databasePort;

    @Override
    public List<ConstraintsFile> listConstraintsFiles(String workspaceName) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            return transaction.constraintsFiles().values().stream()
                    .sorted(Comparator.comparing(ConstraintsFile::getName))
                    .toList();
        }
    }

    @Override
    public ConstraintsFile createConstraintsFile(String workspaceName, String name, String text) {
        var file =
                new ConstraintsFile(UUID.randomUUID(), name, Objects.requireNonNullElse(text, ""));
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            requireFreeName(transaction, file);
            transaction.constraintsFiles().put(file.getId(), file);
            transaction.commit("Created " + file.getName());
        }
        return file;
    }

    @Override
    public ConstraintsFile importConstraintsFile(
            String workspaceName,
            String fileName,
            byte[] content,
            UUID replaceFileId,
            String replaceRevision) {
        if ((replaceFileId == null) != (replaceRevision == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "replaceFileId and replaceRevision are given together or not at all.");
        }
        var baseName = FilenameUtils.getName(fileName);
        var lang = RDFFileLanguages.of(baseName);
        if (lang == null || !IMPORTED_LANGUAGES.contains(lang)) {
            throw new ResponseStatusException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "'" + baseName + "' is not a Turtle, RDF/XML or N-Triples file.");
        }
        var isTurtle = lang.equals(Lang.TURTLE);
        var imported =
                new ConstraintsFile(
                        UUID.randomUUID(),
                        validName(
                                FilenameUtils.removeExtension(baseName),
                                isTurtle ? "." + FilenameUtils.getExtension(baseName) : ".ttl"),
                        isTurtle ? turtleText(content) : asTurtle(content, lang));
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            if (replaceFileId == null) {
                requireFreeName(transaction, imported);
                transaction.constraintsFiles().put(imported.getId(), imported);
                transaction.commit("Created " + imported.getName());
                return imported;
            }
            var current = find(transaction, replaceFileId);
            if (!current.getName().equals(imported.getName())) {
                throw new ConstraintsFileNameTakenException(
                        current,
                        "'%s' cannot replace '%s'."
                                .formatted(imported.getName(), current.getName()));
            }
            return replace(transaction, current, replaceRevision, imported.parsedText());
        }
    }

    @Override
    public ConstraintsFile getConstraintsFile(String workspaceName, UUID fileId) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            return find(transaction, fileId);
        }
    }

    @Override
    public ConstraintsFile getConstraintsFileRevision(
            String workspaceName, UUID fileId, String revision) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            var file = transaction.retainedConstraintsFile(fileId, revision);
            if (file == null) {
                throw new ResourceNotFoundException(
                        "The history does not hold revision %s of the constraints file %s."
                                .formatted(revision, fileId));
            }
            return file;
        }
    }

    @Override
    public ConstraintsFile replaceConstraintsFileText(
            String workspaceName, UUID fileId, String expectedRevision, String text) {
        // Parsed before the workspace is locked, because a large file takes a while.
        var parsed = ConstraintsFile.ParsedText.of(text);
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            return replace(transaction, find(transaction, fileId), expectedRevision, parsed);
        }
    }

    @Override
    public ConstraintsFile renameConstraintsFile(
            String workspaceName, UUID fileId, String newName) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var current = find(transaction, fileId);
            var renamed = current.withName(newName);
            requireFreeName(transaction, renamed);
            transaction.constraintsFiles().put(fileId, renamed);
            transaction.commit("Renamed " + current.getName() + " to " + renamed.getName());
            return renamed;
        }
    }

    @Override
    public void deleteConstraintsFile(String workspaceName, UUID fileId) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var current = find(transaction, fileId);
            transaction.constraintsFiles().remove(fileId);
            transaction.commit("Deleted " + current.getName());
        }
    }

    private static ConstraintsFile replace(
            WorkspaceTransaction transaction,
            ConstraintsFile current,
            String expectedRevision,
            ConstraintsFile.ParsedText text) {
        if (expectedRevision != null && !expectedRevision.equals(current.getRevision())) {
            throw new RevisionMismatchException(
                    "'%s' has changed since revision %s."
                            .formatted(current.getName(), expectedRevision));
        }
        var changed = new ConstraintsFile(current.getId(), current.getName(), text);
        transaction.constraintsFiles().put(changed.getId(), changed);
        transaction.commit("Changed " + changed.getName());
        return changed;
    }

    private static ConstraintsFile find(WorkspaceTransaction transaction, UUID fileId) {
        var file = transaction.constraintsFiles().get(fileId);
        if (file == null) {
            throw new ResourceNotFoundException(
                    "The constraints file " + fileId + " does not exist.");
        }
        return file;
    }

    /** Checks that no other file holds the name of {@code file}. */
    private static void requireFreeName(WorkspaceTransaction transaction, ConstraintsFile file) {
        transaction.constraintsFiles().values().stream()
                .filter(other -> !other.getId().equals(file.getId()))
                .filter(other -> other.getName().equals(file.getName()))
                .findFirst()
                .ifPresent(
                        holder -> {
                            throw new ConstraintsFileNameTakenException(
                                    holder,
                                    "A constraints file named '"
                                            + holder.getName()
                                            + "' already exists.");
                        });
    }

    /** Returns the name an upload is stored under, made valid as the schema import does. */
    private static String validName(String baseName, String extension) {
        return SchemaNames.uniqueFileName(
                SchemaNames.fromFileName(baseName, FALL_BACK_NAME), "", extension, Set.of());
    }

    private static String turtleText(byte[] content) {
        var text = ConstraintsFile.decodeUtf8(content);
        if (text == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A Turtle file has to be UTF-8.");
        }
        return text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text;
    }

    private static String asTurtle(byte[] content, Lang lang) {
        if (lang.equals(Lang.NTRIPLES) && ConstraintsFile.decodeUtf8(content) == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "An N-Triples file has to be UTF-8.");
        }
        try {
            var graph =
                    RDFParser.source(new ByteArrayInputStream(content))
                            .lang(lang)
                            .resolver(ConstraintsFile.iriResolver())
                            .errorHandler(ErrorHandlerFactory.errorHandlerExceptionOnError())
                            .toGraph();
            return RDFWriter.source(graph).format(RDFFormat.TURTLE).asString();
        } catch (RuntimeException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, ConstraintsFile.parseFailure(e));
        }
    }
}
