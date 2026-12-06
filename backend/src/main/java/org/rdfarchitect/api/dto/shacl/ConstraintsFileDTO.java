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

package org.rdfarchitect.api.dto.shacl;

import org.rdfarchitect.database.ConstraintsFile;

import java.util.UUID;

/**
 * A constraints file without its text.
 *
 * @param revision the lowercase hex SHA-256 of the text's UTF-8 bytes, the file's ETag unquoted
 * @param parseError where the text stops being Turtle, {@code null} if it parses
 */
public record ConstraintsFileDTO(UUID id, String name, String revision, ParseErrorDTO parseError) {

    /**
     * Where and why a text does not parse as Turtle.
     *
     * @param line the 1-based line, {@code null} if unknown
     * @param column the 1-based column, {@code null} if unknown
     */
    public record ParseErrorDTO(Long line, Long column, String message) {}

    /**
     * Describes a constraints file.
     *
     * @param file the file
     * @return its description
     */
    public static ConstraintsFileDTO of(ConstraintsFile file) {
        var error = file.getParseError();
        return new ConstraintsFileDTO(
                file.getId(),
                file.getName(),
                file.getRevision(),
                error == null
                        ? null
                        : new ParseErrorDTO(
                                known(error.line()), known(error.column()), error.message()));
    }

    private static Long known(long position) {
        return position < 0 ? null : position;
    }
}
