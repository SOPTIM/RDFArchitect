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
import org.apache.jena.query.ReadWrite;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.services.git.GitSchemaFiles;
import org.rdfarchitect.services.update.graph.ImportIntoNewWorkspaceUseCase.SourceReport;

import java.util.ArrayList;
import java.util.List;

/** Compares each saved schema with its RDFS export in the same Git folder. */
final class GitSchemaComparison {

    private final GitSchemaFiles files;

    GitSchemaComparison(List<GitFile> folder) {
        files = new GitSchemaFiles(folder);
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
        var matches = files.of(schemaName);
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
        switch (GitSchemaFiles.compare(schema, file)) {
            case NONE -> {}
            case PACKAGE_PREFIX ->
                    report.info()
                            .add(
                                    "\"%s\" differs only in the use of the Package_ prefix."
                                            .formatted(file.name()));
            case CONTENT ->
                    report.warnings()
                            .add("\"%s\" differs from the saved workspace.".formatted(file.name()));
            case NOT_COMPARABLE ->
                    report.warnings()
                            .add(
                                    "\"%s\" could not be compared with the saved workspace, because it has too many blank nodes."
                                            .formatted(file.name()));
            case UNREADABLE ->
                    report.warnings().add("Could not read \"%s\".".formatted(file.name()));
        }
    }
}
