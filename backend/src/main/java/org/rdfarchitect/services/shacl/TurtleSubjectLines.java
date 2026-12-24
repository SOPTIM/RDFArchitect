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

package org.rdfarchitect.services.shacl;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import org.apache.jena.riot.RiotException;
import org.apache.jena.riot.system.ErrorHandlerFactory;
import org.apache.jena.riot.system.ParserProfile;
import org.apache.jena.riot.system.RiotLib;
import org.apache.jena.riot.tokens.Token;
import org.apache.jena.riot.tokens.TokenType;
import org.apache.jena.riot.tokens.Tokenizer;
import org.apache.jena.riot.tokens.TokenizerText;
import org.rdfarchitect.database.ConstraintsFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds the line each subject of a Turtle document is written on.
 *
 * <p>A parse does not keep positions, so the text is read again with the tokenizer Jena's Turtle
 * parser is built on, which knows each token's line. A subject is the first token after a full stop
 * outside brackets. Directives take effect where they stand, as they do in the parser, and IRIs are
 * resolved as {@link ConstraintsFile} resolves them.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TurtleSubjectLines {

    private static final Set<String> DIRECTIVES = Set.of("prefix", "base", "version");

    private static final String BYTE_ORDER_MARK = "\uFEFF";

    /**
     * A statement of a Turtle document.
     *
     * @param subject the IRI of its subject, {@code null} if the subject has none
     * @param line the 1-based line it starts on
     */
    public record Statement(String subject, int line) {}

    /**
     * Returns the 1-based line each named subject's statement starts on.
     *
     * <p>The first statement wins where a subject is written more than once: it is where a reader
     * would start looking.
     *
     * @param turtle the Turtle text
     * @return the lines by subject IRI
     */
    public static Map<String, Integer> linesBySubject(String turtle) {
        return linesBySubject(statements(turtle));
    }

    /**
     * Returns the line the first statement of each named subject starts on.
     *
     * @param statements the statements of a text in their order
     * @return the lines by subject IRI
     */
    public static Map<String, Integer> linesBySubject(List<Statement> statements) {
        var lines = new HashMap<String, Integer>();
        for (var statement : statements) {
            if (statement.subject() != null) {
                lines.putIfAbsent(statement.subject(), statement.line());
            }
        }
        return Map.copyOf(lines);
    }

    /**
     * Returns the statements of a text in their order, without directives. A lexical error ends the
     * scan, as it ends the parse, so the statements after it are missing.
     *
     * @param turtle the Turtle text
     * @return the statements
     */
    public static List<Statement> statements(String turtle) {
        if (turtle == null || turtle.isEmpty()) {
            return List.of();
        }
        var profile =
                RiotLib.createParserProfile(
                        RiotLib.factoryRDF(),
                        ErrorHandlerFactory.errorHandlerNoLogging,
                        ConstraintsFile.iriResolver(),
                        false);
        // Lines are counted as the editor counts them, where a lone \r ends one too. The tokenizer
        // counts only \n, and reads a byte order mark as the start of a token.
        var text = turtle.replace("\r\n", "\n").replace('\r', '\n');
        if (text.startsWith(BYTE_ORDER_MARK)) {
            text = text.substring(1);
        }
        var tokens =
                TokenizerText.create()
                        .fromString(text)
                        .errorHandler(ErrorHandlerFactory.errorHandlerNoLogging)
                        .build();
        var statements = new ArrayList<Statement>();
        try {
            int depth = 0;
            boolean atSubject = true;
            while (tokens.hasNext()) {
                var token = tokens.next();
                if (atSubject && isDirective(token)) {
                    readDirective(token.getImage().toLowerCase(Locale.ROOT), tokens, profile);
                    continue;
                }
                // The full stop of a directive is read here too.
                if (atSubject && !token.hasType(TokenType.DOT)) {
                    statements.add(new Statement(iriOf(token, profile), (int) token.getLine()));
                }
                atSubject = false;
                switch (token.getType()) {
                    case LBRACKET, LPAREN, LT2, L_TRIPLE, L_ANN -> depth++;
                    case RBRACKET, RPAREN, GT2, R_TRIPLE, R_ANN -> depth--;
                    case DOT -> atSubject = depth <= 0;
                    default -> {
                        // Anything else neither nests nor ends a statement.
                    }
                }
            }
        } catch (RiotException _) {
            // The parser stops at the same place, so the graph holds nothing after it either.
        }
        return List.copyOf(statements);
    }

    private static String iriOf(Token token, ParserProfile profile) {
        if (!token.hasType(TokenType.IRI) && !token.hasType(TokenType.PREFIXED_NAME)) {
            return null;
        }
        var node = profile.create(null, token);
        return node.isURI() ? node.getURI() : null;
    }

    /** {@code @prefix}, {@code @base}, {@code @version}, or one of them in SPARQL's spelling. */
    private static boolean isDirective(Token token) {
        return token.hasType(TokenType.DIRECTIVE)
                || (token.hasType(TokenType.KEYWORD)
                        && DIRECTIVES.contains(token.getImage().toLowerCase(Locale.ROOT)));
    }

    /** Reads a directive's operands and applies it to {@code profile}, as the parser does. */
    private static void readDirective(String directive, Tokenizer tokens, ParserProfile profile) {
        switch (directive) {
            case "prefix" -> {
                var prefix = expect(tokens, TokenType.PREFIXED_NAME).getImage();
                var iri = expect(tokens, TokenType.IRI);
                profile.getPrefixMap()
                        .add(
                                prefix,
                                profile.resolveIRI(iri.getImage(), iri.getLine(), iri.getColumn()));
            }
            case "base" -> {
                var iri = expect(tokens, TokenType.IRI);
                profile.setBaseIRI(
                        profile.resolveIRI(iri.getImage(), iri.getLine(), iri.getColumn()));
            }
            case "version" -> {
                var version = next(tokens);
                // `VERSION "1.2"` with `@prefix` right after it reads as a literal with a
                // language tag, and the tag is the next directive.
                if (version.hasType(TokenType.LITERAL_LANG)) {
                    readDirective(version.getImage2(), tokens, profile);
                }
            }
            default -> throw new RiotException("Unknown directive @" + directive);
        }
    }

    private static Token expect(Tokenizer tokens, TokenType type) {
        var token = next(tokens);
        if (!token.hasType(type)) {
            throw new RiotException("Expected " + type + " in a directive, found " + token);
        }
        return token;
    }

    private static Token next(Tokenizer tokens) {
        if (!tokens.hasNext()) {
            throw new RiotException("A directive ends with the text");
        }
        return tokens.next();
    }
}
