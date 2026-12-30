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
import org.apache.commons.lang3.ArrayUtils;
import org.apache.jena.graph.Graph;
import org.apache.jena.riot.Lang;
import org.apache.jena.shared.JenaException;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.api.dto.git.GitExportRequestDTO;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.PortableFileNames;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.rdf.SchemaSerializer;
import org.rdfarchitect.services.git.GitSchemaFiles;
import org.rdfarchitect.services.git.GitSchemaFiles.Difference;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
    private final GitExportRequestDTO request;

    /** The names of the schemas in ZIP archives and in files of formats that are not written. */
    private final Set<String> readOnlySchemas = new HashSet<>();

    private final List<GitFile> files = new ArrayList<>();
    private final List<GitFile> unchanged = new ArrayList<>();
    private final List<GitFile> reformatted = new ArrayList<>();
    private final List<GitFile> reformattedUnchanged = new ArrayList<>();
    private final List<String> diverged = new ArrayList<>();
    private final List<String> notComparable = new ArrayList<>();
    private final List<String> notices = new ArrayList<>();
    private boolean licenseTextFound;

    /**
     * @param folder the files directly in the folder
     * @param baseSchemas the schemas of the workspace file in the folder, or {@code null} if there
     *     is none. An RDFS file that differs from them was changed by others.
     * @param mayReplace whether the workspace comes from the newest commit of the folder
     * @param request the choices of the user about files that are replaced
     */
    GitSchemaExport(
            List<GitFile> folder,
            Map<String, Graph> baseSchemas,
            boolean mayReplace,
            GitExportRequestDTO request) {
        this.existing = new GitSchemaFiles(folder);
        this.existingNames = folder.stream().map(GitFile::name).toList();
        this.baseSchemas = baseSchemas;
        this.mayReplace = mayReplace;
        this.request = request;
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

    /**
     * Returns the files that had another layout, with their content from Git in the layout of
     * RDFArchitect. Empty if no changed file had another layout.
     */
    List<GitFile> reformattedFiles() {
        return Stream.concat(reformatted.stream(), reformattedUnchanged.stream()).toList();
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
     * @throws GitImportException if a schema matches several files, a file differs that must not be
     *     replaced, or the user has to confirm the changes first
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
        if (!reformatted.isEmpty()) {
            unchanged.forEach(file -> reformat(file, reformattedUnchanged));
        }
        checkConfirmed();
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

    private void checkConfirmed() {
        var replaces = !diverged.isEmpty() && !Boolean.TRUE.equals(request.replaceDivergedFiles());
        var reformats = !reformatted.isEmpty() && request.separateReformatCommit() == null;
        if (!replaces && !reformats) {
            return;
        }
        var refusal =
                new GitImportException(
                        Problem.CONFIRMATION_REQUIRED,
                        "The export replaces schema files that others changed or that are formatted differently. Confirm this first.");
        refusal.getBody().setProperty("divergedFiles", List.copyOf(diverged));
        refusal.getBody().setProperty("reformattedFiles", names(reformatted));
        refusal.getBody().setProperty("reformattedUnchangedFiles", names(reformattedUnchanged));
        refusal.getBody().setProperty("licenseTextFound", licenseTextFound);
        throw refusal;
    }

    private static List<String> names(List<GitFile> files) {
        return files.stream().map(GitFile::name).toList();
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
            files.add(write(name, Lang.RDFXML, schema, prefixes, ""));
            return;
        }
        var file = matches.getFirst();
        var difference = GitSchemaFiles.compareIgnoringCommentTypes(schema, file);
        if (difference == Difference.NOT_COMPARABLE) {
            notComparable.add(file.name());
        } else if (isSame(difference)) {
            unchanged.add(file);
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
        var licenseText = reformat(file, reformatted);
        files.add(
                write(
                        file.name(),
                        RDFFileLanguages.of(file.name()),
                        schema,
                        difference == Difference.UNREADABLE
                                ? prefixes
                                : prefixesFor(file, schema, prefixes),
                        licenseText));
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

    /**
     * Adds the file in the layout of RDFArchitect to the list if it has another one.
     *
     * @return the license text the file is written with
     */
    private String reformat(GitFile file, List<GitFile> target) {
        var licenseText = SchemaFileLayout.licenseText(file);
        if (hasOtherLayout(file, licenseText)) {
            licenseTextFound |= !licenseText.isEmpty();
            if (Boolean.FALSE.equals(request.keepLicenseText())) {
                licenseText = "";
            }
            target.add(rewrite(file, licenseText));
        }
        return licenseText;
    }

    /** Files that cannot be rewritten without the change do not count. */
    private static boolean hasOtherLayout(GitFile file, String licenseText) {
        try {
            return !SchemaFileLayout.hasSameLines(file, rewrite(file, licenseText));
        } catch (RuntimeException _) {
            return false;
        }
    }

    private static GitFile rewrite(GitFile file, String licenseText) {
        var graph = GitSchemaFiles.read(file);
        return write(
                file.name(),
                RDFFileLanguages.of(file.name()),
                graph,
                graph.getPrefixMapping(),
                licenseText);
    }

    /** Graphs that cannot be compared have the same values, so an edit is very unlikely. */
    private static boolean isSame(Difference difference) {
        return difference == Difference.NONE
                || difference == Difference.PACKAGE_PREFIX
                || difference == Difference.NOT_COMPARABLE;
    }

    private static GitFile write(
            String name, Lang lang, Graph schema, PrefixMapping prefixes, String licenseText) {
        var copy = SchemaSerializer.copyForExport(schema, prefixes, lang);
        try {
            var content = SchemaSerializer.write(copy, lang).toByteArray();
            return new GitFile(
                    name, ArrayUtils.addAll(licenseText.getBytes(StandardCharsets.UTF_8), content));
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
