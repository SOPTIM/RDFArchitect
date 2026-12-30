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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.rdfarchitect.services.archive.ArchiveFiles.turtle;
import static org.rdfarchitect.services.archive.ArchiveFiles.zip;

import org.apache.jena.query.ReadWrite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.rdfarchitect.api.dto.git.GitExportRequestDTO;
import org.rdfarchitect.api.dto.git.GitExportResultDTO;
import org.rdfarchitect.config.AppVersionResolver;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitCommit;
import org.rdfarchitect.git.GitExportPort;
import org.rdfarchitect.git.GitExportPort.GitCheckout;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.models.git.GitLink;
import org.rdfarchitect.services.archive.exporting.ExportWorkspaceService;
import org.rdfarchitect.services.archive.importing.WorkspaceArchiveReader;
import org.rdfarchitect.services.git.GitSchemaFiles;
import org.rdfarchitect.services.git.GitSchemaFiles.Difference;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

class ExportWorkspaceToGitServiceTest {

    private static final String URL = "https://git.example.com/profiles.git";
    private static final String HEAD = "1".repeat(40);
    private static final String NEW_COMMIT = "2".repeat(40);

    private static final String SCHEMA =
            """
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cim:  <http://iec.ch/TC57/CIM100#> .

            @prefix cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .

            cim:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .
            cim:Package_Grid a cims:ClassCategory ; rdfs:label "Grid"@en .
            """;

    private final DatabasePort database =
            new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
    private final GitExportPort git = mock(GitExportPort.class);
    private final GitCheckout checkout = mock(GitCheckout.class);
    private final ExportWorkspaceService archives =
            new ExportWorkspaceService(database, new AppVersionResolver("test"));
    private final ExportWorkspaceToGitService service =
            new ExportWorkspaceToGitService(archives, git, database);

    @BeforeEach
    void setUp() {
        when(git.checkOut(any(), any())).thenReturn(checkout);
        when(checkout.commitAndPush(any(), any())).thenReturn(NEW_COMMIT);
        folder();
        SessionContext.setSessionId("session");
        database.createDataset("Grid");
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void exportWorkspaceToGit_newFile_linksTheWorkspaceToTheNewCommit() {
        folder(new GitFile("Equipment.rdf", bytes("")));

        export(null);

        assertThat(database.getGitLink("Grid"))
                .isEqualTo(new GitLink(URL, "main", "CGMES", NEW_COMMIT, "Grid.rdfa"));
        verify(checkout).close();
    }

    @ParameterizedTest
    @CsvSource(
            value = {"main, Model.rdfa, Model", "main, NULL, Model.rdfa", "old, Model.rdfa, Model"},
            nullValues = "NULL")
    void exportWorkspaceToGit_fileOfTheWorkspaceWithoutNewCommits_replacesIt(
            String linkedBranch, String linkedFile, String requestedFile) {
        folder(new GitFile("Model.rdfa", bytes("")));
        database.setGitLink("Grid", new GitLink(URL, linkedBranch, "CGMES", HEAD, linkedFile));

        assertThat(export(requestedFile).git().commitId()).isEqualTo(NEW_COMMIT);
    }

    @ParameterizedTest
    @CsvSource({"CGMES, 3333, Model.rdfa", "other, HEAD, Model.rdfa", "CGMES, HEAD, Other.rdfa"})
    void exportWorkspaceToGit_fileFromElsewhereOrBranchMoved_isRefused(
            String path, String commit, String linkedFile) {
        folder(new GitFile("Model.rdfa", bytes("")));
        database.setGitLink(
                "Grid", new GitLink(URL, "main", path, commit.replace("HEAD", HEAD), linkedFile));

        assertRefused("Model.rdfa", Problem.FILE_EXISTS);
    }

    @Test
    void exportWorkspaceToGit_unlinkedWorkspaceAndExistingFile_isRefused() {
        folder(new GitFile("Model.rdfa", bytes("")));

        assertRefused("Model.rdfa", Problem.FILE_EXISTS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Grid: 2.rdfa", "con.rdfa", "a/b.rdfa"})
    void exportWorkspaceToGit_fileNameNotAllowedOnWindows_isRefused(String fileName) {
        assertThatThrownBy(() -> export(fileName))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(Problem.INVALID_PATH));
    }

    @Test
    void exportWorkspaceToGit_otherWorkspaceFileInTheFolder_isRefused() {
        folder(new GitFile("Model.rdfa", bytes("")));

        assertRefused("model.rdfa", Problem.OTHER_WORKSPACE_FILE);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "Jane Doe, NULL",
                "NULL, jane@example.com",
                "Jane Doe, jane",
                "Jane <Doe>, jane@example.com"
            },
            nullValues = "NULL")
    void exportWorkspaceToGit_incompleteOrInvalidAuthor_isRefused(String name, String email) {
        var request =
                new GitExportRequestDTO(
                        URL, "main", "CGMES", "", "", name, email, null, null, null, "sample");

        assertThatThrownBy(() -> service.exportWorkspaceToGit("Grid", request))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(Problem.INVALID_AUTHOR));
        verify(git, never()).checkOut(any(), any());
    }

    @Test
    void exportWorkspaceToGit_changedAndNewSchemas_writesOnlyTheirFiles() throws IOException {
        createSchemas("Same", "Prefix", "Changed", "New", "A_B", "Zipped");
        folder(
                new GitFile("Same.ttl", bytes(SCHEMA)),
                new GitFile("Prefix.ttl", bytes(SCHEMA.replace("Package_", ""))),
                new GitFile("Changed.ttl", bytes(SCHEMA.replace("Gadget\"", "Old\""))),
                new GitFile("A;B.ttl", bytes(SCHEMA)),
                new GitFile("Extra.ttl", bytes(SCHEMA)),
                new GitFile("Archive.zip", zip(Map.of("sub/Zipped.ttl", SCHEMA))));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, null));

        var result = export(null);

        assertThat(result.schemaFiles()).containsExactly("Changed.ttl", "New.rdf");
        assertThat(result.notices())
                .containsExactly(
                        "ZIP archives and files in formats such as JSON-LD, TriG and SHACL Compact are not"
                                + " updated. They contain: Zipped.",
                        "These files belong to no schema of the workspace and were not changed:"
                                + " Extra.ttl.");
        var files = commits().getLast().files();
        assertThat(files)
                .extracting(GitFile::name)
                .containsExactly("Changed.ttl", "New.rdf", "Grid.rdfa");
        try (var tx = database.beginTransaction("Grid", ReadWrite.READ)) {
            var schema = tx.graph("Changed").getRdfGraph();
            assertThat(files.subList(0, 2))
                    .allSatisfy(
                            file ->
                                    assertThat(GitSchemaFiles.compare(schema, file))
                                            .isEqualTo(Difference.NONE));
        }
    }

    @Test
    void exportWorkspaceToGit_changedSchema_keepsThePrefixesOfItsFile() {
        try (var tx = database.beginTransaction("Grid", ReadWrite.WRITE)) {
            tx.createGraph(
                    "Changed",
                    turtle(
                            SCHEMA
                                    + "cim:Gadget <http://purl.org/dc/elements/1.1/title> \"New\" ."));
            tx.commitWithoutHistory();
        }
        folder(new GitFile("Changed.ttl", bytes(SCHEMA.replace("cim:", "c:"))));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, null));

        export(null);

        assertThat(
                        GitSchemaFiles.read(commits().getLast().files().getFirst())
                                .getPrefixMapping()
                                .getNsPrefixMap())
                .containsOnlyKeys("rdfs", "c", "cims", "dc");
    }

    @Test
    void exportWorkspaceToGit_changedSchemaAndBranchMoved_isRefused() {
        createSchemas("Changed");
        folder(new GitFile("Changed.ttl", bytes(SCHEMA.replace("Gadget\"", "Theirs\""))));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", "3".repeat(40), null));

        assertRefused(null, Problem.FILE_EXISTS);
    }

    @Test
    void exportWorkspaceToGit_severalFilesForOneSchema_isRefused() {
        createSchemas("Same");
        folder(new GitFile("Same.ttl", bytes(SCHEMA)), new GitFile("Same.rdf", bytes("")));

        assertRefused(null, Problem.AMBIGUOUS_SCHEMA_FILE);
    }

    @Test
    void exportWorkspaceToGit_fileChangedByOthersSinceTheLastExport_needsConsent() {
        createSchemas("Changed");
        var theirs = new GitFile("Changed.ttl", bytes(SCHEMA.replace("Gadget\"", "Theirs\"")));
        folder(theirs, new GitFile("Grid.rdfa", archives.exportWorkspace("Grid")));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, "Grid.rdfa"));

        assertRefused(null, Problem.CONFIRMATION_REQUIRED);
        assertThatThrownBy(() -> export(null))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error ->
                                assertThat(error.getBody().getProperties())
                                        .containsEntry("divergedFiles", List.of("Changed.ttl")));
        assertThat(export(null, true).schemaFiles()).containsExactly("Changed.ttl");
    }

    @Test
    void exportWorkspaceToGit_ownChangeSinceTheLastExport_needsNoConsent() {
        createSchemas("Changed");
        folder(
                new GitFile("Changed.ttl", bytes(SCHEMA)),
                new GitFile("Grid.rdfa", archives.exportWorkspace("Grid")));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, "Grid.rdfa"));
        try (var tx = database.beginTransaction("Grid", ReadWrite.WRITE)) {
            tx.graph("Changed").getRdfGraph().clear();
            tx.commitWithoutHistory();
        }

        assertThat(export(null).schemaFiles()).containsExactly("Changed.ttl");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Changed.ttl", "Changed.rdf"})
    void exportWorkspaceToGit_fileWithOtherLayout_reformatsItInAnOwnCommit(String fileName) {
        var theirs = linkToFileWithOtherLayout(fileName);

        assertThatThrownBy(() -> export(null, null, null))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error ->
                                assertThat(error.getBody().getProperties())
                                        .containsEntry("divergedFiles", List.of())
                                        .containsEntry("reformattedFiles", List.of(fileName))
                                        .containsEntry("licenseTextFound", true));
        export(null, true, null);

        var commits = commits();
        assertThat(commits)
                .extracting(GitCommit::message)
                .containsExactly("Reformat RDFS files", "Export workspace Grid");
        var reformatted = commits.getFirst().files().getFirst();
        assertThat(GitSchemaFiles.read(reformatted).isIsomorphicWith(GitSchemaFiles.read(theirs)))
                .isTrue();
        var changed = commits.getLast().files().getFirst();
        assertThat(List.of(reformatted, changed))
                .allSatisfy(
                        file ->
                                assertThat(file.content())
                                        .asString(StandardCharsets.UTF_8)
                                        .startsWith(SchemaFileLayout.licenseText(theirs))
                                        .containsOnlyOnce("Licensed to \u00c4"));

        // The reformatted file needs no other decision.
        folder(reformatted);
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, null));
        assertThat(export(null, null, null).schemaFiles()).containsExactly(fileName);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void exportWorkspaceToGit_unchangedFileWithOtherLayout_isOnlyWrittenByTheReformatCommit(
            boolean separateReformatCommit) {
        createSchemas("Unchanged");
        folder(
                linkToFileWithOtherLayout("Changed.ttl"),
                new GitFile("Unchanged.ttl", bytes(SCHEMA)));

        assertThatThrownBy(() -> export(null, null, null))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error ->
                                assertThat(error.getBody().getProperties())
                                        .containsEntry("reformattedFiles", List.of("Changed.ttl"))
                                        .containsEntry(
                                                "reformattedUnchangedFiles",
                                                List.of("Unchanged.ttl")));
        export(null, separateReformatCommit, null);

        var written = commits().stream().map(ExportWorkspaceToGitServiceTest::fileNames).toList();
        var changes = List.of("Changed.ttl", "Grid.rdfa");
        assertThat(written)
                .isEqualTo(
                        separateReformatCommit
                                ? List.of(List.of("Changed.ttl", "Unchanged.ttl"), changes)
                                : List.of(changes));
    }

    @Test
    void exportWorkspaceToGit_onlyUnchangedFilesWithOtherLayout_needsNoDecision() {
        createSchemas("Unchanged");
        folder(new GitFile("Unchanged.ttl", bytes(SCHEMA)));

        assertThat(export(null, null, null).schemaFiles()).isEmpty();
    }

    @Test
    void exportWorkspaceToGit_licenseTextNotWanted_writesOneCommitWithoutIt() {
        linkToFileWithOtherLayout("Changed.rdf");

        export(null, false, false);

        assertThat(commits())
                .singleElement()
                .satisfies(
                        commit ->
                                assertThat(commit.files().getFirst().content())
                                        .asString()
                                        .doesNotContain("Licensed"));
    }

    @Test
    void exportWorkspaceToGit_newFileDiffersOnlyInCase_isRefused() {
        createSchemas("Same");
        folder(new GitFile("same.rdf", bytes("")));

        assertRefused(null, Problem.AMBIGUOUS_SCHEMA_FILE);
    }

    @Test
    void exportWorkspaceToGit_newSchemaNameReservedOnWindows_isRefused() {
        createSchemas("aux");

        assertRefused(null, Problem.INVALID_PATH);
    }

    @Test
    void exportWorkspaceToGit_newSchemasDifferOnlyInCase_isRefused() {
        createSchemas("EQ", "eq");

        assertRefused(null, Problem.AMBIGUOUS_SCHEMA_FILE);
    }

    @Test
    void exportWorkspaceToGit_linkedWorkspace_doesNotPublishTheOldLink() {
        database.setGitLink("Grid", new GitLink("https://internal.example/a.git", "x", "", HEAD));

        export(null);

        var archive = commits().getFirst().files().getFirst().content();
        assertThat(WorkspaceArchiveReader.read(new ByteArrayInputStream(archive)).gitLink())
                .isNull();
    }

    @Test
    void exportWorkspaceToGit_schemasFromDatasetFiles_leavesThemOutWithANotice()
            throws IOException {
        createSchemas("Equipment", "Shapes", "Zipped");
        folder(
                new GitFile("Equipment.jsonld", bytes("{}")),
                new GitFile("Shapes.shaclc", bytes("")),
                new GitFile("Archive.zip", zip(Map.of("Zipped.trig", SCHEMA))));

        var result = export(null);

        assertThat(result.schemaFiles()).isEmpty();
        assertThat(result.notices())
                .containsExactly(
                        "ZIP archives and files in formats such as JSON-LD, TriG and SHACL Compact are not"
                                + " updated. They contain: Equipment, Shapes, Zipped.");
    }

    @Test
    void exportWorkspaceToGit_unchangedSchemaWithManyBlankNodes_needsNoConsent() {
        var schema = SCHEMA + "cim:Gadget cim:part " + "[], ".repeat(20) + "[] .";
        try (var tx = database.beginTransaction("Grid", ReadWrite.WRITE)) {
            tx.createGraph("Parts", turtle(schema));
            tx.commitWithoutHistory();
        }
        folder(
                new GitFile("Parts.ttl", bytes(schema)),
                new GitFile("Grid.rdfa", archives.exportWorkspace("Grid")));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, "Grid.rdfa"));

        var result = export(null);

        assertThat(result.schemaFiles()).isEmpty();
        assertThat(result.notices()).singleElement().asString().contains("Parts.ttl");
    }

    @Test
    void exportWorkspaceToGit_fileOfTheSameNameIsNoRdf_isRefused() {
        createSchemas("Equipment");
        folder(new GitFile("Equipment.xml", bytes("<XMI/>text")));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, null));

        assertRefused(null, Problem.AMBIGUOUS_SCHEMA_FILE);
    }

    @Test
    void exportWorkspaceToGit_csvFileOfTheSameName_isIgnored() throws IOException {
        createSchemas("Equipment", "Topology");
        folder(
                new GitFile("Equipment.csv", bytes("a,b")),
                new GitFile("Tables.zip", zip(Map.of("Topology.csv", "a,b"))));

        var result = export(null);

        assertThat(result.schemaFiles()).containsExactly("Equipment.rdf", "Topology.rdf");
        assertThat(result.notices()).isEmpty();
    }

    @Test
    void exportWorkspaceToGit_characterNotAllowedInXml_namesTheFile() {
        try (var tx = database.beginTransaction("Grid", ReadWrite.WRITE)) {
            tx.createGraph("Topology", turtle(SCHEMA + "cim:Gadget rdfs:comment \"a\\u000Bb\" ."));
            tx.commitWithoutHistory();
        }

        assertRefused(null, Problem.SCHEMA_NOT_WRITABLE);
        assertThatThrownBy(() -> export(null)).hasMessageContaining("Topology.rdf");
    }

    @Test
    void exportWorkspaceToGit_onlyCommentTypesDiffer_doesNotWriteTheFile() {
        var comment = "cim:Gadget rdfs:comment \"A gadget.\"";
        try (var tx = database.beginTransaction("Grid", ReadWrite.WRITE)) {
            tx.createGraph("Tagged", turtle(SCHEMA + comment + "@en ."));
            tx.commitWithoutHistory();
        }
        folder(new GitFile("Tagged.ttl", bytes(SCHEMA + comment + "@en .")));

        assertThat(export(null).schemaFiles()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void exportWorkspaceToGit_schemaCanComeFromSeveralFiles_isRefused(boolean archive)
            throws IOException {
        createSchemas("A_B");
        folder(
                archive
                        ? new GitFile("Old.zip", zip(Map.of("A_B.ttl", SCHEMA)))
                        : new GitFile("A;B.ttl", bytes(SCHEMA)),
                new GitFile("A_B.ttl", bytes(SCHEMA.replace("Gadget\"", "Newer\""))));
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, null));

        assertRefused(null, Problem.AMBIGUOUS_SCHEMA_FILE);
    }

    @Test
    void exportWorkspaceToGit_renamedDuringThePush_linksTheRenamedWorkspace() {
        when(checkout.commitAndPush(any(), any()))
                .thenAnswer(
                        _ -> {
                            database.renameDataset("Grid", "Renamed");
                            database.createDataset("Grid");
                            return NEW_COMMIT;
                        });

        export(null);

        assertThat(database.getGitLink("Renamed").commitId()).isEqualTo(NEW_COMMIT);
        assertThat(database.getGitLink("Grid")).isNull();
    }

    @Test
    void exportWorkspaceToGit_otherExportsRunning_isRefusedUntilTheyEnd() {
        var refused = new ArrayList<Problem>();
        when(checkout.commitAndPush(any(), any()))
                .thenAnswer(
                        _ -> {
                            try {
                                export(null);
                            } catch (GitImportException e) {
                                refused.add(e.getProblem());
                            }
                            return NEW_COMMIT;
                        });

        for (var run = 0; run <= ExportWorkspaceToGitService.MAX_EXPORTS; run++) {
            export(null);
        }

        assertThat(refused)
                .hasSize(ExportWorkspaceToGitService.MAX_EXPORTS + 1)
                .containsOnly(Problem.TOO_MANY_EXPORTS);
    }

    /** The file differs from the schema of the workspace and starts with a license text. */
    private GitFile linkToFileWithOtherLayout(String fileName) {
        createSchemas("Changed");
        var content =
                fileName.endsWith(".ttl")
                        ? "# Licensed to \u00c4\n# everyone\n\n"
                                + SCHEMA.replace("Gadget\"", "Old\"")
                        : """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <!--Licensed to \u00c4
                          everyone-->
                        <r:RDF xmlns:r="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                            xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#">
                          <!-- Classes -->
                          <rdfs:Class r:about="http://iec.ch/TC57/CIM100#Gadget"/>
                        </r:RDF>
                        """;
        var file = new GitFile(fileName, bytes(content));
        folder(file);
        database.setGitLink("Grid", new GitLink(URL, "main", "CGMES", HEAD, null));
        return file;
    }

    private static List<String> fileNames(GitCommit commit) {
        return commit.files().stream().map(GitFile::name).toList();
    }

    private List<GitCommit> commits() {
        ArgumentCaptor<List<GitCommit>> commits = ArgumentCaptor.captor();
        verify(checkout).commitAndPush(commits.capture(), any());
        return commits.getValue();
    }

    private void createSchemas(String... names) {
        try (var tx = database.beginTransaction("Grid", ReadWrite.WRITE)) {
            for (var name : names) {
                tx.createGraph(name, turtle(SCHEMA));
            }
            tx.commitWithoutHistory();
        }
    }

    private void folder(GitFile... files) {
        when(checkout.folder()).thenReturn(new GitFolder("main", "CGMES", HEAD, List.of(files)));
    }

    private static byte[] bytes(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private GitExportResultDTO export(String fileName) {
        return export(fileName, false);
    }

    private GitExportResultDTO export(String fileName, boolean replaceDivergedFiles) {
        return service.exportWorkspaceToGit("Grid", request(fileName, replaceDivergedFiles));
    }

    private GitExportResultDTO export(
            Boolean replaceDivergedFiles, Boolean separateReformatCommit, Boolean keepLicenseText) {
        return service.exportWorkspaceToGit(
                "Grid",
                new GitExportRequestDTO(
                        URL,
                        "main",
                        "CGMES",
                        "",
                        "",
                        "",
                        "",
                        replaceDivergedFiles,
                        separateReformatCommit,
                        keepLicenseText,
                        "sample"));
    }

    private static GitExportRequestDTO request(String fileName, boolean replaceDivergedFiles) {
        return new GitExportRequestDTO(
                URL,
                "main",
                "CGMES",
                fileName,
                "",
                "",
                "",
                replaceDivergedFiles,
                false,
                null,
                "sample");
    }

    private void assertRefused(String fileName, Problem problem) {
        assertThatThrownBy(() -> export(fileName))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(problem));
        verify(checkout, never()).commitAndPush(any(), any());
        verify(checkout).close();
    }
}
