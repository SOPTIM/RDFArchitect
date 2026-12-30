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

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.rdf.model.Model;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.dl.data.dto.DiagramObject;
import org.rdfarchitect.dl.data.dto.DiagramObjectPoint;
import org.rdfarchitect.dl.data.dto.relations.DiagramObjectStyle;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.dl.queries.update.DLUpdates;
import org.rdfarchitect.services.dl.update.DiagramLayoutServiceUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Keeps the edge diagram objects of a diagram in line with the schema. Edge layout data is created
 * lazily, like the layout data of classes: an edge gets its diagram object as soon as both classes
 * it connects have one in the diagram. Syncing the edges of a diagram is idempotent, so it is
 * simply run wherever class layout data or the edges between classes may have changed.
 *
 * <p>The sync also remembers which edge diagram objects it created and that have no points yet, so
 * the editor can route them when it opens the diagram. This is kept in memory only: it is not part
 * of the diagram layout, the history or any export. It is kept per session, like the workspaces
 * themselves, so a session that imports the same workspace does not touch the edges of another.
 * Once lost, for example after a restart, such an edge stays straight until it is edited or laid
 * out.
 */
@UtilityClass
public class EdgeLayoutSync {

    private final Map<Graph, Set<MRID>> edgesNeedingLayoutPerLayout =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Brings the edge diagram objects of a diagram in line with the edges between its classes:
     *
     * <ul>
     *   <li>edges between two classes of the diagram that have no diagram object get one
     *   <li>edge diagram objects whose edge no longer exists, for example because the super class
     *       or the association changed or one of the classes left the diagram, are deleted together
     *       with their points and, for associations, the labels anchored to their ends
     *   <li>edge diagram objects with a docking point glued to a class the edge no longer connects,
     *       for example because the range of the association changed, are deleted the same way and
     *       get a new diagram object without points
     *   <li>edge diagram objects whose class labels changed are renamed
     *   <li>a second diagram object of the same edge is deleted with its points, so every edge
     *       keeps one together with its labels
     *   <li>created edge diagram objects need a layout until they have points, see {@link
     *       #needsLayout}
     * </ul>
     *
     * @param diagramLayoutModel the diagram layout holding the diagram
     * @param diagramUUID the UUID of the diagram
     * @param edgeResolver resolves the edges between the classes of the diagram from the schema
     */
    public void syncEdges(Model diagramLayoutModel, UUID diagramUUID, EdgeResolver edgeResolver) {
        var classDOs =
                DLObjectFetcher.fetchDiagramClassDOs(diagramLayoutModel, new MRID(diagramUUID));
        var classUUIDs =
                classDOs.stream()
                        .map(classDO -> classDO.getBelongsToIdentifiedObject().getUuid())
                        .collect(Collectors.toSet());
        var classesByGluePoint = classesByGluePoint(diagramLayoutModel, classDOs);
        var missingEdges = new LinkedHashMap<>(edgeResolver.edgesBetween(classUUIDs));
        var keptEdges = new HashSet<EdgeKey>();

        for (var edgeDO :
                DLObjectFetcher.fetchDiagramEdgeDOs(diagramLayoutModel, new MRID(diagramUUID))) {
            var edge = EdgeKey.of(edgeDO);
            if (keptEdges.contains(edge)) {
                DiagramLayoutServiceUtils.deleteEdgeLayoutData(
                        diagramLayoutModel, edgeDO.getMRID());
                markLaidOut(diagramLayoutModel, edgeDO.getMRID());
                continue;
            }
            var resolved = edge != null ? missingEdges.get(edge) : null;
            var points = DLObjectFetcher.fetchDOPsForDO(diagramLayoutModel, edgeDO.getMRID());
            if (resolved == null || isDockedAtAnotherClass(points, resolved, classesByGluePoint)) {
                deleteEdge(diagramLayoutModel, diagramUUID, edgeDO);
                continue;
            }
            if (!points.isEmpty()) {
                markLaidOut(diagramLayoutModel, edgeDO.getMRID());
            }
            missingEdges.remove(edge);
            keptEdges.add(edge);
            if (!resolved.name().equals(edgeDO.getName())) {
                DLUpdates.updateDiagramObjectName(diagramLayoutModel, edgeDO, resolved.name());
            }
        }

        missingEdges.forEach(
                (edge, resolved) -> {
                    var edgeDO =
                            DiagramLayoutServiceUtils.insertEdgeDiagramObject(
                                    diagramLayoutModel, diagramUUID, edge, resolved.name());
                    edgesNeedingLayout(diagramLayoutModel).add(edgeDO);
                });
    }

    /**
     * Gives the edges between the classes of a diagram whose layout came in from outside together
     * with the schema, e.g. by an import, the diagram objects they miss. Unlike {@link #syncEdges},
     * nothing else is changed, and no edge diagram object of the diagram needs a layout, neither a
     * created nor a kept one: such a layout keeps its edges as they are, also edges that were
     * exported straight or before edges had diagram objects. Edge diagram objects of the diagram
     * that were marked before no longer need a layout either.
     *
     * @param diagramLayoutModel the diagram layout holding the diagram
     * @param diagramUUID the UUID of the diagram
     * @param edgeResolver resolves the edges between the classes of the diagram from the schema
     */
    public void addEdgesOfImportedLayout(
            Model diagramLayoutModel, UUID diagramUUID, EdgeResolver edgeResolver) {
        var classUUIDs =
                DLObjectFetcher.fetchDiagramClassDOs(diagramLayoutModel, new MRID(diagramUUID))
                        .stream()
                        .map(classDO -> classDO.getBelongsToIdentifiedObject().getUuid())
                        .collect(Collectors.toSet());
        var missingEdges = new LinkedHashMap<>(edgeResolver.edgesBetween(classUUIDs));
        for (var edgeDO :
                DLObjectFetcher.fetchDiagramEdgeDOs(diagramLayoutModel, new MRID(diagramUUID))) {
            missingEdges.remove(EdgeKey.of(edgeDO));
            markLaidOut(diagramLayoutModel, edgeDO.getMRID());
        }
        missingEdges.forEach(
                (edge, resolved) ->
                        DiagramLayoutServiceUtils.insertEdgeDiagramObject(
                                diagramLayoutModel, diagramUUID, edge, resolved.name()));
    }

    /**
     * Adds the missing edge diagram objects to every diagram of a workspace whose layout came in
     * from outside, see {@link #addEdgesOfImportedLayout(Model, UUID, EdgeResolver)}. Works inside
     * the transaction of the import.
     *
     * @param transaction the transaction of the import
     */
    public void addEdgesOfImportedLayout(WorkspaceTransaction transaction) {
        for (var schemaName : transaction.schemaNames()) {
            var graph = transaction.graph(schemaName);
            var model = graph.getDiagramLayout().getDiagramLayoutModel();
            var edgeResolver = EdgeResolver.forGraph(schemaName, graph.getRdfGraph());
            for (var diagramMRID : DLObjectFetcher.fetchDiagramMRIDs(model)) {
                addEdgesOfImportedLayout(model, diagramMRID.getUuid(), edgeResolver);
            }
        }
        var model = transaction.layout().getDiagramLayoutModel();
        var edgeResolver = EdgeResolver.lazily(() -> EdgeResolver.forTransaction(transaction));
        for (var diagramMRID : DLObjectFetcher.fetchDiagramMRIDs(model)) {
            addEdgesOfImportedLayout(model, diagramMRID.getUuid(), edgeResolver.get());
        }
    }

    /**
     * Whether an edge diagram object was created by a sync and has not been laid out since. An edge
     * whose points were removed on purpose, or that existed before, does not need a layout.
     *
     * @param diagramLayoutModel the diagram layout holding the edge
     * @param edgeDiagramObject the mRID of the edge diagram object
     * @return true if the edge still needs a layout
     */
    public boolean needsLayout(Model diagramLayoutModel, MRID edgeDiagramObject) {
        return edgesNeedingLayout(diagramLayoutModel).contains(edgeDiagramObject);
    }

    /**
     * Whether any edge diagram object of a diagram layout needs a layout, so callers can skip
     * looking for them.
     *
     * @param diagramLayoutModel the diagram layout
     * @return true if at least one edge needs a layout
     */
    public boolean anyNeedsLayout(Model diagramLayoutModel) {
        return !edgesNeedingLayout(diagramLayoutModel).isEmpty();
    }

    /**
     * Records that an edge diagram object was laid out, by the editor or by the user, so it no
     * longer needs a layout, even if it has no points.
     *
     * @param diagramLayoutModel the diagram layout holding the edge
     * @param edgeDiagramObject the mRID of the edge diagram object
     */
    public void markLaidOut(Model diagramLayoutModel, MRID edgeDiagramObject) {
        edgesNeedingLayout(diagramLayoutModel).remove(edgeDiagramObject);
    }

    /** The edges needing a layout of a diagram layout, keyed by the graph the layout is held in. */
    private Set<MRID> edgesNeedingLayout(Model diagramLayoutModel) {
        return edgesNeedingLayoutPerLayout.computeIfAbsent(
                diagramLayoutModel.getGraph(), graph -> ConcurrentHashMap.newKeySet());
    }

    /** The classes of a diagram by the glue point their diagram object point references. */
    private Map<MRID, UUID> classesByGluePoint(
            Model diagramLayoutModel, List<DiagramObject> classDOs) {
        var classesByGluePoint = new HashMap<MRID, UUID>();
        for (var classDO : classDOs) {
            for (var point :
                    DLObjectFetcher.fetchDOPsForDO(diagramLayoutModel, classDO.getMRID())) {
                if (point.getBelongsToGluePoint() != null) {
                    classesByGluePoint.put(
                            point.getBelongsToGluePoint(),
                            classDO.getBelongsToIdentifiedObject().getUuid());
                }
            }
        }
        return classesByGluePoint;
    }

    /**
     * Whether a docking point of the edge is glued to a class the edge does not connect, or to a
     * glue point no class of the diagram has. The edge diagram object of an association is
     * identified by its two ends, which keep their UUIDs when the range changes.
     */
    private boolean isDockedAtAnotherClass(
            List<DiagramObjectPoint> points,
            EdgeResolver.ResolvedEdge resolved,
            Map<MRID, UUID> classesByGluePoint) {
        for (var point : points) {
            var gluePoint = point.getBelongsToGluePoint();
            if (gluePoint == null) {
                continue;
            }
            var gluedClass = classesByGluePoint.get(gluePoint);
            if (gluedClass == null || !resolved.connects(gluedClass)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Deletes the diagram objects of the association edges with one of the given ends in every
     * diagram of a diagram layout, together with their points and labels, so the next sync creates
     * them anew and they are routed again, e.g. after the range of the association changed. Their
     * docking points alone do not tell such a change when the edge has only bend points.
     *
     * @param diagramLayoutModel the diagram layout
     * @param associationEnds the UUIDs the association ends are identified by in the layout
     */
    public void forgetCourseOfAssociations(Model diagramLayoutModel, Set<UUID> associationEnds) {
        if (associationEnds.isEmpty()) {
            return;
        }
        for (var diagram : DLObjectFetcher.fetchDiagramMRIDs(diagramLayoutModel)) {
            for (var edgeDO : DLObjectFetcher.fetchDiagramEdgeDOs(diagramLayoutModel, diagram)) {
                var ends = new HashSet<UUID>();
                ends.add(edgeDO.getBelongsToIdentifiedObject().getUuid());
                if (edgeDO.getOtherClass() != null) {
                    ends.add(edgeDO.getOtherClass().getUuid());
                }
                if (edgeDO.getBelongsToDiagramObjectStyle() == DiagramObjectStyle.ASSOCIATION
                        && ends.stream().anyMatch(associationEnds::contains)) {
                    deleteEdge(diagramLayoutModel, diagram.getUuid(), edgeDO);
                }
            }
        }
    }

    /**
     * Deletes an edge diagram object with its points and labels. Whether it needs a layout is kept,
     * so an undo that brings it back still routes it.
     */
    private void deleteEdge(Model diagramLayoutModel, UUID diagramUUID, DiagramObject edgeDO) {
        DiagramLayoutServiceUtils.deleteEdgeLayoutData(diagramLayoutModel, edgeDO.getMRID());
        if (edgeDO.getBelongsToDiagramObjectStyle() != DiagramObjectStyle.ASSOCIATION) {
            return;
        }
        var associationEnds = new HashSet<UUID>();
        associationEnds.add(edgeDO.getBelongsToIdentifiedObject().getUuid());
        if (edgeDO.getOtherClass() != null) {
            associationEnds.add(edgeDO.getOtherClass().getUuid());
        }
        for (var label : DLObjectFetcher.fetchDiagramLabelDOs(diagramLayoutModel, diagramUUID)) {
            if (associationEnds.contains(label.getBelongsToIdentifiedObject().getUuid())) {
                DLUpdates.deleteDiagramObjectCascade(diagramLayoutModel, label.getMRID());
            }
        }
    }
}
