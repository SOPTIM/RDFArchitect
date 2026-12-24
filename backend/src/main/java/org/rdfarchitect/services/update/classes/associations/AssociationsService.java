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

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.rdfarchitect.api.dto.association.AssociationPairDTO;
import org.rdfarchitect.api.dto.association.AssociationPairMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.services.ChangeDescriptions;
import org.rdfarchitect.services.dl.update.SyncDiagramLayoutUseCase;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AssociationsService implements CreateAssociationUseCase, UpdateAssociationsUseCase {

    private final DatabasePort databasePort;
    private final AssociationPairMapper associationPairMapper;
    private final SyncDiagramLayoutUseCase syncDiagramLayoutUseCase;

    public record AssociationUUIDs(UUID fromUUID, UUID toUUID) {}

    @Override
    public AssociationUUIDs createAssociation(
            GraphIdentifier graphIdentifier, UUID classUUID, AssociationPairDTO associationPair) {
        var from = associationPair.getFrom();
        var to = associationPair.getTo();
        if (from.getUuid() == null) {
            from.setUuid(UUID.randomUUID());
        }
        if (to.getUuid() == null) {
            to.setUuid(UUID.randomUUID());
        }
        return saveAssociation("Created", graphIdentifier, classUUID, associationPair);
    }

    @Override
    public AssociationUUIDs replaceAssociation(
            GraphIdentifier graphIdentifier, UUID classUUID, AssociationPairDTO associationPair) {
        return saveAssociation("Replaced", graphIdentifier, classUUID, associationPair);
    }

    private AssociationUUIDs saveAssociation(
            String action,
            GraphIdentifier graphIdentifier,
            UUID classUUID,
            AssociationPairDTO associationPair) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var graph = transaction.graph(graphIdentifier.schemaName()).getRdfGraph();
            CIMUpdates.replaceAssociation(
                    graph,
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID,
                    associationPairMapper.toCIMObject(associationPair));
            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            var classUri = CIMResourceUtils.findResourceForUuid(graph, classUUID).getURI();
            transaction.commit(buildAssociationMessage(action, graph, classUri, associationPair));
        }
        return new AssociationUUIDs(
                associationPair.getFrom().getUuid(), associationPair.getTo().getUuid());
    }

    @Override
    public void replaceAllAssociations(
            GraphIdentifier graphIdentifier,
            UUID classUUID,
            List<AssociationPairDTO> associationPairList) {
        var cimAssociationPairs = associationPairMapper.toCIMObjectList(associationPairList);
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var classResource = CIMResourceUtils.findResourceForUuid(ctx.getRdfGraph(), classUUID);
            var classLabel = CIMResourceUtils.findLabelForResource(classResource);

            CIMUpdates.replaceAssociations(
                    ctx.getRdfGraph(),
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID,
                    cimAssociationPairs);

            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Replaced all associations of",
                            "class",
                            ChangeDescriptions.name(classLabel)));
        }
    }

    /**
     * Names an association by its two ends as the editor shows them, {@code Class.role}. The uuids
     * of the ends are left out: they identify nothing a reader of the changelog can place.
     */
    private String buildAssociationMessage(
            String action, Graph graph, String classUri, AssociationPairDTO dto) {
        var from = dto.getFrom();
        var to = dto.getTo();
        return "%s association \"%s\" → \"%s\""
                .formatted(
                        action,
                        endName(graph, classUri, from.getLabel()),
                        endName(graph, to.getDomain(), to.getLabel()));
    }

    private static String endName(Graph graph, String classUri, String role) {
        var className = ChangeDescriptions.className(graph, classUri);
        var roleName = ChangeDescriptions.name(role);
        if (className.isEmpty()) {
            return roleName;
        }
        return roleName.isEmpty() ? className : className + "." + roleName;
    }
}
