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

package org.rdfarchitect.api.dto.dl;

import lombok.Builder;
import lombok.Data;

import org.rdfarchitect.dl.data.dto.DiagramObjectPoint;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher.EdgePoints;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher.LabelKey;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * DTO for backend-interal usage that represents layout data required for creating rendering
 * information
 */
@Data
@Builder
public class RenderingLayoutData {

    Map<UUID, DiagramObjectPoint> classLayoutingData;

    Map<LabelKey, DiagramObjectPoint> labelLayoutingData;

    Map<EdgeKey, EdgePoints> edgeLayoutingData;

    /** The edges of the diagram that were never laid out and have no points. */
    Set<EdgeKey> edgesNeedingLayout;
}
