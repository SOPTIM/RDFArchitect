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

import java.util.List;

/**
 * The terms the constraints of a workspace can refer to: those its schemas declare and the SHACL
 * vocabulary.
 *
 * @param schemas the names of the workspace's schemas
 * @param terms the terms, each IRI once
 */
public record ConstraintsVocabularyDTO(List<String> schemas, List<VocabularyTermDTO> terms) {

    /**
     * A term.
     *
     * @param label the label, {@code null} if there is none
     * @param comment the comment as stored, possibly with HTML, {@code null} if there is none
     * @param schemas the schemas that declare the term, as indexes into the list of names; empty
     *     for a SHACL term
     */
    public record VocabularyTermDTO(
            String iri, TermKind kind, String label, String comment, List<Integer> schemas) {}

    /** What a term is. {@code INDIVIDUAL} is any other SHACL term, such as a severity. */
    public enum TermKind {
        CLASS,
        PROPERTY,
        ENUM_ENTRY,
        INDIVIDUAL
    }
}
