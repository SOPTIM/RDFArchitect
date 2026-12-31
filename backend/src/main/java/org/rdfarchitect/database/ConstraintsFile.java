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

package org.rdfarchitect.database;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Triple;
import org.apache.jena.irix.IRIException;
import org.apache.jena.irix.IRIxResolver;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RDFParserBuilder;
import org.apache.jena.riot.RiotException;
import org.apache.jena.riot.RiotParseException;
import org.apache.jena.riot.system.ErrorHandlerFactory;
import org.apache.jena.riot.system.StreamRDF;
import org.apache.jena.riot.system.StreamRDFBase;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.models.cim.rdf.resources.PROF;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A Turtle file of SHACL constraints in a workspace, stored as written.
 *
 * <p>Immutable, so that versions of the workspace share the files they did not change. The text is
 * kept deflated, because every version in the history holds one.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConstraintsFile {

    @EqualsAndHashCode.Include private final UUID id;

    @EqualsAndHashCode.Include private final String name;

    /** The lowercase hex SHA-256 of the text's UTF-8 bytes. */
    @EqualsAndHashCode.Include private final String revision;

    /** Where the text stops being Turtle, or {@code null} if it parses. */
    private final ParseError parseError;

    /** Whether the text parses and declares a {@code prof:Profile}. */
    private final boolean profFile;

    @Getter(AccessLevel.NONE)
    private final byte[] deflatedText;

    /**
     * Where and why a text does not parse as Turtle.
     *
     * @param line the line Jena's parser stopped at, {@code -1} if unknown
     * @param column the column Jena's parser stopped at, {@code -1} if unknown
     * @param message the parser's message
     */
    public record ParseError(long line, long column, String message) {}

    /**
     * A text that was parsed once, to be stored under an id and name that are known only later,
     * such as those of the file it replaces.
     */
    public static final class ParsedText {

        private final String revision;
        private final ParseError parseError;
        private final boolean profFile;
        private final byte[] deflatedText;

        private ParsedText(
                String revision, ParseError parseError, boolean profFile, byte[] deflatedText) {
            this.revision = revision;
            this.parseError = parseError;
            this.profFile = profFile;
            this.deflatedText = deflatedText;
        }

        /**
         * Parses a text.
         *
         * @param text the text to store
         * @return the text with its revision and parse error
         */
        public static ParsedText of(String text) {
            var bytes = text.getBytes(StandardCharsets.UTF_8);
            var profiles = new ProfileDetector();
            var parseError = parse(bytes, profiles);
            return new ParsedText(
                    sha256Hex(bytes),
                    parseError,
                    parseError == null && profiles.found,
                    deflate(bytes));
        }
    }

    /** Notes whether the triples of a text declare a profile. */
    private static final class ProfileDetector extends StreamRDFBase {

        private boolean found;

        @Override
        public void triple(Triple triple) {
            found |=
                    triple.getObject().equals(PROF.profile.asNode())
                            && triple.getPredicate().equals(RDF.type.asNode());
        }
    }

    /**
     * Creates a file and parses its text once.
     *
     * @param id the file's id
     * @param name the file's name, which has to follow {@link SchemaNames#validate}
     * @param text the text to store
     * @throws org.rdfarchitect.exception.graph.InvalidSchemaNameException if the name is invalid
     */
    public ConstraintsFile(UUID id, String name, String text) {
        this(id, name, ParsedText.of(text));
    }

    /**
     * Creates a file from a text parsed before.
     *
     * @param id the file's id
     * @param name the file's name, which has to follow {@link SchemaNames#validate}
     * @param text the parsed text to store
     * @throws org.rdfarchitect.exception.graph.InvalidSchemaNameException if the name is invalid
     */
    public ConstraintsFile(UUID id, String name, ParsedText text) {
        this(
                id,
                SchemaNames.validate(name),
                text.revision,
                text.parseError,
                text.profFile,
                text.deflatedText);
    }

    /**
     * Returns the text of this file as parsed, to store it under another id without parsing it
     * again.
     *
     * @return the parsed text
     */
    public ParsedText parsedText() {
        return new ParsedText(revision, parseError, profFile, deflatedText);
    }

    /**
     * Returns this file under another name, sharing its text.
     *
     * @param newName the new name, which has to follow {@link SchemaNames#validate}
     * @return the renamed file
     * @throws org.rdfarchitect.exception.graph.InvalidSchemaNameException if the name is invalid
     */
    public ConstraintsFile withName(String newName) {
        return new ConstraintsFile(
                id, SchemaNames.validate(newName), revision, parseError, profFile, deflatedText);
    }

    /** Returns the stored text. */
    public String text() {
        return new String(bytes(), StandardCharsets.UTF_8);
    }

    /**
     * Parses the text into a new graph, with the prefixes it declares.
     *
     * @return the graph, {@code null} if the text does not parse
     */
    public Graph parseGraph() {
        if (parseError != null) {
            return null;
        }
        var graph = GraphFactory.createDefaultGraph();
        parser(bytes()).parse(graph);
        return graph;
    }

    /**
     * Decodes UTF-8 bytes, refusing malformed ones rather than replacing them.
     *
     * @param bytes the bytes to decode
     * @return the text, {@code null} if the bytes are not valid UTF-8
     */
    public static String decodeUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException _) {
            return null;
        }
    }

    private byte[] bytes() {
        try (var in = new InflaterInputStream(new ByteArrayInputStream(deflatedText))) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ParseError parse(byte[] text, StreamRDF sink) {
        try {
            parser(text).parse(sink);
            return null;
        } catch (RiotParseException e) {
            return new ParseError(e.getLine(), e.getCol(), e.getOriginalMessage());
        } catch (RuntimeException e) {
            return new ParseError(-1, -1, parseFailure(e));
        }
    }

    /**
     * Returns why Jena could not parse a text, for the user.
     *
     * @param e what the parser threw
     * @return the parser's message, or a general one if it failed without a message for the user
     */
    public static String parseFailure(RuntimeException e) {
        // An IRIException comes from an IRI that the tokenizer accepts but the resolver refuses,
        // such as a base with a bad port.
        if (e instanceof RiotException || e instanceof IRIException) {
            return e.getMessage();
        }
        // Jena fails to format its own message where the end of the text cuts off a term.
        return "The parser stopped without a reason. The text may end in the middle of a term.";
    }

    /**
     * Returns how constraints files resolve IRIs: against a base the text declares, never against
     * one of the system, so a text means the same on every machine. A relative IRI without a base
     * is kept as written.
     *
     * @return a new resolver, because a base the text declares changes it
     */
    public static IRIxResolver iriResolver() {
        return IRIxResolver.create().noBase().allowRelative(true).build();
    }

    /** Reads bytes rather than a string, because Jena skips a byte order mark only there. */
    private static RDFParserBuilder parser(byte[] text) {
        return RDFParser.source(new ByteArrayInputStream(text))
                .lang(Lang.TURTLE)
                .resolver(iriResolver())
                .errorHandler(ErrorHandlerFactory.errorHandlerExceptionOnError());
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] deflate(byte[] bytes) {
        var deflated = new ByteArrayOutputStream();
        try (var out = new DeflaterOutputStream(deflated)) {
            out.write(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return deflated.toByteArray();
    }
}
