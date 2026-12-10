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

import org.rdfarchitect.api.dto.shacl.ClassSHACLDTO;
import org.rdfarchitect.database.GraphIdentifier;

import java.util.UUID;

public interface SHACLGetClassRelationsUseCase {

    /**
     * Returns the SHACL shapes that mention a class: those of each constraints file that parses and
     * mentions it, and those generated from the schema.
     *
     * @param graphIdentifier the schema of the class
     * @param classUUID the uuid of the class
     * @return the shapes
     */
    ClassSHACLDTO getSHACLToClassRelations(GraphIdentifier graphIdentifier, UUID classUUID);
}
