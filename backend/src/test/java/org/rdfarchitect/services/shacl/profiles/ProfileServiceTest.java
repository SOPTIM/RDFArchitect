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

package org.rdfarchitect.services.shacl.profiles;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.api.dto.shacl.ProfileDTO;
import org.rdfarchitect.api.dto.shacl.ProfileDTO.NamedFileDTO;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.services.shacl.files.ConstraintsFileService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

class ProfileServiceTest {

    private static final Path ENTSOE = Path.of("../external/entsoe");

    private static final String PREFIXES =
            """
            @prefix prof: <http://www.w3.org/ns/dx/prof/> .
            @prefix role: <http://www.w3.org/ns/dx/prof/role/> .
            @prefix owl: <http://www.w3.org/2002/07/owl#> .
            """;

    /** Relative artifacts; the schema is found by the version IRI of the profile. */
    private static final String CGMES_STYLE =
            PREFIXES
                    + """
                    <urn:eq> a prof:Profile ; prof:hasToken "EQ" ; owl:versionIRI <urn:eq/1> ;
                        prof:hasResource <urn:eq/shapes>, <urn:eq/more>, <urn:eq/pdf> .
                    <urn:eq/shapes> prof:hasRole role:constraints ; prof:hasArtifact <eq.ttl> .
                    <urn:eq/more> prof:hasRole role:validation ; prof:hasArtifact <eq-more.rdf> .
                    <urn:eq/pdf> prof:hasRole role:specification ; prof:hasArtifact <eq.pdf> .
                    """;

    /** Absolute artifacts; the schema is found by the IRI of the vocabulary resource. */
    private static final String NC_STYLE =
            PREFIXES
                    + """
                    <urn:ae> a prof:Profile ; <http://www.w3.org/ns/dcat#keyword> "AE" ;
                        prof:hasResource <urn:eq/1>, <urn:ae/shapes> .
                    <urn:eq/1> prof:hasRole role:vocabulary .
                    <urn:ae/shapes> prof:hasRole role:constraints ;
                        prof:hasArtifact <https://example.org/ae/1/eq.ttl> .
                    """;

    private DatabasePort databasePort;
    private ConstraintsFileService files;
    private ProfileService service;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset("ws");
        files = new ConstraintsFileService(databasePort);
        service = new ProfileService(databasePort);
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @ParameterizedTest
    @CsvSource({
        "CGMES-AP/CGMES, CGMES-TP-PROF, 61970-600-2_Topology",
        "NC-AP/NCP, AssessedElement-AP-RDFS2020, AssessedElement",
    })
    void listProfiles_officialProfile_findsItsSchemaAndFiles(
            String release, String prof, String schema) throws IOException {
        var folder = ENTSOE.resolve(release);
        importFile(folder.resolve("PROF/" + prof + ".rdf"));
        addSchema(
                "schema",
                Files.readString(folder.resolve("RDFS/" + schema + "-AP-Voc-RDFS2020.rdf")),
                Lang.RDFXML);
        addSchema("other", schemaWithVersion("urn:other/1"), Lang.TURTLE);
        var shapes = importFile(folder.resolve("SHACL/" + schema + "-AP-Con-Simple-SHACL.ttl"));

        var profiles = service.listProfiles("ws");

        assertThat(profiles)
                .singleElement()
                .satisfies(
                        profile -> {
                            assertThat(profile.schemaNames()).containsExactly("schema");
                            assertThat(profile.files())
                                    .contains(
                                            new NamedFileDTO(
                                                    schema + "-AP-Con-Simple-SHACL.ttl",
                                                    List.of("constraints"),
                                                    shapes))
                                    .filteredOn(file -> file.fileId() == null)
                                    .isNotEmpty();
                        });
    }

    @Test
    void listProfiles_eachStyle_matchesByVersionIriAndFileName() {
        addSchema("Equipment", schemaWithVersion("urn:eq/1"), Lang.TURTLE);
        addSchema("Next", schemaWithVersion("urn:eq/2"), Lang.TURTLE);
        var cgmes = addFile("cgmes.ttl", CGMES_STYLE);
        var nc = addFile("nc.ttl", NC_STYLE);
        var shapes = addFile("eq.ttl", "");
        var converted = addFile("eq-more.ttl", "");

        assertThat(service.listProfiles("ws"))
                .containsExactly(
                        new ProfileDTO(
                                "AE",
                                nc,
                                List.of("Equipment"),
                                List.of(
                                        new NamedFileDTO(
                                                "eq.ttl", List.of("constraints"), shapes))),
                        new ProfileDTO(
                                "EQ",
                                cgmes,
                                List.of("Equipment"),
                                List.of(
                                        new NamedFileDTO(
                                                "eq-more.rdf", List.of("validation"), converted),
                                        new NamedFileDTO(
                                                "eq.ttl", List.of("constraints"), shapes))));
    }

    @Test
    void listProfiles_fileRenamedAndProfEdited_followsBoth() {
        addFile("nc.ttl", NC_STYLE);
        var shapes = addFile("eq.ttl", "");

        files.renameConstraintsFile("ws", shapes, "mine.ttl");
        assertThat(service.listProfiles("ws").getFirst().files())
                .containsExactly(new NamedFileDTO("eq.ttl", List.of("constraints"), null));

        files.replaceConstraintsFileText(
                "ws", profId("nc.ttl"), null, NC_STYLE.replace("/eq.ttl", "/mine.ttl"));
        assertThat(service.listProfiles("ws").getFirst().files())
                .containsExactly(new NamedFileDTO("mine.ttl", List.of("constraints"), shapes));
    }

    @ParameterizedTest
    @CsvSource({
        "my%20file.ttl, my file.ttl, my file.ttl",
        "my%20file.rdf, my file.ttl, my file.rdf",
        "netz%C3%BCbersicht.ttl, netzübersicht.ttl, netzübersicht.ttl",
        "my%20file.ttl, my%20file.ttl, my%20file.ttl",
        "a+b.ttl, a+b.ttl, a+b.ttl",
        "netz%FC.ttl, , netz%FC.ttl",
        "100%zz.ttl, , 100%zz.ttl",
    })
    void listProfiles_encodedArtifactName_findsTheFileAndShowsTheReadableName(
            String artifact, String stored, String shown) {
        addFile(
                "nc.ttl",
                NC_STYLE.replace("<https://example.org/ae/1/eq.ttl>", "\"" + artifact + "\""));
        var id = stored == null ? null : addFile(stored, "");

        assertThat(service.listProfiles("ws").getFirst().files())
                .containsExactly(new NamedFileDTO(shown, List.of("constraints"), id));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://example.org/eq.ttl?download=1",
                "https://example.org/eq.ttl?path=/files/other.ttl",
                "https://example.org/eq.ttl#shapes/1",
                "https://[broken/eq.ttl?download=1",
            })
    void listProfiles_artifactWithQueryOrFragment_dropsItFromIrisOnly(String iri) {
        addFile(
                "nc.ttl",
                NC_STYLE.replace(
                        "<https://example.org/ae/1/eq.ttl>", "<" + iri + ">, \"eq#1?.ttl\""));
        var shapes = addFile("eq.ttl", "");

        assertThat(service.listProfiles("ws").getFirst().files())
                .containsExactly(
                        new NamedFileDTO("eq#1?.ttl", List.of("constraints"), null),
                        new NamedFileDTO("eq.ttl", List.of("constraints"), shapes));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<urn:p> a prof:Profile",
                "<urn:p> a prof:Profile .",
                "<urn:p> a prof:Profile ; owl:versionIRI <urn:eq/1> .",
            })
    void listProfiles_fileWithoutUsableProfile_isNoProfFile(String text) {
        addFile("bad.ttl", PREFIXES + text);
        addFile("nc.ttl", NC_STYLE);

        assertThat(service.listProfiles("ws")).extracting(ProfileDTO::token).containsExactly("AE");
    }

    @Test
    void listProfiles_wrongKindsOfValues_keepsWhatIsUsable() {
        addSchema("Equipment", schemaWithVersion("urn:eq/1"), Lang.TURTLE);
        var id =
                addFile(
                        "odd.ttl",
                        PREFIXES
                                + """
                                [] a prof:Profile ; prof:hasToken [], " " ;
                                    owl:versionIRI [], "urn:eq/1" ;
                                    prof:hasResource "text", [], <urn:self> .
                                <urn:self> prof:hasResource <urn:self> ;
                                    prof:hasRole role:constraints, role:validation, "constraints" ;
                                    prof:hasArtifact [], <urn:x/>, "a.ttl", "b\\u0000.rdf" .
                                """);

        assertThat(service.listProfiles("ws"))
                .containsExactly(
                        new ProfileDTO(
                                "odd.ttl",
                                id,
                                List.of("Equipment"),
                                List.of(
                                        new NamedFileDTO(
                                                "a.ttl",
                                                List.of("constraints", "validation"),
                                                null),
                                        new NamedFileDTO(
                                                "b\u0000.rdf",
                                                List.of("constraints", "validation"),
                                                null))));
    }

    @Test
    void listProfiles_manyProfilesSharingManyArtifacts_isNoProfFile() {
        var artifacts =
                IntStream.range(0, 500)
                        .mapToObj("<urn:x/%d.ttl>"::formatted)
                        .collect(Collectors.joining(", "));
        var profiles =
                IntStream.range(0, 500)
                        .mapToObj(
                                "<urn:%d> a prof:Profile ; prof:hasResource <urn:r> .\n"::formatted)
                        .collect(Collectors.joining());
        addFile(
                "huge.ttl",
                PREFIXES
                        + profiles
                        + "<urn:r> prof:hasRole role:constraints ; prof:hasArtifact "
                        + artifacts
                        + " .");

        assertThat(service.listProfiles("ws")).isEmpty();
    }

    private UUID addFile(String name, String text) {
        return files.createConstraintsFile("ws", name, text).getId();
    }

    private UUID importFile(Path file) throws IOException {
        return files.importConstraintsFile(
                        "ws", file.getFileName().toString(), Files.readAllBytes(file), null, null)
                .getId();
    }

    private UUID profId(String name) {
        return files.listConstraintsFiles("ws").stream()
                .filter(file -> file.getName().equals(name))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    private void addSchema(String name, String text, Lang lang) {
        var graph = RDFParser.fromString(text, lang).base("http://example.org/").toGraph();
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.WRITE)) {
            transaction.createGraph(name, graph);
            transaction.commit("Added " + name);
        }
    }

    private static String schemaWithVersion(String versionIri) {
        return """
               @prefix owl: <http://www.w3.org/2002/07/owl#> .
               @prefix dcat: <http://www.w3.org/ns/dcat#> .
               <urn:schema> a owl:Ontology ; dcat:keyword "S" ; owl:versionIRI <%s> .
               """
                .formatted(versionIri);
    }
}
