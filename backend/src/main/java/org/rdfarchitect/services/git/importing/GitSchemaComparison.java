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

package org.rdfarchitect.services.git.importing;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.RDFLanguages;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.system.ErrorHandlerFactory;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.rdf.graph.GraphComparison;
import org.rdfarchitect.rdf.graph.GraphComparison.Result;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceReport;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Compares each saved schema with its RDFS export in the same Git folder. */
final class GitSchemaComparison {

    private final Map<String, List<GitFile>> filesBySchema;

    GitSchemaComparison(List<GitFile> files) {
        filesBySchema =
                files.stream()
                        .filter(GitSchemaComparison::isSchemaFile)
                        .collect(Collectors.groupingBy(GitSchemaComparison::stem));
    }

    private static boolean isSchemaFile(GitFile file) {
        var lang = RDFFileLanguages.of(file.name());
        return lang != null && RDFLanguages.isTriples(lang) && !RDFLanguages.isQuads(lang);
    }

    private static String stem(GitFile file) {
        var name = file.name();
        return name.substring(0, name.lastIndexOf('.'));
    }

    SourceReport compare(DatabasePort database, String workspaceName) {
        var report = new SourceReport(new ArrayList<>(), new ArrayList<>());
        try (var tx = database.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (var name : tx.schemaNames()) {
                compare(name, tx.graph(name).getRdfGraph(), report);
            }
        }
        return report;
    }

    private void compare(String schemaName, Graph schema, SourceReport report) {
        var matches = filesBySchema.getOrDefault(schemaName, List.of());
        if (matches.isEmpty()) {
            report.warnings()
                    .add("No RDFS file was found for schema \"%s\".".formatted(schemaName));
            return;
        }
        if (matches.size() > 1) {
            report.warnings().add("Multiple RDFS files match schema \"%s\".".formatted(schemaName));
            return;
        }
        var file = matches.getFirst();
        Graph external;
        try {
            external =
                    RDFParser.source(new ByteArrayInputStream(file.content()))
                            .lang(RDFFileLanguages.of(file.name()))
                            .errorHandler(ErrorHandlerFactory.errorHandlerNoLogging)
                            .toGraph();
        } catch (RuntimeException _) {
            report.warnings().add("Could not read \"%s\".".formatted(file.name()));
            return;
        }

        var saved = CIMModifyingUtils.copyWithoutInternalStatements(schema);
        GraphUtils.removeUUIDs(saved);
        var size = saved.size();
        if (size == external.size()) {
            var result = GraphComparison.compare(saved, external);
            if (result == Result.SAME) {
                return;
            }
            if (result == Result.UNDECIDED) {
                report.warnings()
                        .add(
                                "\"%s\" could not be compared with the saved workspace, because it has too many blank nodes."
                                        .formatted(file.name()));
                return;
            }
            GraphUtils.mapComments(saved, GraphUtils::commentForComparison);
            GraphUtils.mapComments(external, GraphUtils::commentForComparison);
            if (matches(saved, external, size)) {
                return;
            }
            if (onlyPackagePrefixDiffers(saved, external, size)) {
                report.info()
                        .add(
                                "\"%s\" differs only in the use of the Package_ prefix."
                                        .formatted(file.name()));
                return;
            }
        }
        report.warnings().add("\"%s\" differs from the saved workspace.".formatted(file.name()));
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
