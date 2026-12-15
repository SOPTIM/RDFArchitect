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

package org.rdfarchitect.api.dto.rendering.svelteflow.sub;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** DTO representing the specific data object in a SvelteFlow node. */
@Data
@Builder
public class NodeDataDTO {

    private String label;
    private String schemaName;

    /**
     * Whether the class is only referenced by other resources instead of being defined in this
     * graph. Such a node has no properties to render and cannot be edited until it is created.
     */
    private boolean external;

    private boolean outsidePackage;

    /**
     * Whether the editor still has to lay out the class, i.e. place it: the class has no position
     * of its own in the diagram yet and is sent at (0, 0).
     */
    private boolean needsLayout;

    private String belongsToCategory;
    private List<String> stereotypes;
    private List<AttributeDTO> attributes;
    private List<AssociationDTO> associations;
    private List<EnumEntryDTO> enumEntries;
    private List<SuperClassDTO> superClasses;
}
