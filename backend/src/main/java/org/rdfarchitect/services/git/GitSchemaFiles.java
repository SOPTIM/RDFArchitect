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

package org.rdfarchitect.services.git;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFLanguages;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.system.ErrorHandlerFactory;
import org.rdfarchitect.database.SchemaNames;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.rdf.graph.GraphComparison;
import org.rdfarchitect.rdf.graph.GraphComparison.Result;
import org.rdfarchitect.rdf.graph.GraphUtils;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.function.UnaryOperator;

/** The RDFS files directly in a Git folder, found by schema name and compared by content. */
public final class GitSchemaFiles {

    /** How a schema of the workspace differs from its file. */
    public enum Difference {
        NONE,
        /** Only the {@code Package_} prefix of package names or labels differs. */
        PACKAGE_PREFIX,
        CONTENT,
        /** The graphs have the same values, but too many blank nodes. */
        NOT_COMPARABLE,
        /** The file is no valid RDF. */
        UNREADABLE
    }

    private final List<GitFile> files;

    /**
     * @param folder the files of the folder; other kinds of files are ignored
     */
    public GitSchemaFiles(List<GitFile> folder) {
        files = folder.stream().filter(file -> isSchemaFile(file.name())).toList();
    }

    /** Returns the names of all RDFS files. */
    public List<String> names() {
        return files.stream().map(GitFile::name).toList();
    }

    /**
     * Returns the files a schema can come from: those named like the schema, otherwise those the
     * import turns into this schema name.
     */
    public List<GitFile> of(String schemaName) {
        var exact = files.stream().filter(file -> stem(file.name()).equals(schemaName)).toList();
        return exact.isEmpty()
                ? files.stream()
                        .filter(file -> schemaNameOf(file.name()).equals(schemaName))
                        .toList()
                : exact;
    }

    /** Returns whether the import derives the same schema name from several files. */
    public boolean sharesSchemaName(String schemaName) {
        return files.stream().filter(file -> schemaNameOf(file.name()).equals(schemaName)).count()
                > 1;
    }

    /** Returns the schema name the import derives from the name of an RDFS file. */
    public static String schemaNameOf(String fileName) {
        return SchemaNames.fromFileName(stem(fileName), "");
    }

    public static boolean isSchemaFile(String fileName) {
        var lang = RDFFileLanguages.of(fileName);
        return lang != null
                && RDFLanguages.isTriples(lang)
                && !RDFLanguages.isQuads(lang)
                // It cannot express every statement of a schema.
                && !Lang.SHACLC.equals(lang);
    }

    /**
     * Returns whether the file is imported but not written, because its format holds several graphs
     * or not every statement.
     */
    public static boolean isReadOnlyFile(String fileName) {
        var lang = RDFFileLanguages.of(fileName);
        return lang != null
                // Jena also knows formats without graphs, such as CSV.
                && (RDFLanguages.isTriples(lang) || RDFLanguages.isQuads(lang))
                && !isSchemaFile(fileName);
    }

    private static String stem(String fileName) {
        return fileName.substring(0, fileName.lastIndexOf('.'));
    }

    /**
     * Reads an RDFS file with its prefixes.
     *
     * @throws RuntimeException if the file is no valid RDF
     */
    public static Graph read(GitFile file) {
        return RDFParser.source(new ByteArrayInputStream(file.content()))
                .lang(RDFFileLanguages.of(file.name()))
                .errorHandler(ErrorHandlerFactory.errorHandlerNoLogging)
                .toGraph();
    }

    /** Compares a schema of the workspace, with its internal UUIDs, to a file. */
    public static Difference compare(Graph schema, GitFile file) {
        return compare(schema, file, UnaryOperator.identity());
    }

    /**
     * Compares like {@link #compare(Graph, GitFile)}, but ignores the language tags and datatypes
     * of comments, because a workspace does not keep them.
     */
    public static Difference compareIgnoringCommentTypes(Graph schema, GitFile file) {
        return compare(schema, file, GraphUtils::plainComment);
    }

    private static Difference compare(
            Graph schema, GitFile file, UnaryOperator<Node> commentTransform) {
        Graph external;
        try {
            external = read(file);
        } catch (RuntimeException _) {
            return Difference.UNREADABLE;
        }

        var saved = CIMModifyingUtils.copyWithoutInternalStatements(schema);
        GraphUtils.removeUUIDs(saved);
        GraphUtils.mapComments(saved, commentTransform);
        GraphUtils.mapComments(external, commentTransform);
        var size = saved.size();
        if (size != external.size()) {
            return Difference.CONTENT;
        }
        var result = GraphComparison.compare(saved, external);
        if (result == Result.SAME) {
            return Difference.NONE;
        }
        if (result == Result.UNDECIDED) {
            return Difference.NOT_COMPARABLE;
        }
        GraphUtils.mapComments(saved, GraphUtils::commentForComparison);
        GraphUtils.mapComments(external, GraphUtils::commentForComparison);
        if (matches(saved, external, size)) {
            return Difference.NONE;
        }
        return onlyPackagePrefixDiffers(saved, external, size)
                ? Difference.PACKAGE_PREFIX
                : Difference.CONTENT;
    }

    private static boolean onlyPackagePrefixDiffers(Graph saved, Graph external, int size) {
        var savedSubjects = countSubjects(saved);
        var externalSubjects = countSubjects(external);
        try {
            // A CGMES package can have the prefix in its IRI but not in its label.
            CIMModifyingUtils.standardizePackagePrefix(saved, false);
            CIMModifyingUtils.standardizePackagePrefix(external, false);
        } catch (RuntimeException _) {
            // An invalid package cannot explain away the difference.
            return false;
        }
        // Two packages can have the same name without the prefix.
        return countSubjects(saved) == savedSubjects
                && countSubjects(external) == externalSubjects
                && matches(saved, external, size);
    }

    private static long countSubjects(Graph graph) {
        return graph.stream().map(Triple::getSubject).distinct().count();
    }

    // Rewriting comments or package IRIs can collapse distinct triples.
    private static boolean matches(Graph saved, Graph external, int size) {
        return saved.size() == size
                && external.size() == size
                && GraphComparison.compare(saved, external) == Result.SAME;
    }
}
