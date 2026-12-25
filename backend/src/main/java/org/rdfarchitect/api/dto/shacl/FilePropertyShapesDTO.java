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

import org.rdfarchitect.shacl.dto.PropertyShape;

import java.util.List;
import java.util.UUID;

/**
 * The property shapes of one constraints file that mention an attribute or association.
 *
 * @param namespaces the prefixes the file declares, as Turtle
 * @param appliesVia the tokens of the schema's profiles that name the file, empty if none does
 */
public record FilePropertyShapesDTO(
        UUID fileId,
        String fileName,
        String namespaces,
        List<PropertyShape> propertyShapes,
        List<String> appliesVia) {}
