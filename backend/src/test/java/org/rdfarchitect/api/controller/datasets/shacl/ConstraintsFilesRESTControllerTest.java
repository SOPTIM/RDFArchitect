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

package org.rdfarchitect.api.controller.datasets.shacl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.jena.query.ReadWrite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileMapper;
import org.rdfarchitect.config.FrontendConfig;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.config.WebConfig;
import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseAdapter;
import org.rdfarchitect.database.inmemory.InMemoryDatabaseImpl;
import org.rdfarchitect.exception.handlers.GenericExceptionHandler;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;
import org.rdfarchitect.services.shacl.files.ConstraintsFileService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class ConstraintsFilesRESTControllerTest {

    private static final String FILES = "/api/workspaces/ws/shacl/files";
    private static final String TEXT = "<urn:s> <urn:p> <urn:o> .\r\n";

    /** A frontend on another origin than the API, as in development. */
    private static final String FRONTEND_URL = "http://localhost:1407";

    /** "# é" in ISO-8859-1, which is no valid UTF-8. */
    private static final byte[] NOT_UTF8 = {'#', ' ', (byte) 0xE9, '\n'};

    private static final String RDF_XML =
            """
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description rdf:about="urn:s"><rdf:type rdf:resource="urn:o"/></rdf:Description>
            </rdf:RDF>
            """;

    private final ObjectMapper json = new ObjectMapper();
    private DatabasePort databasePort;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SessionContext.setSessionId(UUID.randomUUID().toString());
        databasePort = new InMemoryDatabaseAdapter(new InMemoryDatabaseImpl(new SchemaConfig()));
        databasePort.createDataset("ws");
        var service = new ConstraintsFileService(databasePort);
        mockMvc =
                MockMvcBuilders.standaloneSetup(
                                new ConstraintsFilesRESTController(
                                        service,
                                        service,
                                        service,
                                        service,
                                        service,
                                        service,
                                        service,
                                        Mappers.getMapper(ConstraintsFileMapper.class)))
                        .setControllerAdvice(new GenericExceptionHandler())
                        .addFilters(corsOfWebConfig())
                        .build();
    }

    @AfterEach
    void tearDown() {
        SessionContext.clear();
    }

    @Test
    void createReplaceRenameDelete_eachRequest_isOneNamedChange() throws Exception {
        var created = body(create("a.ttl", "").andExpect(status().isCreated()));
        var id = created.get("id").asText();

        mockMvc.perform(
                        put(FILES + "/" + id)
                                .header(HttpHeaders.IF_MATCH, etag(created))
                                .contentType("text/turtle")
                                .content(TEXT))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + revisionOf(TEXT) + "\""));
        mockMvc.perform(
                        patch(FILES + "/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\": \"b.ttl\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("b.ttl"));
        mockMvc.perform(get(FILES + "/" + id))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + revisionOf(TEXT) + "\""))
                .andExpect(
                        header().string(
                                        ConstraintsFilesRESTController.REVISION_HEADER,
                                        revisionOf(TEXT)))
                .andExpect(
                        header().string(
                                        HttpHeaders.CONTENT_DISPOSITION,
                                        "attachment; filename=\"b.ttl\"; filename*=UTF-8''b.ttl"))
                .andExpect(
                        result ->
                                assertThat(
                                                result.getResponse()
                                                        .getContentAsString(StandardCharsets.UTF_8))
                                        .isEqualTo(TEXT));
        mockMvc.perform(delete(FILES + "/" + id)).andExpect(status().isNoContent());

        assertThat(databasePort.listChanges("ws"))
                .extracting(WorkspaceChangeLogEntry::message)
                .startsWith(
                        "Deleted b.ttl",
                        "Renamed a.ttl to b.ttl",
                        "Changed a.ttl",
                        "Created a.ttl");
    }

    @Test
    void getText_requestFromAnotherOrigin_exposesTheRevision() throws Exception {
        var id = body(create("a.ttl", TEXT)).get("id").asText();

        var response =
                mockMvc.perform(get(FILES + "/" + id).header(HttpHeaders.ORIGIN, FRONTEND_URL))
                        .andExpect(status().isOk())
                        .andExpect(
                                header().string(
                                                HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                                                FRONTEND_URL))
                        .andReturn()
                        .getResponse();

        assertThat(response.getHeaders(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS))
                .flatMap(value -> List.of(value.split(",\\s*")))
                .contains(
                        ConstraintsFilesRESTController.REVISION_HEADER,
                        HttpHeaders.ETAG,
                        HttpHeaders.CONTENT_DISPOSITION);
    }

    @Test
    void createAndRename_takenName_answerConflictWithTheHolder() throws Exception {
        var holder = body(create("a.ttl", TEXT));
        var other = body(create("b.ttl", ""));

        create("a.ttl", "")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.id").value(holder.get("id").asText()));
        mockMvc.perform(
                        patch(FILES + "/" + other.get("id").asText())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\": \"a.ttl\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.revision").value(revisionOf(TEXT)));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {
                "current | text/turtle                    | 200",
                "*       | text/turtle;charset=UTF-8      | 200",
                "stale   | text/turtle                    | 412",
                "none    | text/turtle                    | 400",
                "current | text/turtle;charset=ISO-8859-1 | 415",
                "current | text/turtle;charset=x-bogus    | 415",
            })
    void replaceText_ifMatchAndContentType_answersWithTheirStatus(
            String ifMatch, String contentType, int expected) throws Exception {
        var file = body(create("a.ttl", ""));
        var request =
                put(FILES + "/" + file.get("id").asText()).contentType(contentType).content(TEXT);
        if (ifMatch != null) {
            request.header(
                    HttpHeaders.IF_MATCH,
                    switch (ifMatch) {
                        case "current" -> etag(file);
                        case "stale" -> "\"" + revisionOf("older") + "\"";
                        default -> ifMatch;
                    });
        }

        mockMvc.perform(request).andExpect(status().is(expected));
    }

    @Test
    void replaceText_bodyNotUtf8_answersBadRequest() throws Exception {
        var file = body(create("a.ttl", ""));

        mockMvc.perform(
                        put(FILES + "/" + file.get("id").asText())
                                .header(HttpHeaders.IF_MATCH, etag(file))
                                .contentType("text/turtle")
                                .content(NOT_UTF8))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {
                "upload/EQ.ttl | turtle   | 200 | EQ.ttl",
                "EQ.RDF        | rdfxml   | 200 | EQ.ttl",
                "EQ.nt         | ntriples | 200 | EQ.ttl",
                "CON.ttl       | turtle   | 200 | CON_.ttl",
                "a;b:c.TTL     | turtle   | 200 | a_b_c.TTL",
                "con.rdf       | rdfxml   | 200 | con_.ttl",
                "EQ.rdf        | turtle   | 422 | none",
                "EQ.jsonld     | turtle   | 422 | none",
                "EQ.trig       | turtle   | 422 | none",
                "EQ.xyz        | turtle   | 422 | none",
                "EQ            | turtle   | 422 | none",
                "EQ.nt         | broken   | 422 | none",
                "EQ.nt         | cut off  | 422 | none",
                "EQ.ttl        | latin1   | 422 | none",
                "EQ.nt         | latin1   | 422 | none",
            })
    void importFile_uploadInEachFormat_storesUnderTheNameOfItsFormat(
            String uploadName, String content, int expected, String storedName) throws Exception {
        var bytes =
                switch (content) {
                    case "rdfxml" -> utf8(RDF_XML);
                    case "ntriples" ->
                            utf8(
                                    "<urn:s> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <urn:o> .\n");
                    case "broken" -> utf8("<urn:s> <urn:p>");
                    case "cut off" -> utf8("<urn:s> <urn:p> \"o\"^^");
                    case "latin1" -> NOT_UTF8;
                    default -> utf8("\uFEFF" + TEXT);
                };

        var result =
                mockMvc.perform(
                                multipart(FILES + "/import")
                                        .file(
                                                new MockMultipartFile(
                                                        "file", uploadName, null, bytes)))
                        .andExpect(status().is(expected));

        if (storedName == null) {
            assertThat(body(result).get(0).get("fileName").asText()).isEqualTo(uploadName);
            assertThat(body(result).get(0).get("reason").asText()).isNotBlank();
        } else {
            var file = file(UUID.fromString(body(result).get(0).get("id").asText()));
            assertThat(file.getName()).isEqualTo(storedName);
            assertThat(file.getParseError()).isNull();
            assertThat(file.text()).doesNotStartWith("\uFEFF").contains("urn:s");
        }
    }

    @Test
    void importFile_nameThatIsTooLong_cutsItAndKeepsTheExtension() throws Exception {
        importFiles("a".repeat(250) + ".ttl")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("a".repeat(196) + ".ttl"));
    }

    @Test
    void importFile_nameTakenOnceMadeValid_answersConflictWithTheHolder() throws Exception {
        create("a_b.ttl", TEXT);

        importFiles("a;b.ttl")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$[0].holder.name").value("a_b.ttl"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void importFile_turtleThatDoesNotParse_storesItWithItsParseError(boolean replacing)
            throws Exception {
        var undeclaredPrefix =
                "@prefix sh: <http://www.w3.org/ns/shacl#> .\n"
                        + "<urn:shape> a sh:NodeShape ;\n"
                        + "    dct:title \"Shape\" .\n";
        var request = multipart(FILES + "/import").file(upload("EQ.ttl", undeclaredPrefix));
        if (replacing) {
            request.file(replace(body(create("EQ.ttl", TEXT))));
        }

        var result =
                mockMvc.perform(request)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].parseError.line").value(3));

        var file = file(UUID.fromString(body(result).get(0).get("id").asText()));
        assertThat(file.text()).isEqualTo(undeclaredPrefix);
        assertThat(file.getParseError()).isNotNull();
    }

    @Test
    void importFiles_someNamesTaken_replacesAndCreatesInOneChange() throws Exception {
        var eq = body(create("EQ.ttl", ""));
        var tp = body(create("TP.ttl", ""));
        create("SV.ttl", "");

        var before = databasePort.listChanges("ws").size();
        importFiles("EQ.ttl", "TP.nt", "SSH.ttl")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$[*].fileName", contains("EQ.ttl", "TP.nt")))
                .andExpect(jsonPath("$[*].holder.name", contains("EQ.ttl", "TP.ttl")));
        assertThat(texts()).containsOnlyKeys("EQ.ttl", "TP.ttl", "SV.ttl").containsValue("");
        assertThat(databasePort.listChanges("ws")).hasSize(before);

        importFiles(List.of(eq, tp), "EQ.ttl", "TP.nt", "SSH.ttl")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", contains("EQ.ttl", "TP.ttl", "SSH.ttl")))
                .andExpect(jsonPath("$[0].id").value(eq.get("id").asText()));

        assertThat(texts()).containsOnlyKeys("EQ.ttl", "TP.ttl", "SSH.ttl", "SV.ttl");
        assertThat(texts()).containsEntry("EQ.ttl", TEXT).containsEntry("SV.ttl", "");
        assertThat(databasePort.listChanges("ws"))
                .hasSize(before + 1)
                .first()
                .extracting(WorkspaceChangeLogEntry::message)
                .isEqualTo("Imported 3 constraints files");
    }

    @Test
    void importFiles_fileToReplaceChangedMeanwhile_changesNothing() throws Exception {
        var eq = body(create("EQ.ttl", ""));
        var tp = body(create("TP.ttl", ""));
        mockMvc.perform(
                        put(FILES + "/" + eq.get("id").asText())
                                .header(HttpHeaders.IF_MATCH, "*")
                                .contentType("text/turtle")
                                .content("# theirs\n"))
                .andExpect(status().isOk());
        var before = databasePort.listChanges("ws").size();

        importFiles(List.of(eq, tp), "EQ.ttl", "TP.ttl", "SSH.ttl")
                .andExpect(status().isPreconditionFailed());

        assertThat(texts()).isEqualTo(Map.of("EQ.ttl", "# theirs\n", "TP.ttl", ""));
        assertThat(databasePort.listChanges("ws")).hasSize(before);
    }

    @ParameterizedTest
    @CsvSource({
        "renamed and changed, C.ttl, 200",
        "renamed, C.ttl, 200",
        "renamed to another upload, B.ttl, 409",
        "deleted, , 200"
    })
    void importFiles_nameToReplaceFreedMeanwhile_changesNothing(
            String change, String newName, int importedAgain) throws Exception {
        var a = body(create("A.ttl", ""));
        var file = FILES + "/" + a.get("id").asText();
        if (newName == null) {
            mockMvc.perform(delete(file)).andExpect(status().isNoContent());
        } else {
            mockMvc.perform(
                            patch(file)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"name\": \"" + newName + "\"}"))
                    .andExpect(status().isOk());
        }
        if (change.equals("renamed and changed")) {
            mockMvc.perform(
                            put(file)
                                    .header(HttpHeaders.IF_MATCH, "*")
                                    .contentType("text/turtle")
                                    .content("# theirs\n"))
                    .andExpect(status().isOk());
        }
        var before = texts();
        var changes = databasePort.listChanges("ws").size();

        importFiles(List.of(a), "A.ttl", "B.ttl").andExpect(status().isPreconditionFailed());

        assertThat(texts()).isEqualTo(before);
        assertThat(databasePort.listChanges("ws")).hasSize(changes);
        importFiles("A.ttl", "B.ttl").andExpect(status().is(importedAgain));
    }

    @Test
    void importFiles_noFileOrInvalidReplaceList_answersBadRequest() throws Exception {
        mockMvc.perform(multipart(FILES + "/import")).andExpect(status().isBadRequest());
        mockMvc.perform(
                        multipart(FILES + "/import")
                                .file(upload("EQ.ttl", TEXT))
                                .file(
                                        new MockMultipartFile(
                                                "replace",
                                                "blob",
                                                MediaType.APPLICATION_JSON_VALUE,
                                                utf8("[{\"fileId\": \"no id\"}]"))))
                .andExpect(status().isBadRequest());

        assertThat(texts()).isEmpty();
    }

    @Test
    void importFiles_someRefused_storesNothingAndNamesEach() throws Exception {
        mockMvc.perform(
                        multipart(FILES + "/import")
                                .file(upload("EQ.ttl", TEXT))
                                .file(upload("EQ-PROF.rdf", "<rdf:RDF"))
                                .file(upload("readme.pdf", "%PDF"))
                                .file(upload("EQ.nt", TEXT))
                                .file(upload("cut-off.nt", "<urn:s> <urn:p> \"o\"^^"))
                                .file(new MockMultipartFile("file", "latin1.nt", null, NOT_UTF8)))
                .andExpect(status().is(422))
                .andExpect(
                        jsonPath(
                                "$[*].fileName",
                                contains(
                                        "EQ-PROF.rdf",
                                        "readme.pdf",
                                        "EQ.nt",
                                        "cut-off.nt",
                                        "latin1.nt")))
                .andExpect(jsonPath("$[2].reason", containsString("'EQ.ttl'")))
                .andExpect(jsonPath("$[3].reason", containsString("middle of a term")))
                .andExpect(jsonPath("$[4].reason", containsString("UTF-8")));

        assertThat(texts()).isEmpty();
    }

    /** Applies the CORS rules of {@link WebConfig} for a frontend at {@link #FRONTEND_URL}. */
    private static CorsFilter corsOfWebConfig() {
        var frontend = new FrontendConfig();
        frontend.setUrl(FRONTEND_URL);
        frontend.setAccessRoute("/api");
        var registry =
                new CorsRegistry() {
                    Map<String, CorsConfiguration> configurations() {
                        return getCorsConfigurations();
                    }
                };
        new WebConfig(frontend).addCorsMappings(registry);
        var source = new UrlBasedCorsConfigurationSource();
        source.setCorsConfigurations(registry.configurations());
        return new CorsFilter(source);
    }

    /** The files an import may replace, as the browser sends them. */
    private static MockMultipartFile replace(JsonNode... files) {
        return new MockMultipartFile(
                "replace",
                "blob",
                MediaType.APPLICATION_JSON_VALUE,
                utf8(
                        Stream.of(files)
                                .map(
                                        file ->
                                                "{\"fileId\": %s, \"name\": %s, \"revision\": %s}"
                                                        .formatted(
                                                                file.get("id"),
                                                                file.get("name"),
                                                                file.get("revision")))
                                .collect(Collectors.joining(",", "[", "]"))));
    }

    private ResultActions create(String name, String text) throws Exception {
        return mockMvc.perform(
                post(FILES)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                json.writeValueAsString(
                                        json.createObjectNode()
                                                .put("name", name)
                                                .put("text", text))));
    }

    /** Imports a file with {@link #TEXT} under each name. */
    private ResultActions importFiles(String... uploadNames) throws Exception {
        return importFiles(List.of(), uploadNames);
    }

    private ResultActions importFiles(List<JsonNode> replaced, String... uploadNames)
            throws Exception {
        var request = multipart(FILES + "/import");
        for (var uploadName : uploadNames) {
            request.file(upload(uploadName, TEXT));
        }
        if (!replaced.isEmpty()) {
            request.file(replace(replaced.toArray(JsonNode[]::new)));
        }
        return mockMvc.perform(request);
    }

    private static MockMultipartFile upload(String uploadName, String content) {
        return new MockMultipartFile("file", uploadName, null, utf8(content));
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** The stored texts by file name. */
    private Map<String, String> texts() {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.READ)) {
            return transaction.constraintsFiles().values().stream()
                    .collect(Collectors.toMap(ConstraintsFile::getName, ConstraintsFile::text));
        }
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private ConstraintsFile file(UUID id) {
        try (var transaction = databasePort.beginTransaction("ws", ReadWrite.READ)) {
            return transaction.constraintsFiles().get(id);
        }
    }

    private static String etag(JsonNode file) {
        return "\"" + file.get("revision").asText() + "\"";
    }

    private static String revisionOf(String text) {
        return new ConstraintsFile(UUID.randomUUID(), "x.ttl", text).getRevision();
    }
}
