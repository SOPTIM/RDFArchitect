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

package org.rdfarchitect.services.dl.update.edgelayout;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ResourceFactory;
import org.rdfarchitect.api.dto.dl.EdgeLayoutDTO;
import org.rdfarchitect.api.dto.dl.EdgePointDTO;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.dl.data.dto.DiagramObject;
import org.rdfarchitect.dl.data.dto.DiagramObjectPoint;
import org.rdfarchitect.dl.data.dto.relations.DiagramObjectStyle;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.dl.queries.update.DLUpdates;
import org.rdfarchitect.dl.rdf.resources.DL;
import org.rdfarchitect.services.ChangeDescriptions;
import org.rdfarchitect.services.dl.update.DiagramLayoutServiceUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UpdateEdgeLayoutDataService implements UpdateEdgeLayoutUseCase {

    /** What saving the edge points of edges is recorded as in the changelog. */
    public static final String EDGE_POINTS_MOVED = "Moved edge points";

    private final DatabasePort databasePort;

    @Override
    public void updateEdgeLayouts(
            GraphIdentifier graphIdentifier, UUID diagramUUID, List<EdgeLayoutDTO> edges) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagramLayout = ctx.getDiagramLayout();
            var diagramLayoutModel = diagramLayout.getDiagramLayoutModel();
            var resolvedDiagramUUID =
                    diagramUUID != null
                            ? diagramUUID
                            : diagramLayout.getDefaultPackageMRID().getUuid();
            var firstLayout =
                    DLObjectFetcher.fetchDiagram(diagramLayoutModel, resolvedDiagramUUID) == null;
            applyEdgeLayouts(
                    diagramLayoutModel,
                    resolvedDiagramUUID,
                    edges,
                    EdgeResolver.lazily(
                            () ->
                                    EdgeResolver.forGraph(
                                            graphIdentifier.schemaName(), ctx.getRdfGraph())));
            DiagramLayoutServiceUtils.commitLayout(
                    transaction,
                    firstLayout,
                    ChangeDescriptions.actionIn(
                            EDGE_POINTS_MOVED,
                            "package",
                            ChangeDescriptions.packageName(
                                    ctx.getRdfGraph(), diagramLayoutModel, resolvedDiagramUUID)));
        }
    }

    @Override
    public void updateEdgeLayouts(
            String workspaceName, UUID diagramUUID, List<EdgeLayoutDTO> edges) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var diagramLayoutModel = transaction.layout().getDiagramLayoutModel();
            var firstLayout = DLObjectFetcher.fetchDiagram(diagramLayoutModel, diagramUUID) == null;
            applyEdgeLayouts(
                    diagramLayoutModel,
                    diagramUUID,
                    edges,
                    EdgeResolver.lazily(
                            () -> EdgeResolver.forDataset(databasePort, workspaceName)));
            DiagramLayoutServiceUtils.commitLayout(
                    transaction,
                    firstLayout,
                    ChangeDescriptions.actionIn(
                            EDGE_POINTS_MOVED,
                            "diagram",
                            ChangeDescriptions.diagramName(diagramLayoutModel, diagramUUID)));
        }
    }

    /**
     * Stores the points of the given edges of a diagram, inside a transaction the caller holds. The
     * points sent for an edge are its full, ordered list from source to target and replace the
     * stored ones:
     *
     * <ul>
     *   <li>a point whose id is the mRID of a stored point of the edge updates that point, and is
     *       left untouched if neither position, sequence number nor glue point changed
     *   <li>any other point is new and stored under the id it was sent with, a UUID the frontend
     *       created it with. Only if the id is no UUID or already names another resource of the
     *       diagram layout, the point gets an mRID of its own
     *   <li>stored points that are not sent anymore are deleted
     *   <li>a docking point is glued to the glue point of the source or the target class, depending
     *       on its side
     * </ul>
     *
     * The sequence numbers count from the side of the identified object of the edge diagram object,
     * so the points are reversed if the edge was drawn the other way round. A class of an edge that
     * has no layout data in the diagram yet gets it at 0;0, where it is shown without layout data.
     * Edges without a diagram object, e.g. in a diagram laid out before edges had them, get one.
     * Edges that are not part of the schema or that do not name both identified objects and both
     * classes are ignored. A stored edge no longer needs a layout, also when it is stored without
     * points.
     *
     * @param diagramLayoutModel the diagram layout holding the diagram
     * @param diagramUUID the UUID of the diagram
     * @param edges the edges to store
     * @param edgeResolver resolves the edges between the classes of the diagram, only needed if
     *     class layout data or edge diagram objects have to be created
     */
    public static void applyEdgeLayouts(
            Model diagramLayoutModel,
            UUID diagramUUID,
            List<EdgeLayoutDTO> edges,
            Supplier<EdgeResolver> edgeResolver) {
        var completeEdges =
                edges.stream().filter(UpdateEdgeLayoutDataService::identifiesItsEdge).toList();
        if (completeEdges.isEmpty()) {
            return;
        }
        var createdClassLayoutData =
                ensureClassLayoutData(diagramLayoutModel, diagramUUID, completeEdges);
        var edgeDOs = edgeDOsByKey(diagramLayoutModel, diagramUUID);
        var sentEdges = completeEdges.stream().map(UpdateEdgeLayoutDataService::keyOf).toList();
        if (createdClassLayoutData || !edgeDOs.keySet().containsAll(sentEdges)) {
            EdgeLayoutSync.syncEdges(diagramLayoutModel, diagramUUID, edgeResolver.get());
            edgeDOs = edgeDOsByKey(diagramLayoutModel, diagramUUID);
        }

        var gluePoints = new HashMap<UUID, MRID>();
        for (var edge : completeEdges) {
            var edgeDO = edgeDOs.get(keyOf(edge));
            if (edgeDO != null) {
                applyEdgeLayout(diagramLayoutModel, diagramUUID, edgeDO, edge, gluePoints);
                EdgeLayoutSync.markLaidOut(diagramLayoutModel, edgeDO.getMRID());
            }
        }
    }

    /**
     * Deletes the stored points of the edges of a diagram that are not among the given ones, inside
     * a transaction the caller holds.
     *
     * @param diagramLayoutModel the diagram layout holding the diagram
     * @param diagramUUID the UUID of the diagram
     * @param edges the edges whose points are kept
     */
    public static void deletePointsOfOtherEdges(
            Model diagramLayoutModel, UUID diagramUUID, List<EdgeLayoutDTO> edges) {
        var keptEdges =
                edges.stream()
                        .filter(UpdateEdgeLayoutDataService::identifiesItsEdge)
                        .map(UpdateEdgeLayoutDataService::keyOf)
                        .collect(Collectors.toSet());
        for (var edgeDO : edgeDOsByKey(diagramLayoutModel, diagramUUID).entrySet()) {
            if (keptEdges.contains(edgeDO.getKey())) {
                continue;
            }
            var edgeResource =
                    diagramLayoutModel.createResource(edgeDO.getValue().getMRID().getFullMRID());
            for (var point :
                    diagramLayoutModel
                            .listResourcesWithProperty(DL.belongsToDiagramObject, edgeResource)
                            .toList()) {
                diagramLayoutModel.removeAll(point, null, null);
            }
        }
    }

    /** Whether an edge layout names both identified objects and both classes of its edge. */
    private static boolean identifiesItsEdge(EdgeLayoutDTO edge) {
        return edge.getSourceObject() != null
                && edge.getTargetObject() != null
                && edge.getSourceClass() != null
                && edge.getTargetClass() != null;
    }

    /**
     * Creates the layout data of the classes of the given edges that have none in the diagram, at
     * 0;0.
     *
     * @return whether layout data was created for a class
     */
    private static boolean ensureClassLayoutData(
            Model diagramLayoutModel, UUID diagramUUID, List<EdgeLayoutDTO> edges) {
        if (DLObjectFetcher.fetchDiagram(diagramLayoutModel, diagramUUID) == null) {
            DiagramLayoutServiceUtils.insertDiagram(diagramLayoutModel, diagramUUID, "");
        }
        var classUUIDs =
                DLObjectFetcher.fetchDiagramClassDOs(diagramLayoutModel, new MRID(diagramUUID))
                        .stream()
                        .map(classDO -> classDO.getBelongsToIdentifiedObject().getUuid())
                        .collect(Collectors.toSet());
        var createdClassLayoutData = false;
        for (var edge : edges) {
            for (var classUUID : List.of(edge.getSourceClass(), edge.getTargetClass())) {
                if (classUUIDs.add(classUUID)) {
                    DiagramLayoutServiceUtils.insertClassLayoutData(
                            diagramLayoutModel, diagramUUID, "", classUUID, 0, 0);
                    createdClassLayoutData = true;
                }
            }
        }
        return createdClassLayoutData;
    }

    private static EdgeKey keyOf(EdgeLayoutDTO edge) {
        var style =
                switch (edge.getKind()) {
                    case null -> null;
                    case INHERITANCE -> DiagramObjectStyle.INHERITANCE;
                    case ASSOCIATION -> DiagramObjectStyle.ASSOCIATION;
                };
        return EdgeKey.of(style, edge.getSourceObject(), edge.getTargetObject());
    }

    private static Map<EdgeKey, DiagramObject> edgeDOsByKey(
            Model diagramLayoutModel, UUID diagramUUID) {
        var edgeDOs = new HashMap<EdgeKey, DiagramObject>();
        for (var edgeDO :
                DLObjectFetcher.fetchDiagramEdgeDOs(diagramLayoutModel, new MRID(diagramUUID))) {
            var key = EdgeKey.of(edgeDO);
            if (key != null) {
                edgeDOs.putIfAbsent(key, edgeDO);
            }
        }
        return edgeDOs;
    }

    /**
     * Replaces the stored points of one edge, see {@link #applyEdgeLayouts}.
     *
     * @param gluePoints the glue points of the classes of the diagram resolved so far
     */
    private static void applyEdgeLayout(
            Model diagramLayoutModel,
            UUID diagramUUID,
            DiagramObject edgeDO,
            EdgeLayoutDTO edge,
            Map<UUID, MRID> gluePoints) {
        var points = new ArrayList<>(Objects.requireNonNullElse(edge.getPoints(), List.of()));
        if (!edge.getSourceObject().equals(edgeDO.getBelongsToIdentifiedObject().getUuid())) {
            Collections.reverse(points);
        }

        var storedPoints = new LinkedHashMap<String, DiagramObjectPoint>();
        for (var storedPoint :
                DLObjectFetcher.fetchDOPsForDO(diagramLayoutModel, edgeDO.getMRID())) {
            storedPoints.put(storedPoint.getMRID().getUuid().toString(), storedPoint);
        }

        for (var index = 0; index < points.size(); index++) {
            var point = points.get(index);
            var gluedClass = classOfSide(edge, point.getSide());
            var gluePoint =
                    gluedClass != null
                            ? gluePointOf(diagramLayoutModel, diagramUUID, gluedClass, gluePoints)
                            : null;

            var storedPoint = point.getId() != null ? storedPoints.remove(point.getId()) : null;
            if (storedPoint == null) {
                insertPoint(
                        diagramLayoutModel,
                        mridOfNewPoint(diagramLayoutModel, point.getId()),
                        edgeDO,
                        point,
                        index,
                        gluePoint);
            } else if (!isUnchanged(storedPoint, point, index, gluePoint)) {
                DLUpdates.deleteDiagramObjectPoint(diagramLayoutModel, storedPoint.getMRID());
                insertPoint(
                        diagramLayoutModel, storedPoint.getMRID(), edgeDO, point, index, gluePoint);
            }
        }
        for (var removedPoint : storedPoints.values()) {
            DLUpdates.deleteDiagramObjectPoint(diagramLayoutModel, removedPoint.getMRID());
        }
    }

    /**
     * The mRID a new point is stored under: the UUID the frontend created the point with, so it can
     * send the point again without learning another id first. A point whose id is no UUID or
     * already names another resource of the diagram layout gets a new mRID instead; the frontend
     * then sends it as a new point once more, and the point stored now is replaced.
     */
    private static MRID mridOfNewPoint(Model diagramLayoutModel, String id) {
        if (id != null) {
            try {
                var mrid = new MRID(UUID.fromString(id));
                if (!diagramLayoutModel.containsResource(
                        ResourceFactory.createResource(mrid.getFullMRID()))) {
                    return mrid;
                }
            } catch (IllegalArgumentException _) {
                return new MRID(UUID.randomUUID());
            }
        }
        return new MRID(UUID.randomUUID());
    }

    /**
     * The class a docking point of the given side is glued to.
     *
     * @return the source or the target class of the edge, or null for a bend point
     */
    private static UUID classOfSide(EdgeLayoutDTO edge, EdgePointDTO.Side side) {
        return switch (side) {
            case null -> null;
            case SOURCE -> edge.getSourceClass();
            case TARGET -> edge.getTargetClass();
        };
    }

    private static void insertPoint(
            Model diagramLayoutModel,
            MRID pointMRID,
            DiagramObject edgeDO,
            EdgePointDTO point,
            int sequenceNumber,
            MRID gluePoint) {
        DiagramLayoutServiceUtils.insertEdgePoint(
                diagramLayoutModel,
                pointMRID,
                edgeDO.getMRID(),
                point.getX(),
                point.getY(),
                sequenceNumber,
                gluePoint);
    }

    private static boolean isUnchanged(
            DiagramObjectPoint storedPoint,
            EdgePointDTO point,
            int sequenceNumber,
            MRID gluePoint) {
        return Double.compare(storedPoint.getPosition().getX(), point.getX()) == 0
                && Double.compare(storedPoint.getPosition().getY(), point.getY()) == 0
                && Objects.equals(storedPoint.getSequenceNumber(), sequenceNumber)
                && Objects.equals(storedPoint.getBelongsToGluePoint(), gluePoint);
    }

    /**
     * The glue point of a class in the diagram, the point a docking point at the border of the
     * class is glued to.
     *
     * @return the glue point, or null if the class has no layout data in the diagram
     */
    private static MRID gluePointOf(
            Model diagramLayoutModel,
            UUID diagramUUID,
            UUID classUUID,
            Map<UUID, MRID> gluePoints) {
        return gluePoints.computeIfAbsent(
                classUUID,
                uuid -> {
                    var classDO =
                            DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                                    diagramLayoutModel,
                                    diagramUUID,
                                    uuid,
                                    DiagramObjectStyle.CLASS);
                    return classDO != null
                            ? DiagramLayoutServiceUtils.resolveClassGluePoint(
                                    diagramLayoutModel, classDO.getMRID())
                            : null;
                });
    }
}
