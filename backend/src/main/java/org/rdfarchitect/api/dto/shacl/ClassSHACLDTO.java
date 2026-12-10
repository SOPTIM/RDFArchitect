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

import org.rdfarchitect.shacl.dto.SHACLToClassRelations;

import java.util.List;

/**
 * The SHACL shapes that mention a class.
 *
 * @param custom the shapes of each constraints file that mentions the class, ordered by file name
 * @param generated the shapes generated from the schema
 */
public record ClassSHACLDTO(List<FileClassRelationsDTO> custom, SHACLToClassRelations generated) {}
