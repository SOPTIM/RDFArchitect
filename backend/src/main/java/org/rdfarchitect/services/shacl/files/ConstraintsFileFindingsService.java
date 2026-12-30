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
import de.soptim.opencgmes.cimvocabcheck.core.shacl.EmbeddedSparql;
import de.soptim.opencgmes.cimvocabcheck.core.shacl.ShaclValidationResult;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.compose.Union;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shacl.Shapes;
import org.apache.jena.shacl.parser.ShaclParseException;
import org.apache.jena.shacl.parser.Shape;
import org.apache.jena.shacl.parser.ShapesParser;
import org.apache.jena.shacl.vocabulary.SHACL;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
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
     * What the checks read from a workspace. The graphs may be shared with the workspace and must
     * not be changed.
     *
     * @param graphs the graph of each file that parses, by file id
     */
    private record WorkspaceState(
            Map<UUID, ConstraintsFile> files,
            Map<UUID, Graph> graphs,
            PrefixDeclarations declarations,
            SchemaIndexCache.IndexedSchemas schemas) {}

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

    /**
     * Reads the files and the schemas in a read transaction and does the slow work after it:
     * parsing texts not parsed yet and building the schema index. Saves and schema edits so wait
     * only for the copying.
     */
    private WorkspaceState read(String workspaceName) {
        var workspaceId = databasePort.workspaceId(workspaceName);
        Map<UUID, ConstraintsFile> files;
        var graphs = new HashMap<UUID, Graph>();
        SchemaIndexCache.Lookup schemas;
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            files = Map.copyOf(transaction.constraintsFiles());
            for (var file : files.values()) {
                var graph = transaction.parsedConstraintsGraph(file);
                if (graph != null) {
                    graphs.put(file.getId(), graph);
                }
            }
            schemas = schemaIndexes.lookUp(workspaceId, transaction);
        }
        var parsed = new HashMap<ConstraintsFile, Graph>();
        for (var file : files.values()) {
            if (!graphs.containsKey(file.getId()) && file.getParseError() == null) {
                var graph = file.parseGraph();
                graphs.put(file.getId(), graph);
                parsed.put(file, graph);
            }
        }
        if (!parsed.isEmpty()) {
            try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
                parsed.forEach(transaction::keepConstraintsGraph);
            }
        }
        return new WorkspaceState(
                files,
                graphs,
                PrefixDeclarations.of(files.values(), graphs),
                schemaIndexes.resolve(schemas));
    }

    private static ConstraintsFileFindingsDTO check(
            WorkspaceState workspace, ConstraintsFile file) {
        var graph = workspace.graphs().get(file.getId());
        var schemas = workspace.schemas();
        if (graph == null) {
            return new ConstraintsFileFindingsDTO(
                    file.getId(), file.getRevision(), false, List.of(), List.of());
        }
        var source = new Source(file.text());
        // The cached graph is shared, so the borrowed declarations go into a graph of their own.
        var shapes = new Union(graph, workspace.declarations().borrowedBy(file));
        var findings = new ArrayList<ConstraintsFileFindingDTO>();
        findings.addAll(shaclFindings(workspace.declarations(), file, shapes, source));
        findings.addAll(schemaFindings(shapes, source, schemas));
        return new ConstraintsFileFindingsDTO(
                file.getId(),
                file.getRevision(),
                schemas.api() != null,
                schemas.skippedSchemas(),
                findings.stream().distinct().sorted(BY_POSITION).toList());
    }

    /**
     * Reports prefixes this file and another declare differently, then reads the shapes with Jena,
     * which stops at the first problem.
     */
    private static List<ConstraintsFileFindingDTO> shaclFindings(
            PrefixDeclarations declarations, ConstraintsFile file, Graph shapes, Source source) {
        var findings = new ArrayList<ConstraintsFileFindingDTO>();
        try {
            declarations.conflictsOf(file).stream()
                    .map(conflict -> conflictFinding(conflict, source))
                    .forEach(findings::add);
            var problem = problemOf(() -> Shapes.parse(shapes));
            if (problem != null) {
                var line = source.lineOfFirstSubjectIn(problem);
                findings.add(
                        new ConstraintsFileFindingDTO(
                                FindingKind.SHACL,
                                "SHACL_PARSE",
                                ValidationSeverity.ERROR,
                                problem,
                                null,
                                line != null ? line : lineOfShapeWith(problem, shapes, source),
                                null));
            }
        } catch (RuntimeException e) {
            findings.add(checkFailed(FindingKind.SHACL, e));
        }
        return findings;
    }

    /**
     * Returns why Jena cannot read shapes, {@code null} if it can. Jena checks only part of what it
     * reads: an invalid {@code sh:pattern} or a number that is none ends in an exception of another
     * kind, and a path that refers to itself in a stack overflow.
     */
    private static String problemOf(Runnable reading) {
        try {
            reading.run();
            return null;
        } catch (ShaclParseException e) {
            return String.valueOf(e.getMessage());
        } catch (RuntimeException | StackOverflowError e) {
            return "Jena cannot read the shapes: " + describe(e);
        }
    }

    /**
     * Returns the line of the first named shape that has a problem when it is read alone. Property
     * shapes come first, because a node shape has the problems of its property shapes too.
     */
    private static Integer lineOfShapeWith(String problem, Graph shapes, Source source) {
        var read = new HashMap<Node, Shape>();
        return source.lines().keySet().stream()
                .sorted(
                        Comparator.comparing(
                                        (String shape) ->
                                                !shapes.contains(
                                                        NodeFactory.createURI(shape),
                                                        SHACL.path,
                                                        Node.ANY))
                                .thenComparing(source::lineOf))
                .filter(shape -> problem.equals(problemOf(() -> parse(shape, shapes, read))))
                .map(source::lineOf)
                .findFirst()
                .orElse(null);
    }

    private static void parse(String shape, Graph shapes, Map<Node, Shape> read) {
        ShapesParser.parseShape(read, shapes, NodeFactory.createURI(shape));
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

    /** Checks the terms and the embedded SPARQL against all schemas, or only the SPARQL syntax. */
    private static List<ConstraintsFileFindingDTO> schemaFindings(
            Graph shapes, Source source, SchemaIndexCache.IndexedSchemas schemas) {
        var findings = new ArrayList<ConstraintsFileFindingDTO>();
        if (schemas.failure() != null) {
            findings.add(checkFailed(FindingKind.SCHEMA, schemas.failure()));
        }
        try {
            var api = schemas.api();
            ShaclValidationResult result =
                    api != null
                            ? api.validateShacl(shapes, api.schemaIndex().getAllProfiles())
                            : SparqlValidationApi.checkShaclSyntaxOnly(shapes);
            for (var annotation : result.shapeAnnotations()) {
                if (isShown(annotation)) {
                    var hint = annotation.locationHint();
                    findings.add(
                            schemaFinding(
                                    annotation,
                                    hint != null && hint.isURI()
                                            ? source.lineOf(hint.getURI())
                                            : null,
                                    null));
                }
            }
            for (var embedded : result.embeddedResults()) {
                for (var annotation : embedded.result().annotations()) {
                    if (isShown(annotation)) {
                        findings.add(
                                embeddedFinding(annotation, embedded.embedded(), shapes, source));
                    }
                }
            }
        } catch (RuntimeException | StackOverflowError e) {
            findings.add(checkFailed(FindingKind.SCHEMA, e));
        }
        return findings;
    }

    /**
     * Places a finding of an embedded query in the text of its own shape. Shapes often share one
     * query text, so the text is searched in the statements of the query's container, or of the
     * named shape that holds it, rather than from the start of the file.
     */
    private static ConstraintsFileFindingDTO embeddedFinding(
            SparqlValidationAnnotation annotation,
            EmbeddedSparql embedded,
            Graph shapes,
            Source source) {
        var holder = source.namedHolderOf(shapes, embedded.container());
        var shapeLine = holder == null ? null : source.lineOf(holder);
        var query = embedded.rawQuery();
        if (annotation.line() == null || query == null || query.isEmpty()) {
            return schemaFinding(annotation, shapeLine, null);
        }
        ConstraintsFileFindingDTO match = null;
        for (var start : source.statementLinesOf(holder)) {
            var statement = source.statementText(start);
            var offset = statement.indexOf(query);
            if (offset < 0) {
                continue;
            }
            // A comment can repeat the query in this or another statement of the same shape.
            if (match != null || offset != statement.lastIndexOf(query)) {
                return schemaFinding(annotation, shapeLine, null);
            }
            var position = EmbeddedSourceMapper.toTurtlePosition(annotation, embedded, statement);
            match = schemaFinding(annotation, start + position[0], position[1] + 1);
        }
        return match != null ? match : schemaFinding(annotation, shapeLine, null);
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

    private static ConstraintsFileFindingDTO checkFailed(FindingKind kind, Throwable e) {
        logger.warn("A {} check of a constraints file failed.", kind, e);
        return new ConstraintsFileFindingDTO(
                kind,
                "CHECK_FAILED",
                ValidationSeverity.WARNING,
                "The check could not be run: " + describe(e),
                null,
                null,
                null);
    }

    private static String describe(Throwable e) {
        return e instanceof StackOverflowError
                ? "A shape or path refers to itself, or is nested too deeply."
                : e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    /** The text of a file and, read when first needed, its statements. */
    private static final class Source {

        private final String text;

        private List<TurtleSubjectLines.Statement> statements;

        private Map<String, Integer> lines;

        Source(String text) {
            this.text = text;
        }

        /** Returns the line each named subject is first written on. */
        Map<String, Integer> lines() {
            if (lines == null) {
                lines = TurtleSubjectLines.linesBySubject(statements());
            }
            return lines;
        }

        Integer lineOf(String subject) {
            return lines().get(subject);
        }

        private List<TurtleSubjectLines.Statement> statements() {
            if (statements == null) {
                statements = TurtleSubjectLines.statements(text);
            }
            return statements;
        }

        /** Returns the lines the statements of a named subject start on. */
        List<Integer> statementLinesOf(String subject) {
            return statements().stream()
                    .filter(statement -> subject != null && subject.equals(statement.subject()))
                    .map(TurtleSubjectLines.Statement::line)
                    .distinct()
                    .toList();
        }

        /** Returns the lines up to the start of the next statement. */
        String statementText(int start) {
            var end =
                    statements().stream()
                            .mapToInt(TurtleSubjectLines.Statement::line)
                            .filter(line -> line > start)
                            .map(this::offsetOfLine)
                            .findFirst()
                            .orElse(text.length());
            return text.substring(offsetOfLine(start), end);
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

        /**
         * Returns the IRI of a node, if it is a named subject of the file, or else of the nearest
         * named subject that refers to it through blank nodes.
         */
        String namedHolderOf(Graph graph, Node node) {
            var visited = new HashSet<Node>();
            var frontier = new ArrayDeque<Node>(List.of(node));
            while (!frontier.isEmpty()) {
                var current = frontier.poll();
                if (!visited.add(current)) {
                    continue;
                }
                if (current.isURI()) {
                    if (lineOf(current.getURI()) != null) {
                        return current.getURI();
                    }
                } else if (current.isBlank()) {
                    graph.find(Node.ANY, Node.ANY, current)
                            .forEachRemaining(triple -> frontier.add(triple.getSubject()));
                }
            }
            return null;
        }

        /**
         * Returns the offset at which a 1-based line starts, counting line ends as {@link
         * TurtleSubjectLines} does.
         */
        int offsetOfLine(int line) {
            var offset = 0;
            for (var current = 1; current < line && offset < text.length(); offset++) {
                var c = text.charAt(offset);
                if (c == '\n' || (c == '\r' && !text.startsWith("\n", offset + 1))) {
                    current++;
                }
            }
            return offset;
        }
    }
}
