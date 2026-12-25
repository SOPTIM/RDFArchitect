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
import java.util.UUID;

/**
 * A profile that a PROF file of the workspace describes.
 *
 * @param token the short name of the profile, or the name of its PROF file if it has none
 * @param profFileId the PROF file
 * @param schemaNames the schemas that belong to the profile, ordered by name
 * @param files the constraints files the profile names, ordered by name
 */
public record ProfileDTO(
        String token, UUID profFileId, List<String> schemaNames, List<NamedFileDTO> files) {

    /**
     * A constraints file as the profile names it.
     *
     * @param name the last path segment of the artifact IRI, percent-decoded unless a file has the
     *     name as written
     * @param roles {@code constraints}, {@code validation} or both
     * @param fileId the file of the workspace with this name, {@code null} if there is none
     */
    public record NamedFileDTO(String name, List<String> roles, UUID fileId) {}
}
