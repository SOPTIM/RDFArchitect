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

import org.apache.jena.arq.querybuilder.UpdateBuilder;
import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.update.UpdateExecutionFactory;
import org.rdfarchitect.api.dto.association.AssociationPairDTO;
import org.rdfarchitect.api.dto.association.AssociationPairMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphContext;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.SessionDataStore;
import org.rdfarchitect.models.cim.data.dto.CIMAssociationPair;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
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
            GraphIdentifier graphIdentifier, AssociationPairDTO associationPair) {
        var cimAssociationPair = associationPairMapper.toCIMObject(associationPair);
        var from = cimAssociationPair.getFrom();
        var to = cimAssociationPair.getTo();
        if (from.getUuid() == null) {
            from.setUuid(UUID.randomUUID());
        }
        if (to.getUuid() == null) {
            to.setUuid(UUID.randomUUID());
        }
        var update =
                CIMUpdates.insertAssociation(
                        databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                        graphIdentifier.schemaName(),
                        cimAssociationPair);

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            executeOnGraph(ctx, graphIdentifier, update);
            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            transaction.commit(
                    buildAssociationMessage("Created", ctx, associationPair, cimAssociationPair));
        }
        return new AssociationUUIDs(from.getUuid(), to.getUuid());
    }

    @Override
    public AssociationUUIDs replaceAssociation(
            GraphIdentifier graphIdentifier, AssociationPairDTO associationPair) {
        var cimAssociationPair = associationPairMapper.toCIMObject(associationPair);
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var update =
                    CIMUpdates.replaceAssociation(
                            ctx.getRdfGraph(),
                            databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                            graphIdentifier.schemaName(),
                            cimAssociationPair);
            executeOnGraph(ctx, graphIdentifier, update);
            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            transaction.commit(
                    buildAssociationMessage("Replaced", ctx, associationPair, cimAssociationPair));
        }
        return new AssociationUUIDs(
                cimAssociationPair.getFrom().getUuid(), cimAssociationPair.getTo().getUuid());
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

            var update =
                    CIMUpdates.replaceAssociations(
                            ctx.getRdfGraph(),
                            databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                            graphIdentifier.schemaName(),
                            classUUID,
                            cimAssociationPairs);
            executeOnGraph(ctx, graphIdentifier, update);

            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Replaced all associations of",
                            "class",
                            ChangeDescriptions.name(classLabel)));
        }
    }

    /**
     * Executes an update built for {@code graphIdentifier} on that graph. The builders in {@link
     * CIMUpdates} scope their operations with {@code WITH <schemaName>}, so the update has to run
     * against a dataset that knows the graph under that name — targeting the graph directly would
     * write into a named graph nobody holds and silently drop the change.
     */
    private void executeOnGraph(
            GraphContext ctx, GraphIdentifier graphIdentifier, UpdateBuilder update) {
        var dataset =
                SessionDataStore.wrapGraphInDataset(
                        ctx.getRdfGraph(), graphIdentifier.schemaName());
        UpdateExecutionFactory.create(update.buildRequest(), dataset).execute();
    }

    /**
     * Names an association by its two ends as the editor shows them, {@code Class.role}. The uuids
     * of the ends are left out: they identify nothing a reader of the changelog can place.
     */
    private String buildAssociationMessage(
            String action,
            GraphContext session,
            AssociationPairDTO dto,
            CIMAssociationPair cimPair) {
        var graph = session.getRdfGraph();
        return "%s association \"%s\" → \"%s\""
                .formatted(
                        action,
                        endName(graph, dto.getFrom().getDomain(), cimPair.getFrom().getLabel()),
                        endName(graph, dto.getTo().getDomain(), cimPair.getTo().getLabel()));
    }

    private static String endName(Graph graph, String classUri, RDFSLabel role) {
        var className = ChangeDescriptions.className(graph, classUri);
        var roleName = ChangeDescriptions.name(role);
        if (className.isEmpty()) {
            return roleName;
        }
        return roleName.isEmpty() ? className : className + "." + roleName;
    }
}
