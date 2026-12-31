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

package org.rdfarchitect.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.rdfarchitect.api.dto.association.AssociationPairDTO;
import org.rdfarchitect.api.dto.attributes.AttributeDTO;
import org.rdfarchitect.api.dto.enumentries.EnumEntryDTO;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClassUMLAdaptedDTO {

    private UUID uuid;

    /**
     * Whether the class is only referenced by other resources instead of being defined in this
     * graph. Such a class has no properties and can only be edited once it is created. Nullable so
     * that a client can send a class back without having to carry the flag.
     */
    private Boolean external;

    /**
     * The IRI of the class. The label can differ from its last part, for example a translated one.
     * Ignored in requests, where prefix and label form the IRI.
     */
    private String iri;

    private String prefix;

    private String label;

    private ClassUMLAdaptedDTO superClass;

    /**
     * The direct superclasses besides {@link #superClass}. A client that saves a class without this
     * list does not know about them, so they are kept. An empty list removes them.
     */
    private List<SuperClassDTO> furtherSuperClasses;

    private String comment;

    private List<String> stereotypes;

    @Builder.Default private List<AttributeDTO> attributes = new ArrayList<>();

    @Builder.Default private List<EnumEntryDTO> enumEntries = new ArrayList<>();

    @Builder.Default private List<AssociationPairDTO> associationPairs = new ArrayList<>();

    @JsonProperty("package")
    private BelongsToCategoryDTO belongsToCategory;
}
