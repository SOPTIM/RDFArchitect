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

package org.rdfarchitect.services.git.exporting;

import org.apache.commons.io.FileUtils;
import org.apache.jena.graph.Graph;
import org.apache.jena.riot.Lang;
import org.apache.jena.shared.JenaException;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.PortableFileNames;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.rdf.SchemaSerializer;
import org.rdfarchitect.services.git.GitSchemaFiles;
import org.rdfarchitect.services.git.GitSchemaFiles.Difference;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Decides which RDFS files of a Git folder an export writes, and creates them. */
final class GitSchemaExport {

    private static final String NEW_FILE_EXTENSION = ".rdf";

    private final GitSchemaFiles existing;
    private final List<String> existingNames;
    private final Map<String, Graph> baseSchemas;
    private final boolean mayReplace;
    private final boolean replaceDiverged;

    /** The names of the schemas in ZIP archives and in files of formats that are not written. */
    private final Set<String> readOnlySchemas = new HashSet<>();

    private final List<GitFile> files = new ArrayList<>();
    private final List<String> diverged = new ArrayList<>();
    private final List<String> notComparable = new ArrayList<>();
    private final List<String> notices = new ArrayList<>();

    /**
     * @param folder the files directly in the folder
     * @param baseSchemas the schemas of the workspace file in the folder, or {@code null} if there
     *     is none. An RDFS file that differs from them was changed by others.
     * @param mayReplace whether the workspace comes from the newest commit of the folder
     * @param replaceDiverged whether the user agreed to replace files changed by others
     */
    GitSchemaExport(
            List<GitFile> folder,
            Map<String, Graph> baseSchemas,
            boolean mayReplace,
            boolean replaceDiverged) {
        this.existing = new GitSchemaFiles(folder);
        this.existingNames = folder.stream().map(GitFile::name).toList();
        this.baseSchemas = baseSchemas;
        this.mayReplace = mayReplace;
        this.replaceDiverged = replaceDiverged;
        folder.stream().filter(file -> GitFile.isArchive(file.name())).forEach(this::readArchive);
        folder.stream()
                .map(GitFile::name)
                .filter(GitSchemaFiles::isReadOnlyFile)
                .map(GitSchemaFiles::schemaNameOf)
                .forEach(readOnlySchemas::add);
    }

    /** Returns the new and changed RDFS files. */
    List<GitFile> files() {
        return files;
    }

    /** Returns what the user has to know about files that were left as they are. */
    List<String> notices() {
        return notices;
    }

    /**
     * Collects the files for all schemas of the workspace.
     *
     * @param schemas the schemas by name
     * @param prefixes the prefixes of the workspace
     * @throws GitImportException if a schema matches several files, or a file differs that must not
     *     be replaced
     */
    void collect(Map<String, Graph> schemas, PrefixMapping prefixes) {
        var unused = new ArrayList<>(existing.names());
        var readOnly = new ArrayList<String>();
        for (var name : schemas.keySet().stream().sorted().toList()) {
            var matches = existing.of(name);
            if (matches.isEmpty() && readOnlySchemas.contains(name)) {
                readOnly.add(name);
                continue;
            }
            collect(name, schemas.get(name), prefixes, matches);
            matches.forEach(file -> unused.remove(file.name()));
        }
        if (!diverged.isEmpty() && !replaceDiverged) {
            var refusal =
                    new GitImportException(
                            Problem.DIVERGED_FILES,
                            "These schema files do not match the .rdfa file in Git: %s. The export would replace them with the state of this workspace."
                                    .formatted(String.join(", ", diverged)));
            refusal.getBody().setProperty("files", List.copyOf(diverged));
            throw refusal;
        }
        if (!readOnly.isEmpty()) {
            notices.add(
                    "ZIP archives and files in formats such as JSON-LD, TriG and SHACL Compact are not updated. They contain: %s."
                            .formatted(String.join(", ", readOnly)));
        }
        if (!notComparable.isEmpty()) {
            notices.add(
                    "These files have too many blank nodes to compare them exactly and were not changed: %s."
                            .formatted(String.join(", ", notComparable)));
        }
        if (!unused.isEmpty()) {
            unused.sort(Comparator.naturalOrder());
            notices.add(
                    "These files belong to no schema of the workspace and were not changed: %s."
                            .formatted(String.join(", ", unused)));
        }
    }

    private void collect(
            String schemaName, Graph schema, PrefixMapping prefixes, List<GitFile> matches) {
        if (matches.size() > 1) {
            throw new GitImportException(
                    Problem.AMBIGUOUS_SCHEMA_FILE,
                    "Several files in the folder match the schema \"%s\": %s. Choose another folder or remove all but one."
                            .formatted(
                                    schemaName,
                                    String.join(
                                            ", ", matches.stream().map(GitFile::name).toList())));
        }
        if (matches.isEmpty()) {
            var name = schemaName + NEW_FILE_EXTENSION;
            if (!PortableFileNames.isPortable(name)) {
                throw new GitImportException(
                        Problem.INVALID_PATH,
                        "Windows does not allow the file name \"%s\". Rename the schema \"%s\"."
                                .formatted(name, schemaName));
            }
            // Windows and macOS keep only one of two such files.
            if (Stream.concat(existingNames.stream(), files.stream().map(GitFile::name))
                    .anyMatch(name::equalsIgnoreCase)) {
                throw new GitImportException(
                        Problem.AMBIGUOUS_SCHEMA_FILE,
                        "The name of another file or schema differs from \"%s\" only in upper and lower case. Rename one of them."
                                .formatted(name));
            }
            files.add(write(name, Lang.RDFXML, schema, prefixes));
            return;
        }
        var file = matches.getFirst();
        var difference = GitSchemaFiles.compareIgnoringCommentTypes(schema, file);
        if (difference == Difference.NOT_COMPARABLE) {
            notComparable.add(file.name());
        }
        if (isSame(difference)) {
            return;
        }
        if (!mayReplace) {
            throw new GitImportException(
                    Problem.FILE_EXISTS,
                    "The file \"%s\" differs from the schema, and the workspace does not come from the newest commit of this folder. Choose another folder or branch, or import the workspace again."
                            .formatted(file.name()));
        }
        if (baseSchemas == null
                && (difference == Difference.UNREADABLE
                        || readOnlySchemas.contains(schemaName)
                        || existing.sharesSchemaName(schemaName))) {
            throw new GitImportException(
                    Problem.AMBIGUOUS_SCHEMA_FILE,
                    "The file \"%s\" may not belong to the schema \"%s\", because it is not readable as RDF or another file or ZIP archive also matches. Choose another folder, or rename or remove files."
                            .formatted(file.name(), schemaName));
        }
        if (baseSchemas != null
                && !(baseSchemas.containsKey(schemaName)
                        && isSame(
                                GitSchemaFiles.compareIgnoringCommentTypes(
                                        baseSchemas.get(schemaName), file)))) {
            diverged.add(file.name());
        }
        files.add(
                write(
                        file.name(),
                        RDFFileLanguages.of(file.name()),
                        schema,
                        difference == Difference.UNREADABLE
                                ? prefixes
                                : prefixesFor(file, schema, prefixes)));
    }

    /**
     * Returns the prefixes of the file. RDF/XML needs one for each property, so those of the
     * workspace are added for properties whose namespace the file does not declare.
     */
    private static PrefixMapping prefixesFor(
            GitFile file, Graph schema, PrefixMapping workspacePrefixes) {
        var prefixes = GitSchemaFiles.read(file).getPrefixMapping();
        schema.stream()
                .map(triple -> triple.getPredicate().getNameSpace())
                .distinct()
                // Every format can write rdf:type without a declared prefix.
                .filter(namespace -> !RDF.getURI().equals(namespace))
                .filter(namespace -> prefixes.getNsURIPrefix(namespace) == null)
                .forEach(
                        namespace -> {
                            var prefix = workspacePrefixes.getNsURIPrefix(namespace);
                            if (prefix != null && prefixes.getNsPrefixURI(prefix) == null) {
                                prefixes.setNsPrefix(prefix, namespace);
                            }
                        });
        return prefixes;
    }

    /** Graphs that cannot be compared have the same values, so an edit is very unlikely. */
    private static boolean isSame(Difference difference) {
        return difference == Difference.NONE
                || difference == Difference.PACKAGE_PREFIX
                || difference == Difference.NOT_COMPARABLE;
    }

    private static GitFile write(String name, Lang lang, Graph schema, PrefixMapping prefixes) {
        var copy = SchemaSerializer.copyForExport(schema, prefixes, lang);
        try {
            return new GitFile(name, SchemaSerializer.write(copy, lang).toByteArray());
        } catch (JenaException e) {
            throw new GitImportException(
                    Problem.SCHEMA_NOT_WRITABLE,
                    "The schema cannot be written to \"%s\". A label or comment may contain a control character that this format does not allow."
                            .formatted(name),
                    e);
        }
    }

    /** Uses a file, because only {@link ZipFile} lists the names without unpacking the content. */
    private void readArchive(GitFile archive) {
        Path copy = null;
        try {
            copy = Files.createTempFile("rdfa-git-export-", ".zip");
            Files.write(copy, archive.content());
            try (var zip = new ZipFile(copy.toFile())) {
                zip.stream()
                        .map(ZipEntry::getName)
                        .map(name -> name.substring(name.lastIndexOf('/') + 1))
                        .filter(
                                name ->
                                        GitSchemaFiles.isSchemaFile(name)
                                                || GitSchemaFiles.isReadOnlyFile(name))
                        .map(GitSchemaFiles::schemaNameOf)
                        .forEach(readOnlySchemas::add);
            }
        } catch (IOException | IllegalArgumentException _) {
            notices.add("Could not read the archive \"%s\".".formatted(archive.name()));
        } finally {
            if (copy != null) {
                FileUtils.deleteQuietly(copy.toFile());
            }
        }
    }
}
