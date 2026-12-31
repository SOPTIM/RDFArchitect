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

package org.rdfarchitect.services.dl.update;

import lombok.experimental.UtilityClass;

import org.apache.jena.rdf.model.Model;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.dl.data.dto.Diagram;
import org.rdfarchitect.dl.data.dto.DiagramObject;
import org.rdfarchitect.dl.data.dto.DiagramObjectGluePoint;
import org.rdfarchitect.dl.data.dto.DiagramObjectPoint;
import org.rdfarchitect.dl.data.dto.relations.DiagramObjectStyle;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.data.dto.relations.OrientationKind;
import org.rdfarchitect.dl.data.dto.relations.XYZPosition;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.dl.queries.update.DLUpdates;

import java.util.Set;
import java.util.UUID;

/** Utility class with helper methods for the DiagramLayout update services */
@UtilityClass
public class DiagramLayoutServiceUtils {

    /**
     * Checks whether a diagram has no class positions yet, so that a layout of it is the first one
     * it gets. A missing diagram has none either, and a diagram created together with its package
     * has none until it is opened.
     *
     * @param diagramLayoutModel the model holding the diagram layout
     * @param diagramUUID the uuid of the diagram
     * @return whether the diagram has no class positions
     */
    public static boolean hasNoClassLayout(Model diagramLayoutModel, UUID diagramUUID) {
        return DLObjectFetcher.fetchDiagramClassDOs(diagramLayoutModel, new MRID(diagramUUID))
                .isEmpty();
    }

    /**
     * Records a layout change, unless it is the one a diagram gets the first time it is opened.
     *
     * <p>That first layout is computed by the editor and sent back without the user doing anything,
     * so offering to undo it would mean offering to undo opening a diagram. It still has to be
     * stored, or every visit would lay the diagram out anew.
     *
     * @param transaction the transaction to commit
     * @param firstLayout whether the diagram had no class positions before
     * @param message what the change did
     */
    public static void commitLayout(
            WorkspaceTransaction transaction, boolean firstLayout, String message) {
        if (firstLayout) {
            transaction.commitWithoutHistory();
        } else {
            transaction.commit(message);
        }
    }

    /**
     * Helper method for creating and inserting a {@link Diagram} into a given model.
     *
     * @param diagramLayoutModel the model into which the diagram is inserted
     * @param packageUUID the UUID of the package used for the diagram's mRID
     * @param packageName the name of the package used for the diagram
     */
    public void insertDiagram(Model diagramLayoutModel, UUID packageUUID, String packageName) {
        var diagram =
                Diagram.builder()
                        .mRID(new MRID(packageUUID))
                        .name(packageName)
                        .orientation(OrientationKind.NEGATIVE)
                        .build();
        DLUpdates.insertDiagram(diagramLayoutModel, diagram);
    }

    /**
     * Helper method for creating and inserting a {@link DiagramObject} into a given model.
     *
     * @param diagramLayoutModel the model into which the diagram object is inserted
     * @param diagramUUID the UUID of the diagram the object belongs to
     * @param name the name of the diagram object
     * @param identifiedObjectUUID the UUID of the CIM resource the diagram object represents
     * @param style the style of the diagram object
     * @return the mRID of the created diagram object, used for creating diagram object points
     */
    public MRID insertDiagramObject(
            Model diagramLayoutModel,
            UUID diagramUUID,
            String name,
            UUID identifiedObjectUUID,
            DiagramObjectStyle style) {
        var diagramObjectMRID = new MRID(UUID.randomUUID());

        var diagramObject =
                DiagramObject.builder()
                        .mRID(diagramObjectMRID)
                        .name(name)
                        .belongsToDiagramObjectStyle(style)
                        .belongsToDiagram(new MRID(diagramUUID))
                        .belongsToIdentifiedObject(new MRID(identifiedObjectUUID))
                        .build();
        DLUpdates.insertDiagramObject(diagramLayoutModel, diagramObject);

        return diagramObjectMRID;
    }

    /**
     * Helper method for creating and inserting a {@link DiagramObjectPoint} at a given position.
     *
     * @param diagramLayoutModel the model into which the diagram object point is inserted
     * @param diagramObjectMRID the mRID of the diagram object the point belongs to
     * @param diagrammUUID the UUID of the diagram
     * @param xPosition the x position of the diagram object point
     * @param yPosition the y position of the diagram object point
     */
    public void insertDiagramObjectPoint(
            Model diagramLayoutModel,
            MRID diagramObjectMRID,
            UUID diagrammUUID,
            double xPosition,
            double yPosition,
            Integer sequenceNumber,
            MRID gluePointMRID) {

        var existingPoints =
                DLObjectFetcher.fetchDiagramDOPPerClass(diagramLayoutModel, diagrammUUID);

        var maxZPosition =
                existingPoints.values().stream()
                        .map(dop -> dop.getPosition().getZ())
                        .max(Integer::compare)
                        .orElse(0);

        insertDiagramObjectPointAt(
                diagramLayoutModel,
                diagramObjectMRID,
                xPosition,
                yPosition,
                maxZPosition + 1,
                sequenceNumber,
                gluePointMRID);
    }

    /**
     * Helper method for creating and inserting a {@link DiagramObjectPoint} whose z position the
     * caller already knows.
     *
     * <p>Reading the highest z of a diagram costs a query over every point it holds, which a caller
     * filling a whole diagram pays once per point. One laying out a known order knows the z without
     * asking.
     *
     * @param diagramLayoutModel the model into which the diagram object point is inserted
     * @param diagramObjectMRID the mRID of the diagram object the point belongs to
     * @param zPosition the z position, where a higher one is drawn in front
     * @param sequenceNumber the position of the point within its diagram object, or null
     * @param gluePointMRID the glue point the point belongs to, or null
     */
    public void insertDiagramObjectPointAt(
            Model diagramLayoutModel,
            MRID diagramObjectMRID,
            double xPosition,
            double yPosition,
            int zPosition,
            Integer sequenceNumber,
            MRID gluePointMRID) {
        var diagramObjectPoint =
                DiagramObjectPoint.builder()
                        .mRID(new MRID(UUID.randomUUID()))
                        .position(new XYZPosition(xPosition, yPosition, zPosition))
                        .belongsToDiagramObject(diagramObjectMRID)
                        .sequenceNumber(sequenceNumber)
                        .belongsToGluePoint(gluePointMRID)
                        .build();
        DLUpdates.insertDiagramObjectPoint(diagramLayoutModel, diagramObjectPoint);
    }

    /**
     * Helper method for creating and inserting a {@link DiagramObjectGluePoint} into a given model.
     * The glue point is an attributeless URI marker; its mRID is returned so callers can reference
     * it from the class diagram object point that it belongs to.
     *
     * @param diagramLayoutModel the model into which the glue point is inserted
     * @return the mRID of the created glue point
     */
    public MRID insertDiagramObjectGluePoint(Model diagramLayoutModel) {
        var gluePointMRID = new MRID(UUID.randomUUID());

        var gluePoint = DiagramObjectGluePoint.builder().mRID(gluePointMRID).build();
        DLUpdates.insertDiagramObjectGluePoint(diagramLayoutModel, gluePoint);

        return gluePointMRID;
    }

    /**
     * Helper method for creating and inserting a point {@link DiagramObjectPoint} of an edge. Edge
     * points carry a sequence number instead of a z position and, unless they are docking points,
     * no glue point reference.
     *
     * @param diagramLayoutModel the model into which the diagram object point is inserted
     * @param pointMRID the mRID of the point
     * @param edgeDoMRID the mRID of the edge diagram object the point belongs to
     * @param xPosition the x position of the point
     * @param yPosition the y position of the point
     * @param sequenceNumber the position of the point within the edge's point chain
     * @param gluePointMRID the glue point of the class a docking point is glued to, or null for a
     *     bend point
     */
    public void insertEdgePoint(
            Model diagramLayoutModel,
            MRID pointMRID,
            MRID edgeDoMRID,
            double xPosition,
            double yPosition,
            int sequenceNumber,
            MRID gluePointMRID) {
        var point =
                DiagramObjectPoint.builder()
                        .mRID(pointMRID)
                        .position(new XYZPosition(xPosition, yPosition, null))
                        .belongsToDiagramObject(edgeDoMRID)
                        .sequenceNumber(sequenceNumber)
                        .belongsToGluePoint(gluePointMRID)
                        .build();
        DLUpdates.insertDiagramObjectPoint(diagramLayoutModel, point);
    }

    /**
     * The point of a class diagram object. A class is placed by a single point, unlike an edge,
     * whose diagram object owns the chain of its edge points.
     *
     * @param diagramLayoutModel the model holding the class diagram object
     * @param classDoMRID the mRID of the class diagram object
     * @return the point of the class, or null if it has none
     */
    public DiagramObjectPoint classPointOf(Model diagramLayoutModel, MRID classDoMRID) {
        var points = DLObjectFetcher.fetchDOPsForDO(diagramLayoutModel, classDoMRID);
        return points.isEmpty() ? null : points.getFirst();
    }

    /**
     * Resolves the glue point of a class diagram object, the point docking points of edges are
     * glued to. A class point without glue point, created before glue points existed, gets one.
     *
     * @param diagramLayoutModel the model holding the class diagram object
     * @param classDoMRID the mRID of the class diagram object
     * @return the mRID of the glue point, or null if the class diagram object has no point
     */
    public MRID resolveClassGluePoint(Model diagramLayoutModel, MRID classDoMRID) {
        var classPoint = classPointOf(diagramLayoutModel, classDoMRID);
        if (classPoint == null) {
            return null;
        }
        if (classPoint.getBelongsToGluePoint() != null) {
            return classPoint.getBelongsToGluePoint();
        }
        var gluePointMRID = insertDiagramObjectGluePoint(diagramLayoutModel);
        DLUpdates.deleteDiagramObjectPoint(diagramLayoutModel, classPoint.getMRID());
        classPoint.setBelongsToGluePoint(gluePointMRID);
        DLUpdates.insertDiagramObjectPoint(diagramLayoutModel, classPoint);
        return gluePointMRID;
    }

    /**
     * Helper method that creates a class {@link DiagramObject} together with its {@link
     * DiagramObjectGluePoint} and a {@link DiagramObjectPoint} referencing that glue point. This
     * bundles the three objects that always belong together for a class in a diagram, ensuring the
     * invariant that every class diagram object owns a point glued to a glue point.
     *
     * @param diagramLayoutModel the model into which the objects are inserted
     * @param diagramUUID the UUID of the diagram the class belongs to
     * @param className the name of the class represented by the diagram object
     * @param classUUID the UUID of the class represented by the diagram object
     * @param xPosition the x position of the class diagram object point
     * @param yPosition the y position of the class diagram object point
     * @return the mRID of the created diagram object
     */
    public MRID insertClassLayoutData(
            Model diagramLayoutModel,
            UUID diagramUUID,
            String className,
            UUID classUUID,
            double xPosition,
            double yPosition) {
        var gluePointMRID = insertDiagramObjectGluePoint(diagramLayoutModel);
        var doMRID =
                insertDiagramObject(
                        diagramLayoutModel,
                        diagramUUID,
                        className,
                        classUUID,
                        DiagramObjectStyle.CLASS);
        insertDiagramObjectPoint(
                diagramLayoutModel, doMRID, diagramUUID, xPosition, yPosition, null, gluePointMRID);
        return doMRID;
    }

    /**
     * Creates the diagram object of an edge. The edge gets no points: the edge is drawn straight
     * between its classes until edge points are stored for it.
     *
     * @param diagramLayoutModel the model into which the diagram object is inserted
     * @param diagramUUID the UUID of the diagram the edge belongs to
     * @param edge the two identified objects the edge connects
     * @param name the name of the edge diagram object
     * @return the mRID of the created diagram object
     */
    public MRID insertEdgeDiagramObject(
            Model diagramLayoutModel, UUID diagramUUID, EdgeKey edge, String name) {
        var diagramObjectMRID = new MRID(UUID.randomUUID());
        DLUpdates.insertDiagramObject(
                diagramLayoutModel,
                DiagramObject.builder()
                        .mRID(diagramObjectMRID)
                        .name(name)
                        .belongsToDiagramObjectStyle(edge.style())
                        .belongsToDiagram(new MRID(diagramUUID))
                        .belongsToIdentifiedObject(new MRID(edge.identifiedObject()))
                        .otherClass(new MRID(edge.otherClass()))
                        .build());
        return diagramObjectMRID;
    }

    /**
     * Helper method that deletes an edge {@link DiagramObject} together with its {@link
     * DiagramObjectPoint DiagramObjectPoints}, but deliberately leaves any referenced {@link
     * DiagramObjectGluePoint DiagramObjectGluePoints} untouched. This is the counterpart to the
     * class cascade delete: an edge only references glue points (via its docking points) that are
     * owned by classes, so deleting an edge must never remove them.
     *
     * @param diagramLayoutModel the model from which the objects are deleted
     * @param doMRID the mRID of the edge diagram object to delete
     */
    public void deleteEdgeLayoutData(Model diagramLayoutModel, MRID doMRID) {
        var dops = DLObjectFetcher.fetchDOPsForDO(diagramLayoutModel, doMRID);
        DLUpdates.deleteDiagramObject(diagramLayoutModel, doMRID);
        dops.forEach(dop -> DLUpdates.deleteDiagramObjectPoint(diagramLayoutModel, dop.getMRID()));
    }

    /**
     * Helper method for creating and inserting a label {@link DiagramObject} together with its
     * point into a given model.
     *
     * @param diagramLayoutModel the model into which the label is inserted
     * @param diagramUUID the UUID of the diagram the label belongs to
     * @param identifiedObjectUUID the UUID of the CIM resource the label is anchored to
     * @param style the style of the label
     * @param x the x position of the label
     * @param y the y position of the label
     * @return the mRID of the created label diagram object
     */
    public MRID insertLabel(
            Model diagramLayoutModel,
            UUID diagramUUID,
            UUID identifiedObjectUUID,
            DiagramObjectStyle style,
            double x,
            double y) {
        var labelMRID = new MRID(UUID.randomUUID());
        DLUpdates.insertDiagramObject(
                diagramLayoutModel,
                DiagramObject.builder()
                        .mRID(labelMRID)
                        .name(style.getStyleName())
                        .belongsToDiagramObjectStyle(style)
                        .belongsToDiagram(new MRID(diagramUUID))
                        .belongsToIdentifiedObject(new MRID(identifiedObjectUUID))
                        .build());
        insertDiagramObjectPoint(diagramLayoutModel, labelMRID, diagramUUID, x, y, null, null);
        return labelMRID;
    }

    /**
     * Deletes every label {@link DiagramObject} anchored to any of the given identified object
     * UUIDs, across all diagrams. Used to drop multiplicity/role name labels that become orphaned
     * when the CIM resource they describe (e.g. an association end) is deleted.
     *
     * @param diagramLayoutModel the model from which the labels are deleted
     * @param identifiedObjectUUIDs the UUIDs of the CIM resources whose labels are dropped
     */
    public void deleteLabelsFor(Model diagramLayoutModel, Set<UUID> identifiedObjectUUIDs) {
        if (identifiedObjectUUIDs.isEmpty()) {
            return;
        }
        for (var label : DLObjectFetcher.fetchAllLabelDOs(diagramLayoutModel)) {
            if (identifiedObjectUUIDs.contains(label.getBelongsToIdentifiedObject().getUuid())) {
                DLUpdates.deleteDiagramObjectCascade(diagramLayoutModel, label.getMRID());
            }
        }
    }

    /**
     * Inserts every {@link DiagramObjectStyle} this application uses. Deciding which styles exist
     * is specific to how this application uses the DiagramLayout profile, so that decision lives
     * here rather than in {@link DLUpdates}, which only knows how to insert one style at a time and
     * stays agnostic of how many kinds of style the application defines.
     *
     * @param diagramLayoutModel the model into which the styles are inserted
     */
    public void insertAllDiagramObjectStyles(Model diagramLayoutModel) {
        for (var style : DiagramObjectStyle.values()) {
            DLUpdates.insertDiagramObjectStyle(diagramLayoutModel, style);
        }
    }
}
