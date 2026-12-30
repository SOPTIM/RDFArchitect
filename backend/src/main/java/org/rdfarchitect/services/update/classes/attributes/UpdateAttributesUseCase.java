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

package org.rdfarchitect.services.update.classes.attributes;

import org.rdfarchitect.api.dto.attributes.AttributeDTO;
import org.rdfarchitect.database.GraphIdentifier;

import java.util.List;
import java.util.UUID;

public interface UpdateAttributesUseCase {

    void replaceAllAttributes(
            GraphIdentifier graphIdentifier, UUID classURI, List<AttributeDTO> attributeList);

    /**
     * Replaces an attribute of a class.
     *
     * @param graphIdentifier the schema that contains the class
     * @param classUUID the UUID of the class; it decides, not the domain of the attribute
     * @param attribute the attribute with the values to save
     * @return the UUID of the attribute
     */
    UUID replaceAttribute(GraphIdentifier graphIdentifier, UUID classUUID, AttributeDTO attribute);
}
