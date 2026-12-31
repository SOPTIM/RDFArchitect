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

import org.rdfarchitect.api.dto.validation.ValidationSeverity;

import java.util.List;
import java.util.UUID;

/**
 * The problems found in the stored text of a constraints file.
 *
 * @param revision the revision of the text the lines refer to
 * @param schemasChecked whether the terms were checked against the schemas of the workspace; {@code
 *     false} if no schema could be read as a CIM profile or the file does not parse
 * @param skippedSchemas the schemas of the workspace the terms were not checked against, by name,
 *     because they are not CIM profiles or are header profiles; their terms are reported as unknown
 * @param findings the problems, ordered by line, those without a line last
 */
public record ConstraintsFileFindingsDTO(
        UUID fileId,
        String revision,
        boolean schemasChecked,
        List<String> skippedSchemas,
        List<ConstraintsFileFindingDTO> findings) {

    /** The check a finding comes from. */
    public enum FindingKind {
        /** Reading the shapes with Jena, including the prefix declarations files share. */
        SHACL,
        /** Checking the terms and the embedded SPARQL against the schemas. */
        SCHEMA
    }

    /**
     * One problem in a constraints file.
     *
     * @param code what the problem is: a cimvocabcheck code for {@code SCHEMA}, otherwise {@code
     *     SHACL_PARSE}, {@code PREFIX_CONFLICT} or {@code CHECK_FAILED}
     * @param term the IRI or variable the problem is about, {@code null} if none
     * @param line the 1-based line, {@code null} if unknown
     * @param column the 1-based column, {@code null} if unknown
     */
    public record ConstraintsFileFindingDTO(
            FindingKind kind,
            String code,
            ValidationSeverity severity,
            String message,
            String term,
            Integer line,
            Integer column) {}
}
