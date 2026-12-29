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

package org.rdfarchitect.services.update.classes.associations;

import org.rdfarchitect.api.dto.association.AssociationPairDTO;
import org.rdfarchitect.database.GraphIdentifier;

import java.util.List;
import java.util.UUID;

public interface UpdateAssociationsUseCase {

    void replaceAllAssociations(
            GraphIdentifier graphIdentifier,
            UUID classUUID,
            List<AssociationPairDTO> associationPairList);

    /**
     * Replaces an association of a class and its inverse.
     *
     * @param graphIdentifier the schema that contains the class
     * @param classUUID the UUID of the class the association belongs to; it decides, not the domain
     *     of the association
     * @param associationPair both ends with the values to save
     * @return the UUIDs of both ends
     */
    AssociationsService.AssociationUUIDs replaceAssociation(
            GraphIdentifier graphIdentifier, UUID classUUID, AssociationPairDTO associationPair);
}
