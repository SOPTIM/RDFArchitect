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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.controller.DownloadHeaders;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileDTO;
import org.rdfarchitect.api.dto.shacl.ConstraintsFileMapper;
import org.rdfarchitect.api.dto.shacl.CreateConstraintsFileRequestDTO;
import org.rdfarchitect.api.dto.shacl.RefusedUploadDTO;
import org.rdfarchitect.api.dto.shacl.RenameConstraintsFileRequestDTO;
import org.rdfarchitect.api.dto.shacl.ReplacedRevisionDTO;
import org.rdfarchitect.api.dto.shacl.TakenNameDTO;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.exception.database.ConstraintsFileNameTakenException;
import org.rdfarchitect.exception.database.ConstraintsFileNamesTakenException;
import org.rdfarchitect.exception.database.ConstraintsFilesRefusedException;
import org.rdfarchitect.services.shacl.files.CreateConstraintsFileUseCase;
import org.rdfarchitect.services.shacl.files.DeleteConstraintsFileUseCase;
import org.rdfarchitect.services.shacl.files.GetConstraintsFileTextUseCase;
import org.rdfarchitect.services.shacl.files.ImportConstraintsFilesUseCase;
import org.rdfarchitect.services.shacl.files.ImportConstraintsFilesUseCase.Upload;
import org.rdfarchitect.services.shacl.files.ListConstraintsFilesUseCase;
import org.rdfarchitect.services.shacl.files.RenameConstraintsFileUseCase;
import org.rdfarchitect.services.shacl.files.ReplaceConstraintsFileTextUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceName}/shacl/files")
@RequiredArgsConstructor
public class ConstraintsFilesRESTController {

    private static final String TURTLE = "text/turtle";
    private static final MediaType TURTLE_UTF8 =
            new MediaType("text", "turtle", StandardCharsets.UTF_8);
    private static final String ETAG_DESCRIPTION = "The file's revision as a strong entity tag.";

    /**
     * Names the revision of the text a response carries. Unlike {@code ETag}, a proxy that
     * compresses responses leaves it as it is.
     */
    public static final String REVISION_HEADER = "X-Constraints-File-Revision";

    private static final String REVISION_DESCRIPTION =
            "The file's revision, as If-Match takes it in quotes.";

    private static final String FILES_PATH = "/api/workspaces/{{}}/shacl/files";

    private static final Logger logger =
            LoggerFactory.getLogger(ConstraintsFilesRESTController.class);

    private final ListConstraintsFilesUseCase listConstraintsFilesUseCase;
    private final CreateConstraintsFileUseCase createConstraintsFileUseCase;
    private final ImportConstraintsFilesUseCase importConstraintsFilesUseCase;
    private final GetConstraintsFileTextUseCase getConstraintsFileTextUseCase;
    private final ReplaceConstraintsFileTextUseCase replaceConstraintsFileTextUseCase;
    private final RenameConstraintsFileUseCase renameConstraintsFileUseCase;
    private final DeleteConstraintsFileUseCase deleteConstraintsFileUseCase;
    private final ConstraintsFileMapper constraintsFileMapper;

    @Operation(
            summary = "List constraints files",
            description = "Lists the constraints files of the workspace, ordered by name.",
            tags = {"shacl"})
    @GetMapping
    public List<ConstraintsFileDTO> listConstraintsFiles(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName) {
        logger.info(
                "Received GET request: \"" + FILES_PATH + "\" from \"{}\".",
                workspaceName,
                originURL);
        var files =
                constraintsFileMapper.toDTOList(
                        listConstraintsFilesUseCase.listConstraintsFiles(workspaceName));
        logger.info(
                "Sending response to GET request: \"" + FILES_PATH + "\" to \"{}\".",
                workspaceName,
                originURL);
        return files;
    }

    @Operation(
            summary = "Create a constraints file",
            description =
                    "Creates a constraints file. Text that does not parse is stored; its parse"
                            + " error is part of the response.",
            tags = {"shacl"},
            responses = {
                @ApiResponse(
                        responseCode = "201",
                        headers = @Header(name = HttpHeaders.ETAG, description = ETAG_DESCRIPTION)),
                @ApiResponse(responseCode = "400", description = "The name is invalid."),
                @ApiResponse(
                        responseCode = "409",
                        description = "Another file holds the name; the body describes it.",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = ConstraintsFileDTO.class)))
            })
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ConstraintsFileDTO> createConstraintsFile(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @RequestBody CreateConstraintsFileRequestDTO request) {
        logger.info(
                "Received POST request: \"" + FILES_PATH + "\" from \"{}\".",
                workspaceName,
                originURL);
        var file =
                createConstraintsFileUseCase.createConstraintsFile(
                        workspaceName, request.name(), request.text());
        logger.info(
                "Sending response to POST request: \"" + FILES_PATH + "\" to \"{}\".",
                workspaceName,
                originURL);
        return withRevision(ResponseEntity.status(HttpStatus.CREATED), file);
    }

    @Operation(
            summary = "Import constraints files",
            description =
                    "Imports Turtle (.ttl), RDF/XML (.rdf, .xml, .owl) and N-Triples (.nt) files in"
                            + " one change, all of them or none. Turtle is stored as written"
                            + " without a byte order mark; the other formats are stored as Turtle"
                            + " under the base name with .ttl. In a name that is not allowed,"
                            + " invalid characters become _ and a reserved name gets a trailing _."
                            + " An upload replaces the text of the file that holds its name if"
                            + " replace lists that file with its current name and revision."
                            + " Turtle that does not parse is stored; its parse error is part of"
                            + " the response.",
            tags = {"shacl"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description =
                                "The created and replaced files, in the order of the uploads."),
                @ApiResponse(
                        responseCode = "400",
                        description = "No file is given, or replace is not a valid list."),
                @ApiResponse(
                        responseCode = "409",
                        description =
                                "Files that replace does not name hold names of uploads; the body"
                                        + " lists all of them.",
                        content =
                                @Content(
                                        array =
                                                @ArraySchema(
                                                        schema =
                                                                @Schema(
                                                                        implementation =
                                                                                TakenNameDTO
                                                                                        .class)))),
                @ApiResponse(
                        responseCode = "412",
                        description =
                                "A file to replace has another name or revision, does not hold the"
                                        + " name of an upload or does not exist."),
                @ApiResponse(
                        responseCode = "422",
                        description =
                                "Uploads cannot be imported: the extension is not supported, the"
                                        + " name is that of another upload, RDF/XML or N-Triples"
                                        + " does not parse, or Turtle or N-Triples is not UTF-8."
                                        + " The body lists all of them.",
                        content =
                                @Content(
                                        array =
                                                @ArraySchema(
                                                        schema =
                                                                @Schema(
                                                                        implementation =
                                                                                RefusedUploadDTO
                                                                                        .class))))
            })
    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<ConstraintsFileDTO> importConstraintsFiles(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The files to import.") @RequestParam("file")
                    List<MultipartFile> files,
            @Parameter(description = "The files whose text an upload may replace.")
                    @RequestPart(value = "replace", required = false)
                    List<ReplacedRevisionDTO> replace)
            throws IOException {
        logger.info(
                "Received POST request: \"" + FILES_PATH + "/import\" from \"{}\".",
                workspaceName,
                originURL);
        var uploads = new ArrayList<Upload>();
        for (var file : files) {
            uploads.add(new Upload(file.getOriginalFilename(), file.getBytes()));
        }
        var imported =
                importConstraintsFilesUseCase.importConstraintsFiles(
                        workspaceName, uploads, replace == null ? List.of() : replace);
        logger.info(
                "Sending response to POST request: \"" + FILES_PATH + "/import\" to \"{}\".",
                workspaceName,
                originURL);
        return constraintsFileMapper.toDTOList(imported);
    }

    @Operation(
            summary = "Get the text of a constraints file",
            description = "Returns the stored text, named after the file.",
            tags = {"shacl"},
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        headers = {
                            @Header(name = HttpHeaders.ETAG, description = ETAG_DESCRIPTION),
                            @Header(name = REVISION_HEADER, description = REVISION_DESCRIPTION),
                            @Header(name = HttpHeaders.CONTENT_DISPOSITION)
                        },
                        content = @Content(mediaType = TURTLE, schema = @Schema(type = "string"))),
                @ApiResponse(responseCode = "404", description = "The file is unknown.")
            })
    @GetMapping(path = "/{fileId}", produces = TURTLE)
    public ResponseEntity<String> getConstraintsFileText(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The id of the file.") @PathVariable UUID fileId) {
        logger.info(
                "Received GET request: \"" + FILES_PATH + "/{{}}\" from \"{}\".",
                workspaceName,
                fileId,
                originURL);
        var file = getConstraintsFileTextUseCase.getConstraintsFile(workspaceName, fileId);
        var headers = DownloadHeaders.attachment(file.getName());
        // This list replaces the one of WebConfig, so it names every header the page reads.
        headers.setAccessControlExposeHeaders(
                List.of(HttpHeaders.CONTENT_DISPOSITION, HttpHeaders.ETAG, REVISION_HEADER));
        logger.info(
                "Sending response to GET request: \"" + FILES_PATH + "/{{}}\" to \"{}\".",
                workspaceName,
                fileId,
                originURL);
        return ResponseEntity.ok()
                .headers(headers)
                .eTag(file.getRevision())
                .header(REVISION_HEADER, file.getRevision())
                .contentType(TURTLE_UTF8)
                .body(file.text());
    }

    @Operation(
            summary = "Replace the text of a constraints file",
            description =
                    "Stores the body exactly as received, provided the file still has the revision"
                            + " If-Match names; * matches any revision. Text that does not parse"
                            + " is stored; its parse error is part of the response.",
            tags = {"shacl"},
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content =
                                    @Content(
                                            mediaType = TURTLE,
                                            schema = @Schema(type = "string"))),
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        headers = @Header(name = HttpHeaders.ETAG, description = ETAG_DESCRIPTION)),
                @ApiResponse(
                        responseCode = "400",
                        description = "If-Match is missing or the body is not UTF-8."),
                @ApiResponse(responseCode = "404", description = "The file is unknown."),
                @ApiResponse(responseCode = "412", description = "The file has another revision."),
                @ApiResponse(
                        responseCode = "415",
                        description = "The body is not text/turtle in UTF-8.")
            })
    @PutMapping(path = "/{fileId}", consumes = TURTLE)
    public ResponseEntity<ConstraintsFileDTO> replaceConstraintsFileText(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The id of the file.") @PathVariable UUID fileId,
            @Parameter(description = "The revision the file has to have, quoted, or *.")
                    @RequestHeader(HttpHeaders.IF_MATCH)
                    String ifMatch,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.CONTENT_TYPE)
                    MediaType contentType,
            @RequestBody(required = false) byte[] body) {
        logger.info(
                "Received PUT request: \"" + FILES_PATH + "/{{}}\" from \"{}\".",
                workspaceName,
                fileId,
                originURL);
        if (contentType.getCharset() != null
                && !StandardCharsets.UTF_8.equals(contentType.getCharset())) {
            throw new ResponseStatusException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE, "The text has to be UTF-8.");
        }
        var text = ConstraintsFile.decodeUtf8(body == null ? new byte[0] : body);
        if (text == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The text is not UTF-8.");
        }
        var file =
                replaceConstraintsFileTextUseCase.replaceConstraintsFileText(
                        workspaceName, fileId, expectedRevision(ifMatch), text);
        logger.info(
                "Sending response to PUT request: \"" + FILES_PATH + "/{{}}\" to \"{}\".",
                workspaceName,
                fileId,
                originURL);
        return withRevision(ResponseEntity.ok(), file);
    }

    @Operation(
            summary = "Rename a constraints file",
            tags = {"shacl"},
            responses = {
                @ApiResponse(responseCode = "200"),
                @ApiResponse(responseCode = "400", description = "The name is invalid."),
                @ApiResponse(responseCode = "404", description = "The file is unknown."),
                @ApiResponse(
                        responseCode = "409",
                        description = "Another file holds the name; the body describes it.",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = ConstraintsFileDTO.class)))
            })
    @PatchMapping(path = "/{fileId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ConstraintsFileDTO renameConstraintsFile(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The id of the file.") @PathVariable UUID fileId,
            @RequestBody RenameConstraintsFileRequestDTO request) {
        logger.info(
                "Received PATCH request: \"" + FILES_PATH + "/{{}}\" from \"{}\".",
                workspaceName,
                fileId,
                originURL);
        var renamed =
                renameConstraintsFileUseCase.renameConstraintsFile(
                        workspaceName, fileId, request.name());
        logger.info(
                "Sending response to PATCH request: \"" + FILES_PATH + "/{{}}\" to \"{}\".",
                workspaceName,
                fileId,
                originURL);
        return constraintsFileMapper.toDTO(renamed);
    }

    @Operation(
            summary = "Delete a constraints file",
            tags = {"shacl"},
            responses = {
                @ApiResponse(responseCode = "204"),
                @ApiResponse(responseCode = "404", description = "The file is unknown.")
            })
    @DeleteMapping("/{fileId}")
    public ResponseEntity<Void> deleteConstraintsFile(
            @Parameter(description = "The name/url of the inquirer.")
                    @RequestHeader(
                            value = HttpHeaders.ORIGIN,
                            required = false,
                            defaultValue = "unknown")
                    String originURL,
            @Parameter(description = "The name of the workspace.") @PathVariable
                    String workspaceName,
            @Parameter(description = "The id of the file.") @PathVariable UUID fileId) {
        logger.info(
                "Received DELETE request: \"" + FILES_PATH + "/{{}}\" from \"{}\".",
                workspaceName,
                fileId,
                originURL);
        deleteConstraintsFileUseCase.deleteConstraintsFile(workspaceName, fileId);
        logger.info(
                "Sending response to DELETE request: \"" + FILES_PATH + "/{{}}\" to \"{}\".",
                workspaceName,
                fileId,
                originURL);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ConstraintsFileNameTakenException.class)
    public ResponseEntity<ConstraintsFileDTO> handleNameTaken(ConstraintsFileNameTakenException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(constraintsFileMapper.toDTO(e.getHolder()));
    }

    @ExceptionHandler(ConstraintsFileNamesTakenException.class)
    public ResponseEntity<List<TakenNameDTO>> handleNamesTaken(
            ConstraintsFileNamesTakenException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(
                        e.getHolders().entrySet().stream()
                                .map(
                                        taken ->
                                                new TakenNameDTO(
                                                        taken.getKey(),
                                                        constraintsFileMapper.toDTO(
                                                                taken.getValue())))
                                .toList());
    }

    @ExceptionHandler(ConstraintsFilesRefusedException.class)
    public ResponseEntity<List<RefusedUploadDTO>> handleRefused(
            ConstraintsFilesRefusedException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(e.getRefused());
    }

    private ResponseEntity<ConstraintsFileDTO> withRevision(
            ResponseEntity.BodyBuilder response, ConstraintsFile file) {
        return response.eTag(file.getRevision()).body(constraintsFileMapper.toDTO(file));
    }

    /**
     * Returns the revision a strong entity tag names, {@code null} for {@code *}. A weak tag keeps
     * its {@code W/} and so never matches, as a strong comparison requires.
     */
    private static String expectedRevision(String ifMatch) {
        var tag = ifMatch.strip();
        if (tag.equals("*")) {
            return null;
        }
        return tag.length() >= 2 && tag.startsWith("\"") && tag.endsWith("\"")
                ? tag.substring(1, tag.length() - 1)
                : tag;
    }
}
