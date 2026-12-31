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

package org.rdfarchitect.services.archive.parts;

import com.fasterxml.jackson.core.type.TypeReference;

import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.RDFWriter;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.SchemaNames;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The constraints files of the workspace: {@code shacl/index.json} lists their ids and names,
 * ordered by name, and {@code shacl/<id>.ttl} holds each stored text. Files of formats 1.0 and 1.1
 * have no {@code shacl/} folder.
 *
 * <p>Those formats hold a graph's custom SHACL in the graph's {@code shacl.ttl} and require that
 * file, so the export writes it empty. The import turns one with triples into a constraints file
 * named {@code <schema>-shacl.ttl}, written as Turtle by Jena, because they do not hold the
 * original text. The name is shortened or numbered where it would be too long or is taken.
 */
public final class ConstraintsFilesPart
        implements WorkspaceFilePart<WorkspaceTransaction, List<ConstraintsFile>> {

    private static final String INDEX = WorkspaceArchiveFormat.CONSTRAINTS_FILES_INDEX;

    private static final String PER_SCHEMA = WorkspaceArchiveFormat.SHACL;

    record Index(List<Entry> files) {}

    record Entry(UUID id, String name) {}

    @Override
    public void write(WorkspaceTransaction source, PartWriter out) {
        out.schemaNames().forEach(schemaName -> out.inSchema(schemaName).writeText(PER_SCHEMA, ""));
        var files =
                source.constraintsFiles().values().stream()
                        .sorted(Comparator.comparing(ConstraintsFile::getName))
                        .toList();
        out.writeJson(
                INDEX,
                new Index(
                        files.stream()
                                .map(file -> new Entry(file.getId(), file.getName()))
                                .toList()));
        files.forEach(
                file ->
                        out.writeText(
                                WorkspaceArchiveFormat.constraintsFileEntry(file.getId()),
                                file.text()));
    }

    @Override
    public List<ConstraintsFile> read(PartReader in) {
        var files = readListed(in);
        var perSchema = readPerSchema(in, files);
        return files == null || perSchema == null
                ? null
                : Stream.concat(files.stream(), perSchema.stream()).toList();
    }

    private static List<ConstraintsFile> readListed(PartReader in) {
        if (!in.has(INDEX) && in.filesIn(WorkspaceArchiveFormat.CONSTRAINTS_FILES).isEmpty()) {
            return List.of();
        }
        var index = in.readJson(INDEX, new TypeReference<Index>() {});
        if (index == null) {
            return null;
        }
        var files = new ArrayList<ConstraintsFile>();
        var listed = new HashSet<String>();
        var names = new HashSet<String>();
        var valid = true;
        for (var entry : index.files()) {
            var path = WorkspaceArchiveFormat.constraintsFileEntry(entry.id());
            if (!listed.add(path)) {
                in.problem(INDEX, "the id " + entry.id() + " is listed twice.");
                valid = false;
            } else if (!SchemaNames.isValid(entry.name()) || !names.add(entry.name())) {
                in.problem(INDEX, "\"" + entry.name() + "\" is not a valid or unique name.");
                valid = false;
            } else {
                var text = in.readText(path);
                if (text == null) {
                    valid = false;
                } else {
                    files.add(new ConstraintsFile(entry.id(), entry.name(), text));
                }
            }
        }
        for (var path : in.filesIn(WorkspaceArchiveFormat.CONSTRAINTS_FILES)) {
            if (path.endsWith(".ttl") && !listed.contains(path)) {
                in.problem(path, "not listed in " + INDEX + ".");
                valid = false;
            }
        }
        return valid ? files : null;
    }

    /**
     * Turns the custom SHACL each graph holds into a file, named apart from the listed files and
     * from each other.
     */
    private static List<ConstraintsFile> readPerSchema(
            PartReader in, List<ConstraintsFile> listed) {
        var taken = new HashSet<String>();
        if (listed != null) {
            listed.forEach(file -> taken.add(file.getName()));
        }
        var files = new ArrayList<ConstraintsFile>();
        var valid = true;
        for (var schemaName : in.schemaNames()) {
            var shacl = in.inSchema(schemaName).readRdf(PER_SCHEMA);
            if (shacl == null) {
                valid = false;
            } else if (!shacl.isEmpty()) {
                var name = SchemaNames.uniqueFileName(schemaName, "-shacl", ".ttl", taken);
                taken.add(name);
                files.add(
                        new ConstraintsFile(
                                UUID.randomUUID(),
                                name,
                                RDFWriter.source(shacl).format(RDFFormat.TURTLE).asString()));
            }
        }
        return valid ? files : null;
    }

    @Override
    public void apply(WorkspaceTransaction target, List<ConstraintsFile> files) {
        files.forEach(file -> target.constraintsFiles().put(file.getId(), file));
    }
}
