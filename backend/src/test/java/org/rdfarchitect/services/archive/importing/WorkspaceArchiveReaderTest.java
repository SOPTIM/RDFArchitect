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

package org.rdfarchitect.services.archive.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.rdfarchitect.services.archive.ArchiveFiles.json;
import static org.rdfarchitect.services.archive.ArchiveFiles.unzip;
import static org.rdfarchitect.services.archive.ArchiveFiles.zip;

import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.vocabulary.RDF;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.AppVersionResolver;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.database.inmemory.diagrams.ClassInDiagram;
import org.rdfarchitect.database.inmemory.diagrams.CustomDiagram;
import org.rdfarchitect.services.archive.ArchiveFiles;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceService;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

class WorkspaceArchiveReaderTest {

    private static final String CORE = "core";
    private static final String EXTENSION = "extension";
    private static final UUID FILE_ID = UUID.randomUUID();
    private static final String FILE_TEXT = "shacl/" + FILE_ID + ".ttl";

    private static final String SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            <http://example.org/core#Thing> a rdfs:Class ; rdfs:label "Thing"@en .
            """;

    private final UUID classUuid = UUID.randomUUID();
    private final UUID workspaceDiagramId = UUID.randomUUID();

    private Map<String, String> archive;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        var databasePort =
                new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset("ws");
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            transaction.createGraph(CORE, RDFParser.fromString(SCHEMA, Lang.TURTLE).toGraph());
            transaction.createGraph(EXTENSION, RDFParser.fromString(SCHEMA, Lang.TURTLE).toGraph());
            transaction
                    .diagrams()
                    .put(
                            workspaceDiagramId,
                            new CustomDiagram(
                                    workspaceDiagramId,
                                    "Overview",
                                    List.of(new ClassInDiagram(classUuid, EXTENSION))));
            transaction
                    .graph(CORE)
                    .getDiagramLayout()
                    .getDiagramLayoutModel()
                    .createResource("_" + classUuid)
                    .addProperty(RDF.type, RDF.Property);
            transaction
                    .constraintsFiles()
                    .put(FILE_ID, new ConstraintsFile(FILE_ID, "rules.ttl", "# rules"));
            transaction.commit("Set up the workspace");
        }
        archive =
                unzip(
                        new ExportWorkspaceService(databasePort, new AppVersionResolver("1.2.3"))
                                .exportWorkspace("ws"));
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void read_validArchive_givesSchemasByTheirNameAgain() {
        var contents = read(archive);

        assertThat(contents.graphs())
                .extracting(WorkspaceArchive.ArchivedGraph::schemaName)
                .containsExactlyInAnyOrder(CORE, EXTENSION);
        assertThat(contents.notices()).isEmpty();
    }

    @Test
    void read_notAZip_isNotTakenForAWorkspaceArchive() {
        var problems = problemsOf("just some text".getBytes());

        assertThat(problems).singleElement().asString().contains("manifest.json is missing");
    }

    @Test
    void read_zipOfSchemas_pointsToTheSchemaImport() {
        var problems = problemsOf(zip(Map.of("core.ttl", SCHEMA)));

        assertThat(problems)
                .singleElement()
                .asString()
                .contains("not a workspace file")
                .contains("imported as schemas");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.0", "0.9"})
    void read_otherMajorVersion_isRejectedNamingBothVersions(String formatVersion) {
        var problems =
                problemsOf(withManifest(manifest -> manifest.put("formatVersion", formatVersion)));

        assertThat(problems)
                .singleElement()
                .asString()
                .contains(
                        "format " + formatVersion,
                        "RDFArchitect 1.2.3",
                        "reads format " + WorkspaceArchiveFormat.FORMAT_VERSION);
    }

    @Test
    void read_versionThatIsNoVersion_isRejected() {
        var problems = problemsOf(withManifest(manifest -> manifest.put("formatVersion", "one")));

        assertThat(problems).singleElement().asString().contains("manifest.json", "MAJOR.MINOR");
    }

    @Test
    void read_newerMinorVersion_isReadLeavingOutWhatItAdded() {
        var newer =
                withManifest(
                        manifest -> {
                            manifest.put("formatVersion", "1.4");
                            manifest.put("addedLater", "something");
                        });
        var files = unzip(newer);
        files.put("schemas/" + CORE + "/added-later.json", "{}");

        var contents = read(files);

        assertThat(contents.graphs()).hasSize(2);
        assertThat(contents.notices())
                .singleElement()
                .asString()
                .contains("format 1.4", "left out");
    }

    @Test
    void read_gitLinkWithTokenInUrl_isLeftOutWithANotice() {
        var contents =
                read(
                        unzip(
                                withManifest(
                                        manifest ->
                                                manifest.putObject("git")
                                                        .put(
                                                                "repositoryUrl",
                                                                "https://user:secret@example.com/r.git")
                                                        .put("branch", "main")
                                                        .put("path", "")
                                                        .put("commitId", "abc"))));

        assertThat(contents.gitLink()).isNull();
        assertThat(contents.notices()).singleElement().asString().contains("Git link");
    }

    @ParameterizedTest
    @ValueSource(strings = {"repositoryUrl", "branch", "path", "commitId"})
    void read_gitLinkWithMissingField_isLeftOutWithANotice(String missingField) {
        var contents =
                read(
                        unzip(
                                withManifest(
                                        manifest ->
                                                manifest.putObject("git")
                                                        .put(
                                                                "repositoryUrl",
                                                                "https://example.com/r.git")
                                                        .put("branch", "main")
                                                        .put("path", "")
                                                        .put("commitId", "abc")
                                                        .remove(missingField))));

        assertThat(contents.graphs()).hasSize(2);
        assertThat(contents.gitLink()).isNull();
        assertThat(contents.notices())
                .singleElement()
                .asString()
                .contains("Git link", "incomplete");
    }

    @Test
    void read_filesTheManifestDoesNotAskFor_areIgnored() {
        archive.put("README.md", "Exported for the review.");
        archive.put("schemas/unknown/schema.ttl", "not even turtle");

        assertThat(read(archive).graphs()).hasSize(2);
    }

    @Test
    void read_reportsEveryProblemAtOnce() {
        archive.remove("schemas/" + CORE + "/shacl.ttl");
        archive.put("schemas/" + EXTENSION + "/schema.ttl", "<http://a> <http://b> .");
        archive.put("colors.json", "{\"gone\": \"#000000\"}");
        archive.put(
                "diagrams.json",
                withCustomDiagrams(
                        archive.get("diagrams.json"),
                        "[{\"diagramId\": \"%s\", \"name\": \"Overview\", \"classes\": {\"gone\": [\"%s\"]}}]"
                                .formatted(workspaceDiagramId, classUuid)));

        var problems = problemsOf(zip(archive));

        assertThat(problems)
                .hasSize(4)
                .anySatisfy(
                        problem ->
                                assertThat(problem)
                                        .isEqualTo("schemas/" + CORE + "/shacl.ttl is missing."))
                .anySatisfy(
                        problem ->
                                assertThat(problem)
                                        .startsWith("schemas/" + EXTENSION + "/schema.ttl: ")
                                        .contains("line: 1"))
                .anySatisfy(problem -> assertThat(problem).startsWith("colors.json: \"gone\""))
                .anySatisfy(
                        problem ->
                                assertThat(problem)
                                        .startsWith("diagrams.json: diagram " + workspaceDiagramId)
                                        .contains("\"gone\""));
    }

    static Stream<Arguments> brokenConstraintsFiles() {
        var other = UUID.randomUUID();
        return Stream.of(
                Arguments.of(
                        index(FILE_ID, "rules.ttl", FILE_ID, "copy.ttl"),
                        "shacl/index.json: the id " + FILE_ID + " is listed twice."),
                Arguments.of(
                        index(FILE_ID, "rules.ttl", other, "rules.ttl"),
                        "shacl/index.json: \"rules.ttl\" is not a valid or unique name."),
                Arguments.of(
                        index(FILE_ID, "rules.ttl", other, "../rules.ttl"),
                        "shacl/index.json: \"../rules.ttl\" is not a valid or unique name."),
                Arguments.of(
                        index(FILE_ID, "rules.ttl", other, "other.ttl"),
                        "shacl/" + other + ".ttl is missing."),
                Arguments.of(index(), FILE_TEXT + ": not listed in shacl/index.json."));
    }

    @ParameterizedTest
    @MethodSource("brokenConstraintsFiles")
    void read_brokenConstraintsFiles_isRejected(String index, String problem) {
        archive.put(WorkspaceArchiveFormat.CONSTRAINTS_FILES_INDEX, index);

        assertThat(problemsOf(zip(archive))).containsExactly(problem);
    }

    @Test
    void read_constraintsFileNotUtf8_isRejected() {
        var files = new TreeMap<String, byte[]>();
        archive.forEach((path, text) -> files.put(path, text.getBytes(StandardCharsets.UTF_8)));
        files.put(FILE_TEXT, new byte[] {'#', ' ', (byte) 0xE9, '\n'});

        assertThat(problemsOf(ArchiveFiles.zipBytes(files)))
                .containsExactly(FILE_TEXT + ": the file is not valid UTF-8.");
    }

    @Test
    void read_brokenJson_namesWhereItBreaks() {
        archive.put("diagrams.json", "{\n  \"customDiagrams\": [{\"diagramId\": }]\n}");

        assertThat(problemsOf(zip(archive)))
                .singleElement()
                .asString()
                .startsWith("diagrams.json: ")
                .contains("line 2");
    }

    @Test
    void read_schemaListedTwice_isRejected() {
        var problems =
                problemsOf(
                        withManifest(
                                manifest -> {
                                    var schemas = manifest.withArray("schemas");
                                    schemas.set(1, schemas.get(0));
                                }));

        assertThat(problems)
                .anySatisfy(
                        problem ->
                                assertThat(problem)
                                        .isEqualTo(
                                                "manifest.json: schema \"%s\": listed twice."
                                                        .formatted(CORE)));
    }

    @Test
    void read_schemaNameThatIsNoFileName_isRejected() {
        var problems =
                problemsOf(
                        withManifest(manifest -> manifest.withArray("schemas").set(0, "../core")));

        assertThat(problems)
                .contains("manifest.json: schema \"../core\": not a valid schema name.");
    }

    @Test
    void read_missingField_isRejectedNamingTheField() {
        var path = "schemas/" + CORE + "/diagrams.json";
        var graphDiagrams = json(archive.get(path));
        graphDiagrams.remove("defaultPackageMRID");
        archive.put(path, ArchiveFiles.json(graphDiagrams));

        assertThat(problemsOf(zip(archive)))
                .singleElement()
                .asString()
                .startsWith(path + ": \"defaultPackageMRID\" is missing or null (line ");
    }

    @Test
    void read_workspaceDiagramsWithoutCrossProfileDiagram_areRejected() {
        // Optional in the record, since only the workspace has one, so it is checked by hand.
        var workspaceDiagrams = json(archive.get("diagrams.json"));
        workspaceDiagrams.remove("crossProfileDiagramId");
        archive.put("diagrams.json", ArchiveFiles.json(workspaceDiagrams));

        assertThat(problemsOf(zip(archive)))
                .containsExactly("diagrams.json: \"crossProfileDiagramId\" is missing.");
    }

    @Test
    void read_diagramThatIsThereTwice_isRejected() {
        var diagram =
                "{\"diagramId\": \"%s\", \"name\": \"Overview\", \"classes\": {}}"
                        .formatted(workspaceDiagramId);
        archive.put(
                "diagrams.json",
                withCustomDiagrams(
                        archive.get("diagrams.json"), "[" + diagram + "," + diagram + "]"));

        assertThat(problemsOf(zip(archive)))
                .containsExactly(
                        "diagrams.json: diagram " + workspaceDiagramId + " is there twice.");
    }

    @Test
    void read_blankColour_isRejected() {
        archive.put("colors.json", "{\"%s\": \" \"}".formatted(CORE));

        assertThat(problemsOf(zip(archive)))
                .containsExactly("colors.json: the schema \"" + CORE + "\" has no colour.");
    }

    @Test
    void read_fileThatIsThereTwice_isRejected() {
        // A zip writer refuses to write a name twice, so the second one is renamed afterwards.
        archive.put("colors.jsoN", "{}");
        var bytes = zip(archive);
        var twice =
                new String(bytes, StandardCharsets.ISO_8859_1)
                        .replace("colors.jsoN", "colors.json")
                        .getBytes(StandardCharsets.ISO_8859_1);

        assertThat(problemsOf(twice))
                .containsExactly("colors.json: the workspace file holds this file twice.");
    }

    @Test
    void read_invalidPrefix_isRejected() {
        archive.put("namespaces.json", "{\"not a prefix\": \"http://example.org/ex#\"}");

        assertThat(problemsOf(zip(archive)))
                .singleElement()
                .asString()
                .startsWith("namespaces.json: \"not a prefix\"");
    }

    @Test
    void read_tooManyFiles_isRejected() {
        var files = new TreeMap<>(archive);
        for (var index = 0; index <= WorkspaceArchiveReader.MAX_ENTRIES; index++) {
            files.put("padding/" + index, "");
        }

        assertThat(problemsOf(zip(files)))
                .singleElement()
                .asString()
                .contains("more than 1000 files");
    }

    @Test
    void read_archiveThatUnpacksTooLarge_isRejected() {
        archive.put("padding", "x".repeat(2 * 1024 * 1024));

        var problems =
                catchThrowableOfType(
                                InvalidWorkspaceArchiveException.class,
                                () ->
                                        WorkspaceArchiveReader.read(
                                                new ByteArrayInputStream(zip(archive)),
                                                1024 * 1024))
                        .getProblems();

        assertThat(problems).containsExactly("The workspace file unpacks to more than 1 MB.");
    }

    /** Returns {@code shacl/index.json} listing the given ids and names, alternating. */
    private static String index(Object... idsAndNames) {
        var entries = new ArrayList<String>();
        for (var i = 0; i < idsAndNames.length; i += 2) {
            entries.add(
                    "{\"id\": \"%s\", \"name\": \"%s\"}"
                            .formatted(idsAndNames[i], idsAndNames[i + 1]));
        }
        return "{\"files\": [" + String.join(", ", entries) + "]}";
    }

    private static WorkspaceArchive read(Map<String, String> files) {
        return WorkspaceArchiveReader.read(new ByteArrayInputStream(zip(files)));
    }

    private static List<String> problemsOf(byte[] archive) {
        return catchThrowableOfType(
                        InvalidWorkspaceArchiveException.class,
                        () -> WorkspaceArchiveReader.read(new ByteArrayInputStream(archive)))
                .getProblems();
    }

    private static String withCustomDiagrams(String diagramsFile, String customDiagrams) {
        var diagrams = json(diagramsFile);
        diagrams.set("customDiagrams", ArchiveFiles.tree(customDiagrams));
        return ArchiveFiles.json(diagrams);
    }

    private byte[] withManifest(Consumer<ObjectNode> change) {
        var manifest = json(archive.get(WorkspaceArchiveFormat.MANIFEST));
        change.accept(manifest);
        var files = new TreeMap<>(archive);
        files.put(WorkspaceArchiveFormat.MANIFEST, ArchiveFiles.json(manifest));
        return zip(files);
    }
}
