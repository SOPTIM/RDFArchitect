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

import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationAnnotation;
import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationApi;
import de.soptim.opencgmes.cimvocabcheck.core.SparqlValidationCode;
import de.soptim.opencgmes.cimvocabcheck.core.shacl.EmbeddedSourceMapper;
import de.soptim.opencgmes.cimvocabcheck.core.shacl.ShaclValidationResult;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.compose.Union;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shacl.Shapes;
import org.apache.jena.shacl.parser.ShaclParseException;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO.ConstraintsFileFindingDTO;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileFindingsDTO.FindingKind;
import org.rdfarchitect.api.dto.validation.ValidationSeverity;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.services.shacl.TurtleSubjectLines;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ConstraintsFileFindingsService
        implements GetConstraintsFileFindingsUseCase, ListConstraintsFileFindingsUseCase {

    private static final Logger logger =
            LoggerFactory.getLogger(ConstraintsFileFindingsService.class);

    /** Codes whose findings depend on the profile a file applies to, which is unknown. */
    private static final Set<SparqlValidationCode> PROFILE_DEPENDENT_CODES =
            EnumSet.of(
                    SparqlValidationCode.CARDINALITY_INCOMPATIBLE_WITH_MULTIPLICITY,
                    SparqlValidationCode.PROPERTY_MAY_BE_ABSENT,
                    SparqlValidationCode.GRAPH_NOT_CONFIGURED);

    private static final Pattern IRI_IN_MESSAGE = Pattern.compile("<([^<>\\s]+)>");

    private static final Comparator<ConstraintsFileFindingDTO> BY_POSITION =
            Comparator.comparing(
                            ConstraintsFileFindingDTO::line,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(
                            ConstraintsFileFindingDTO::column,
                            Comparator.nullsLast(Comparator.naturalOrder()));

    private final DatabasePort databasePort;

    private final SchemaIndexCache schemaIndexes;

    /**
     * What the checks read from a workspace, taken in one read transaction. The graphs are shared
     * with the workspace and must not be changed.
     *
     * @param graphs the graph of each file that parses, by file id
     * @param schemas the index of the schemas, {@code null} if none is a CIM profile
     */
    private record WorkspaceState(
            Map<UUID, ConstraintsFile> files,
            Map<UUID, Graph> graphs,
            PrefixDeclarations declarations,
            SparqlValidationApi schemas) {}

    @Override
    public ConstraintsFileFindingsDTO getConstraintsFileFindings(
            String workspaceName, UUID fileId) {
        var workspace = read(workspaceName);
        var file = workspace.files().get(fileId);
        if (file == null) {
            throw new ResourceNotFoundException(
                    "The constraints file " + fileId + " does not exist.");
        }
        return check(workspace, file);
    }

    @Override
    public List<ConstraintsFileFindingsDTO> listConstraintsFileFindings(String workspaceName) {
        var workspace = read(workspaceName);
        return workspace.files().values().stream()
                .sorted(Comparator.comparing(ConstraintsFile::getName))
                .map(file -> check(workspace, file))
                .toList();
    }

    private WorkspaceState read(String workspaceName) {
        var workspaceId = databasePort.workspaceId(workspaceName);
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            var files = Map.copyOf(transaction.constraintsFiles());
            var graphs = new HashMap<UUID, Graph>();
            for (var file : files.values()) {
                var graph = transaction.constraintsGraph(file);
                if (graph != null) {
                    graphs.put(file.getId(), graph);
                }
            }
            return new WorkspaceState(
                    files,
                    graphs,
                    PrefixDeclarations.of(files.values(), graphs),
                    schemaIndexes.get(workspaceId, transaction).orElse(null));
        }
    }

    private static ConstraintsFileFindingsDTO check(
            WorkspaceState workspace, ConstraintsFile file) {
        var graph = workspace.graphs().get(file.getId());
        if (graph == null) {
            return new ConstraintsFileFindingsDTO(
                    file.getId(), file.getRevision(), false, List.of());
        }
        var source = new Source(file.text());
        var findings = new ArrayList<ConstraintsFileFindingDTO>();
        workspace.declarations().conflictsOf(file).stream()
                .map(conflict -> conflictFinding(conflict, source))
                .forEach(findings::add);
        // The cached graph is shared, so the borrowed declarations go into a graph of their own.
        var shapes = new Union(graph, workspace.declarations().borrowedBy(file));
        findings.addAll(shaclFindings(shapes, source));
        findings.addAll(schemaFindings(shapes, source, workspace.schemas()));
        return new ConstraintsFileFindingsDTO(
                file.getId(),
                file.getRevision(),
                workspace.schemas() != null,
                findings.stream().distinct().sorted(BY_POSITION).toList());
    }

    private static ConstraintsFileFindingDTO conflictFinding(
            PrefixDeclarations.Conflict conflict, Source source) {
        return new ConstraintsFileFindingDTO(
                FindingKind.SHACL,
                "PREFIX_CONFLICT",
                ValidationSeverity.ERROR,
                "The prefix \"%s\" on <%s> is <%s> here and <%s> in \"%s\", so other files use neither."
                        .formatted(
                                conflict.prefix(),
                                conflict.node().getURI(),
                                conflict.namespace(),
                                conflict.otherNamespace(),
                                conflict.otherFile().getName()),
                conflict.node().getURI(),
                source.lineOf(conflict.node().getURI()),
                null);
    }

    /** Reads the shapes with Jena, which stops at the first problem. */
    private static List<ConstraintsFileFindingDTO> shaclFindings(Graph shapes, Source source) {
        try {
            Shapes.parse(shapes);
            return List.of();
        } catch (ShaclParseException e) {
            return List.of(
                    new ConstraintsFileFindingDTO(
                            FindingKind.SHACL,
                            "SHACL_PARSE",
                            ValidationSeverity.ERROR,
                            e.getMessage(),
                            null,
                            source.lineOfFirstSubjectIn(e.getMessage()),
                            null));
        } catch (RuntimeException e) {
            return List.of(checkFailed(FindingKind.SHACL, e));
        }
    }

    /** Checks the terms and the embedded SPARQL against all schemas, or only the SPARQL syntax. */
    private static List<ConstraintsFileFindingDTO> schemaFindings(
            Graph shapes, Source source, SparqlValidationApi schemas) {
        ShaclValidationResult result;
        try {
            result =
                    schemas != null
                            ? schemas.validateShacl(shapes, schemas.schemaIndex().getAllProfiles())
                            : SparqlValidationApi.checkShaclSyntaxOnly(shapes);
        } catch (RuntimeException e) {
            return List.of(checkFailed(FindingKind.SCHEMA, e));
        }
        var findings = new ArrayList<ConstraintsFileFindingDTO>();
        for (var annotation : result.shapeAnnotations()) {
            if (isShown(annotation)) {
                var hint = annotation.locationHint();
                findings.add(
                        schemaFinding(
                                annotation,
                                hint != null && hint.isURI() ? source.lineOf(hint.getURI()) : null,
                                null));
            }
        }
        for (var embedded : result.embeddedResults()) {
            for (var annotation : embedded.result().annotations()) {
                if (!isShown(annotation)) {
                    continue;
                }
                if (annotation.line() != null) {
                    var position =
                            EmbeddedSourceMapper.toTurtlePosition(
                                    annotation, embedded.embedded(), source.text());
                    findings.add(schemaFinding(annotation, position[0] + 1, position[1] + 1));
                } else {
                    var container = embedded.embedded().container();
                    findings.add(
                            schemaFinding(
                                    annotation,
                                    container.isURI() ? source.lineOf(container.getURI()) : null,
                                    null));
                }
            }
        }
        return findings;
    }

    private static boolean isShown(SparqlValidationAnnotation annotation) {
        return !PROFILE_DEPENDENT_CODES.contains(annotation.code());
    }

    private static ConstraintsFileFindingDTO schemaFinding(
            SparqlValidationAnnotation annotation, Integer line, Integer column) {
        return new ConstraintsFileFindingDTO(
                FindingKind.SCHEMA,
                annotation.code().name(),
                switch (annotation.severity()) {
                    case ERROR -> ValidationSeverity.ERROR;
                    case WARN -> ValidationSeverity.WARNING;
                    case INFO -> ValidationSeverity.INFO;
                },
                annotation.message(),
                term(annotation.term()),
                line,
                column);
    }

    private static String term(Node term) {
        if (term == null) {
            return null;
        }
        return term.isURI() ? term.getURI() : term.toString();
    }

    private static ConstraintsFileFindingDTO checkFailed(FindingKind kind, RuntimeException e) {
        logger.warn("A {} check of a constraints file failed.", kind, e);
        return new ConstraintsFileFindingDTO(
                kind,
                "CHECK_FAILED",
                ValidationSeverity.WARNING,
                "The check could not be run: "
                        + e.getClass().getSimpleName()
                        + ": "
                        + e.getMessage(),
                null,
                null,
                null);
    }

    /** The text of a file and, read when first needed, the line of each named subject. */
    private static final class Source {

        private final String text;

        private Map<String, Integer> lines;

        Source(String text) {
            this.text = text;
        }

        String text() {
            return text;
        }

        Integer lineOf(String subject) {
            if (lines == null) {
                lines = TurtleSubjectLines.linesBySubject(text);
            }
            return lines.get(subject);
        }

        /** Returns the line of the first IRI in a message that is a subject of the file. */
        Integer lineOfFirstSubjectIn(String message) {
            var iris = IRI_IN_MESSAGE.matcher(String.valueOf(message));
            while (iris.find()) {
                var line = lineOf(iris.group(1));
                if (line != null) {
                    return line;
                }
            }
            return null;
        }
    }
}
