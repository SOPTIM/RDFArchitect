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

package org.rdfarchitect.services.dl.select;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.rdfarchitect.api.dto.dl.RenderingLayoutData;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.DiagramLayout;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher.EdgePoints;
import org.rdfarchitect.services.dl.update.edgelayout.EdgeLayoutSync;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QueryDiagramLayoutService implements FetchRenderingLayoutDataUseCase {

    public final DatabasePort databasePort;

    @Override
    public RenderingLayoutData fetchRenderingLayoutData(
            DiagramLayout diagramLayout, UUID packageUUID) {
        var diagramLayoutModel = diagramLayout.getDiagramLayoutModel();
        return fetchRenderingLayoutData(
                diagramLayout.getDefaultPackageMRID().getUuid(), diagramLayoutModel, packageUUID);
    }

    @Override
    public RenderingLayoutData fetchGlobalRenderingLayoutData(
            String workspaceName, UUID diagramId) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            var diagramLayout = transaction.layout();
            return fetchRenderingLayoutData(
                    diagramLayout.getDefaultPackageMRID().getUuid(),
                    diagramLayout.getDiagramLayoutModel(),
                    diagramId);
        }
    }

    private RenderingLayoutData fetchRenderingLayoutData(
            UUID defaultPackageUUID, Model diagramLayoutModel, UUID diagramId) {

        var resolvedDiagramId = diagramId != null ? diagramId : defaultPackageUUID;

        var edgePoints = DLObjectFetcher.fetchEdgePoints(diagramLayoutModel, resolvedDiagramId);
        return RenderingLayoutData.builder()
                .classLayoutingData(
                        DLObjectFetcher.fetchDiagramDOPPerClass(
                                diagramLayoutModel, resolvedDiagramId))
                .labelLayoutingData(
                        DLObjectFetcher.fetchLabelPositions(diagramLayoutModel, resolvedDiagramId))
                .edgeLayoutingData(edgePoints)
                .edgesNeedingLayout(
                        edgesNeedingLayout(diagramLayoutModel, resolvedDiagramId, edgePoints))
                .build();
    }

    /**
     * The edges of a diagram that were created by a sync, have no points and were never laid out.
     */
    private Set<EdgeKey> edgesNeedingLayout(
            Model diagramLayoutModel, UUID diagramId, Map<EdgeKey, EdgePoints> edgePoints) {
        if (!EdgeLayoutSync.anyNeedsLayout(diagramLayoutModel)) {
            return Set.of();
        }
        return DLObjectFetcher.fetchDiagramEdgeDOs(diagramLayoutModel, new MRID(diagramId)).stream()
                .filter(edgeDO -> EdgeLayoutSync.needsLayout(diagramLayoutModel, edgeDO.getMRID()))
                .map(EdgeKey::of)
                .filter(Objects::nonNull)
                .filter(edge -> !edgePoints.containsKey(edge))
                .collect(Collectors.toSet());
    }
}
