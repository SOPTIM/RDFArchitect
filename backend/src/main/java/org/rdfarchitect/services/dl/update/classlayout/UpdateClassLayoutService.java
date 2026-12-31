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

package org.rdfarchitect.services.dl.update.classlayout;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.api.dto.dl.ClassLayoutPositionDTO;
import org.rdfarchitect.api.dto.dl.ClassPositionDTO;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.diagrams.ClassInDiagram;
import org.rdfarchitect.dl.data.dto.DiagramObject;
import org.rdfarchitect.dl.data.dto.DiagramObjectPoint;
import org.rdfarchitect.dl.data.dto.relations.DiagramObjectStyle;
import org.rdfarchitect.dl.data.dto.relations.MRID;
import org.rdfarchitect.dl.data.dto.relations.XYZPosition;
import org.rdfarchitect.dl.queries.select.DLObjectFetcher;
import org.rdfarchitect.dl.queries.update.DLUpdates;
import org.rdfarchitect.dl.rdf.resources.DL;
import org.rdfarchitect.models.cim.data.dto.facade.CIMModelFacade;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.relations.model.properties.CIMPropertyUtils;
import org.rdfarchitect.services.ChangeDescriptions;
import org.rdfarchitect.services.diagrams.CrossProfileUtils;
import org.rdfarchitect.services.dl.update.DiagramLayoutServiceUtils;
import org.rdfarchitect.services.dl.update.edgelayout.EdgeLayoutSync;
import org.rdfarchitect.services.dl.update.edgelayout.EdgeResolver;
import org.rdfarchitect.services.rendering.MergedClasses;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UpdateClassLayoutService
        implements UpdateClassPositionsUseCase,
                CreateClassLayoutDataUseCase,
                DeleteClassLayoutDataUseCase,
                UpdateDiagramObjectNameUseCase,
                CustomDiagramLayoutUseCase,
                CrossProfileDiagramLayoutUseCase {

    private final DatabasePort databasePort;
    private final PackageMapper packageMapper;

    @Override
    public void createClassLayoutData(
            GraphIdentifier graphIdentifier,
            PackageDTO packageDTO,
            String className,
            UUID classUUID,
            ClassLayoutPositionDTO classLayoutPosition) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagramLayout = ctx.getDiagramLayout();
            var diagramLayoutModel = diagramLayout.getDiagramLayoutModel();
            UUID packageUUID =
                    packageDTO != null
                            ? packageMapper.toCIMObject(packageDTO).getUuid()
                            : diagramLayout.getDefaultPackageMRID().getUuid();
            // Layout data is only created once a package is opened, so the diagram this object
            // belongs to may still be missing. Without it both fetch queries skip the object.
            if (DLObjectFetcher.fetchDiagram(diagramLayoutModel, packageUUID) == null) {
                DiagramLayoutServiceUtils.insertDiagram(diagramLayoutModel, packageUUID, "");
            }

            var existingDiagramObject =
                    DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                            diagramLayoutModel, packageUUID, classUUID, DiagramObjectStyle.CLASS);
            if (existingDiagramObject != null) {
                // The class takes over an uri that already had layout data, for example because a
                // class of that name was deleted while references to it remained. Keeping that
                // layout data avoids a second diagram object for the same class.
                if (classLayoutPosition != null) {
                    moveClassDOPPosition(
                            diagramLayoutModel,
                            existingDiagramObject,
                            packageUUID,
                            classLayoutPosition.getXPosition(),
                            classLayoutPosition.getYPosition(),
                            null);
                    transaction.commit(
                            ChangeDescriptions.actionOn(
                                    "Laid out", "class", ChangeDescriptions.name(className)));
                }
                return;
            }
            DiagramLayoutServiceUtils.insertClassLayoutData(
                    diagramLayoutModel,
                    packageUUID,
                    className,
                    classUUID,
                    classLayoutPosition != null
                            ? xBesideOrigin(
                                    classLayoutPosition.getXPosition(),
                                    classLayoutPosition.getYPosition())
                            : 0,
                    classLayoutPosition != null ? classLayoutPosition.getYPosition() : 0);
            EdgeLayoutSync.syncEdges(
                    diagramLayoutModel,
                    packageUUID,
                    EdgeResolver.forGraph(graphIdentifier.schemaName(), ctx.getRdfGraph()));
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Laid out", "class", ChangeDescriptions.name(className)));
        }
    }

    @Override
    public void updateClassPositions(
            GraphIdentifier graphIdentifier,
            UUID packageUUID,
            List<ClassPositionDTO> classPositionDTOList) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagramLayout = ctx.getDiagramLayout();
            var diagramLayoutModel = diagramLayout.getDiagramLayoutModel();
            var resolvedPackageUUID =
                    packageUUID != null
                            ? packageUUID
                            : diagramLayout.getDefaultPackageMRID().getUuid();
            var firstLayout =
                    DiagramLayoutServiceUtils.hasNoClassLayout(
                            diagramLayoutModel, resolvedPackageUUID);

            if (applyClassPositions(
                    diagramLayoutModel, resolvedPackageUUID, classPositionDTOList)) {
                EdgeLayoutSync.syncEdges(
                        diagramLayoutModel,
                        resolvedPackageUUID,
                        EdgeResolver.forGraph(graphIdentifier.schemaName(), ctx.getRdfGraph()));
            }

            DiagramLayoutServiceUtils.commitLayout(
                    transaction,
                    firstLayout,
                    ChangeDescriptions.actionIn(
                            "Moved classes",
                            "package",
                            ChangeDescriptions.packageName(
                                    ctx.getRdfGraph(), diagramLayoutModel, resolvedPackageUUID)));
        }
    }

    @Override
    public void updateClassPositions(
            String workspaceName, UUID diagramUUID, List<ClassPositionDTO> classPositionDTOList) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var diagramLayoutModel = transaction.layout().getDiagramLayoutModel();
            var firstLayout =
                    DiagramLayoutServiceUtils.hasNoClassLayout(diagramLayoutModel, diagramUUID);
            if (applyClassPositions(diagramLayoutModel, diagramUUID, classPositionDTOList)) {
                EdgeLayoutSync.syncEdges(
                        diagramLayoutModel,
                        diagramUUID,
                        EdgeResolver.forDataset(databasePort, workspaceName));
            }
            DiagramLayoutServiceUtils.commitLayout(
                    transaction,
                    firstLayout,
                    ChangeDescriptions.actionIn(
                            "Moved classes",
                            "diagram",
                            ChangeDescriptions.diagramName(diagramLayoutModel, diagramUUID)));
        }
    }

    /**
     * Moves the classes of a diagram, creating the layout data of classes that have none yet,
     * inside a transaction the caller holds. The docking points glued to a moved class move along,
     * see {@link #shiftGluedEdgePoints}.
     *
     * @return whether layout data was created for a class, in which case the classes may have
     *     gained edges in the diagram
     */
    public static boolean applyClassPositions(
            Model diagramLayoutModel,
            UUID diagramUUID,
            List<ClassPositionDTO> classPositionDTOList) {
        var createdClassLayoutData = false;
        var shifts = new ArrayList<ClassShift>();
        for (var classPositionDTO : classPositionDTOList) {
            var diagramObject =
                    DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                            diagramLayoutModel,
                            diagramUUID,
                            classPositionDTO.getClassUUID(),
                            DiagramObjectStyle.CLASS);
            if (diagramObject == null) {
                if (DLObjectFetcher.fetchDiagram(diagramLayoutModel, diagramUUID) == null) {
                    DiagramLayoutServiceUtils.insertDiagram(diagramLayoutModel, diagramUUID, "");
                }
                DiagramLayoutServiceUtils.insertClassLayoutData(
                        diagramLayoutModel,
                        diagramUUID,
                        "",
                        classPositionDTO.getClassUUID(),
                        xBesideOrigin(
                                classPositionDTO.getXPosition(), classPositionDTO.getYPosition()),
                        classPositionDTO.getYPosition());
                createdClassLayoutData = true;
                continue;
            }
            var shift =
                    moveClassDOPPosition(
                            diagramLayoutModel,
                            diagramObject,
                            diagramUUID,
                            classPositionDTO.getXPosition(),
                            classPositionDTO.getYPosition(),
                            classPositionDTO.getZPosition());
            if (shift != null) {
                shifts.add(shift);
            }
        }
        shiftGluedEdgePoints(diagramLayoutModel, shifts);
        return createdClassLayoutData;
    }

    /**
     * Moves the docking points glued to the moved classes by the distance their class moved, and
     * the bend points of an edge whose docking points at both sides moved by the same distance, as
     * the frontend does for the edges it shows. Edges hidden by a filter are not sent by the
     * frontend, so without this their docking points would stay where the class was. The points of
     * edges the frontend does send are overwritten with the sent ones afterwards.
     */
    private static void shiftGluedEdgePoints(Model diagramLayoutModel, List<ClassShift> shifts) {
        var dockingPointShiftsByEdge = new HashMap<Resource, List<ClassShift>>();
        for (var shift : shifts) {
            if (shift.isZero()) {
                continue;
            }
            var gluePoint = diagramLayoutModel.createResource(shift.gluePoint().getFullMRID());
            var classPoint = diagramLayoutModel.createResource(shift.classPoint().getFullMRID());
            for (var dockingPoint :
                    diagramLayoutModel
                            .listResourcesWithProperty(DL.belongsToGluePoint, gluePoint)
                            .toList()) {
                if (dockingPoint.equals(classPoint)) {
                    continue;
                }
                shiftPoint(dockingPoint, shift);
                var edgeDO = dockingPoint.getPropertyResourceValue(DL.belongsToDiagramObject);
                if (edgeDO != null) {
                    dockingPointShiftsByEdge
                            .computeIfAbsent(edgeDO, edge -> new ArrayList<>())
                            .add(shift);
                }
            }
        }
        for (var entry : dockingPointShiftsByEdge.entrySet()) {
            var dockingPointShifts = entry.getValue();
            if (dockingPointShifts.size() != 2
                    || !dockingPointShifts.get(0).sameDistance(dockingPointShifts.get(1))) {
                continue;
            }
            for (var bendPoint :
                    diagramLayoutModel
                            .listResourcesWithProperty(DL.belongsToDiagramObject, entry.getKey())
                            .toList()) {
                if (!bendPoint.hasProperty(DL.belongsToGluePoint)) {
                    shiftPoint(bendPoint, dockingPointShifts.get(0));
                }
            }
        }
    }

    private static void shiftPoint(Resource point, ClassShift shift) {
        shiftCoordinate(point, DL.xPosition, shift.dx());
        shiftCoordinate(point, DL.yPosition, shift.dy());
    }

    /**
     * Shifts one coordinate of a point. A coordinate that is no number is left as it is, so a
     * broken point does not abort moving the classes.
     */
    private static void shiftCoordinate(Resource point, Property coordinate, double distance) {
        var statement = point.getProperty(coordinate);
        if (statement == null) {
            return;
        }
        double value;
        try {
            value = Double.parseDouble(statement.getString());
        } catch (NumberFormatException e) {
            return;
        }
        statement.changeObject(
                ResourceFactory.createPlainLiteral(String.valueOf(value + distance)));
    }

    /**
     * The distance a class moved, with the point of the class and the glue point its docking points
     * are glued to.
     */
    private record ClassShift(MRID classPoint, MRID gluePoint, double dx, double dy) {

        boolean isZero() {
            return dx == 0 && dy == 0;
        }

        boolean sameDistance(ClassShift other) {
            return dx == other.dx && dy == other.dy;
        }
    }

    /**
     * The x position to store for a class that is placed at the given position. A point at (0, 0)
     * marks a class without a layout, so a class placed exactly there is stored one pixel beside
     * it.
     */
    private static double xBesideOrigin(double xPosition, double yPosition) {
        return xPosition == 0 && yPosition == 0 ? 1 : xPosition;
    }

    /**
     * Moves the diagram object point of an existing class diagram object. If the diagram object has
     * no point yet, a new one is created. The glue point invariant is upheld: the (re)created point
     * always references the class' glue point, reusing an existing one or creating it if missing.
     *
     * @param zPosition the stacking order to apply, or {@code null} to keep the current one.
     * @return the distance the class moved, or null if it had no point before
     */
    private static ClassShift moveClassDOPPosition(
            Model diagramLayoutModel,
            DiagramObject diagramObject,
            UUID diagramUUID,
            double requestedXPosition,
            double yPosition,
            Integer zPosition) {
        var xPosition = xBesideOrigin(requestedXPosition, yPosition);
        var diagramObjectPoint =
                DiagramLayoutServiceUtils.classPointOf(diagramLayoutModel, diagramObject.getMRID());

        if (diagramObjectPoint == null) {
            DiagramLayoutServiceUtils.insertDiagramObjectPoint(
                    diagramLayoutModel,
                    diagramObject.getMRID(),
                    diagramUUID,
                    xPosition,
                    yPosition,
                    null,
                    resolveGluePointMRID(diagramLayoutModel, diagramObject.getMRID()));
            return null;
        }

        var previousPosition = diagramObjectPoint.getPosition();
        DLUpdates.deleteDiagramObjectPoint(diagramLayoutModel, diagramObjectPoint.getMRID());
        diagramObjectPoint.setPosition(
                new XYZPosition(
                        xPosition,
                        yPosition,
                        zPosition != null ? zPosition : diagramObjectPoint.getPosition().getZ()));
        if (diagramObjectPoint.getBelongsToGluePoint() == null) {
            diagramObjectPoint.setBelongsToGluePoint(
                    resolveGluePointMRID(diagramLayoutModel, diagramObject.getMRID()));
        }
        DLUpdates.insertDiagramObjectPoint(diagramLayoutModel, diagramObjectPoint);
        return new ClassShift(
                diagramObjectPoint.getMRID(),
                diagramObjectPoint.getBelongsToGluePoint(),
                xPosition - previousPosition.getX(),
                yPosition - previousPosition.getY());
    }

    /**
     * Resolves the glue point mRID for a class diagram object, reusing the existing glue point or
     * creating a new one if the class does not have one yet.
     */
    private static MRID resolveGluePointMRID(Model diagramLayoutModel, MRID diagramObjectMRID) {
        var gluePoint = DLObjectFetcher.fetchGluePointForDO(diagramLayoutModel, diagramObjectMRID);
        return gluePoint != null
                ? gluePoint.getMRID()
                : DiagramLayoutServiceUtils.insertDiagramObjectGluePoint(diagramLayoutModel);
    }

    @Override
    public void updateDiagramObjectName(
            GraphIdentifier graphIdentifier, UUID classUUID, String name) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagramLayoutModel = ctx.getDiagramLayout().getDiagramLayoutModel();
            for (var diagramObject :
                    DLObjectFetcher.fetchAllDOs(
                            diagramLayoutModel, classUUID, DiagramObjectStyle.CLASS)) {
                DLUpdates.updateDiagramObjectName(diagramLayoutModel, diagramObject, name);
            }
            transaction.commit(
                    ChangeDescriptions.actionOn("Renamed", "class", ChangeDescriptions.name(name))
                            + " in the diagrams");
        }
    }

    @Override
    public void deleteClassLayoutData(GraphIdentifier graphIdentifier, UUID classUUID) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagramLayoutModel = ctx.getDiagramLayout().getDiagramLayoutModel();
            var diagramUUIDs = new LinkedHashSet<UUID>();
            for (var diagramObject :
                    DLObjectFetcher.fetchAllDOs(
                            diagramLayoutModel, classUUID, DiagramObjectStyle.CLASS)) {
                DLUpdates.deleteDiagramObjectCascade(diagramLayoutModel, diagramObject.getMRID());
                diagramUUIDs.add(diagramObject.getBelongsToDiagram().getUuid());
            }
            var className = ChangeDescriptions.className(ctx.getRdfGraph(), classUUID);
            deleteOrphanedLabels(diagramLayoutModel, ctx.getRdfGraph(), classUUID);
            var edgeResolver =
                    EdgeResolver.forGraph(graphIdentifier.schemaName(), ctx.getRdfGraph());
            for (var diagramUUID : diagramUUIDs) {
                EdgeLayoutSync.syncEdges(diagramLayoutModel, diagramUUID, edgeResolver);
            }
            transaction.commit(
                    ChangeDescriptions.actionOn("Removed the layout of", "class", className));
        }
    }

    /**
     * Drops the layout of labels anchored to an association end of the deleted class. Labels are
     * anchored to the resource whose text they display, e.g. an association end, so deleting a
     * class leaves the labels of its associations behind: {@code CIMUpdates.deleteClass} never
     * cascades to a class's associations, so their own {@code rdfa:uuid} outlives the class.
     */
    private void deleteOrphanedLabels(Model diagramLayoutModel, Graph rdfGraph, UUID classUUID) {
        var danglingAssociationEndUuids = danglingAssociationEndUuids(rdfGraph, classUUID);
        DiagramLayoutServiceUtils.deleteLabelsFor(diagramLayoutModel, danglingAssociationEndUuids);
    }

    /**
     * Finds the UUIDs of both ends of every association still pointing at the deleted class as its
     * domain or range, so their multiplicity labels can be dropped. Includes each association's
     * inverse end, since a label may be anchored to either side of the pair.
     */
    private Set<UUID> danglingAssociationEndUuids(Graph rdfGraph, UUID classUUID) {
        var model = ModelFactory.createModelForGraph(rdfGraph);
        var classResource =
                model.listSubjectsWithProperty(RDFA.uuid, classUUID.toString())
                        .nextOptional()
                        .orElse(null);
        if (classResource == null) {
            return Set.of();
        }

        Set<Resource> associationEnds = new LinkedHashSet<>();
        associationEnds.addAll(
                model.listSubjectsWithProperty(RDFS.domain, classResource)
                        .filterKeep(CIMPropertyUtils::isAssociation)
                        .toList());
        associationEnds.addAll(
                model.listSubjectsWithProperty(RDFS.range, classResource)
                        .filterKeep(CIMPropertyUtils::isAssociation)
                        .toList());

        Set<UUID> uuids = new HashSet<>();
        for (var end : associationEnds) {
            uuids.add(CIMResourceUtils.findUuidForResource(end));
            var inverse = end.getProperty(CIMS.inverseRoleName);
            if (inverse != null && inverse.getObject().isResource()) {
                uuids.add(CIMResourceUtils.findUuidForResource(inverse.getObject().asResource()));
            }
        }
        return uuids;
    }

    @Override
    public void addClassesToCustomDiagram(
            GraphIdentifier graphIdentifier, UUID diagramUUID, List<ClassInDiagram> classes) {
        if (classes.isEmpty()) {
            return;
        }

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagram = ctx.getCustomDiagrams().get(diagramUUID);
            if (diagram != null) {
                var updated = diagram.getClasses();
                updated.addAll(classes);
                diagram.setClasses(updated);
            }
            var diagramLayoutModel = ctx.getDiagramLayout().getDiagramLayoutModel();
            insertLayoutForClasses(
                    diagramLayoutModel,
                    diagramUUID,
                    classes.stream()
                            .map(ClassInDiagram::getUuid)
                            .collect(Collectors.toCollection(LinkedHashSet::new)));
            EdgeLayoutSync.syncEdges(
                    diagramLayoutModel,
                    diagramUUID,
                    EdgeResolver.forGraph(graphIdentifier.schemaName(), ctx.getRdfGraph()));
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Added classes to",
                            "diagram",
                            ChangeDescriptions.diagramName(diagram)));
        }
    }

    private static Set<UUID> mergedUuidsOf(
            List<ClassInDiagram> classes, Map<UUID, String> classUriByUuid) {
        var mergedUuids = new LinkedHashSet<UUID>();
        for (var cls : classes) {
            var classUri = classUriByUuid.get(cls.getUuid());
            if (classUri != null) {
                mergedUuids.add(CrossProfileUtils.mergedUuid(classUri));
            }
        }
        return mergedUuids;
    }

    private static void insertLayoutForClasses(
            Model diagramLayoutModel, UUID diagramUUID, Set<UUID> mergedUuids) {
        if (DLObjectFetcher.fetchDiagram(diagramLayoutModel, diagramUUID) == null) {
            DiagramLayoutServiceUtils.insertDiagram(diagramLayoutModel, diagramUUID, "");
        }
        for (var mergedUuid : mergedUuids) {
            if (DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                            diagramLayoutModel, diagramUUID, mergedUuid, DiagramObjectStyle.CLASS)
                    != null) {
                continue;
            }
            DiagramLayoutServiceUtils.insertClassLayoutData(
                    diagramLayoutModel, diagramUUID, "", mergedUuid, 0, 0);
        }
    }

    @Override
    public void removeClassesFromCustomDiagram(
            GraphIdentifier graphIdentifier, UUID diagramUUID, List<UUID> classUUIDs) {
        if (classUUIDs.isEmpty()) {
            return;
        }

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var diagram = ctx.getCustomDiagrams().get(diagramUUID);
            if (diagram != null) {
                var updated = diagram.getClasses();
                updated.removeIf(cls -> classUUIDs.contains(cls.getUuid()));
                diagram.setClasses(updated);
            }
            var diagramLayoutModel = ctx.getDiagramLayout().getDiagramLayoutModel();
            deleteLayoutForClasses(diagramLayoutModel, diagramUUID, classUUIDs);
            EdgeLayoutSync.syncEdges(
                    diagramLayoutModel,
                    diagramUUID,
                    EdgeResolver.forGraph(graphIdentifier.schemaName(), ctx.getRdfGraph()));
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Removed classes from",
                            "diagram",
                            ChangeDescriptions.diagramName(diagram)));
        }
    }

    private static Predicate<ClassInDiagram> removedByAnyOf(
            List<UUID> classUUIDs, Map<UUID, String> classUriByUuid) {
        return cls -> {
            if (classUUIDs.contains(cls.getUuid())) {
                return true;
            }
            var classUri = classUriByUuid.get(cls.getUuid());
            return classUri != null && classUUIDs.contains(CrossProfileUtils.mergedUuid(classUri));
        };
    }

    private static void deleteLayoutForClasses(
            Model diagramLayoutModel, UUID diagramUUID, List<UUID> classUUIDs) {
        for (var classUUID : classUUIDs) {
            var diagramObject =
                    DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                            diagramLayoutModel, diagramUUID, classUUID, DiagramObjectStyle.CLASS);
            if (diagramObject != null) {
                DLUpdates.deleteDiagramObjectCascade(diagramLayoutModel, diagramObject.getMRID());
            }
        }
    }

    @Override
    public void addClassesToCustomDatasetDiagram(
            String workspaceName, UUID diagramUUID, List<ClassInDiagram> classes) {
        if (classes.isEmpty()) {
            return;
        }
        var schemaNames = classes.stream().map(c -> c.getSchemaName()).collect(Collectors.toSet());
        var existingSchemaNames = new HashSet<>(databasePort.listSchemaNames(workspaceName));
        if (!existingSchemaNames.containsAll(schemaNames)) {
            throw new IllegalArgumentException(
                    "Some referenced graphs do not exist in dataset: " + workspaceName);
        }

        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var diagram = transaction.diagrams().get(diagramUUID);
            if (diagram != null) {
                var updated = diagram.getClasses();
                updated.addAll(classes);
                diagram.setClasses(updated);
            }
            var diagramLayoutModel = transaction.layout().getDiagramLayoutModel();
            insertLayoutForClasses(
                    diagramLayoutModel,
                    diagramUUID,
                    mergedUuidsOf(classes, classUriByUuid(workspaceName, classes)));
            EdgeLayoutSync.syncEdges(
                    diagramLayoutModel,
                    diagramUUID,
                    EdgeResolver.forDataset(databasePort, workspaceName));
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Added classes to",
                            "diagram",
                            ChangeDescriptions.diagramName(diagram)));
        }
    }

    private Map<UUID, String> classUriByUuid(String workspaceName, List<ClassInDiagram> classes) {
        var existingSchemaNames = new HashSet<>(databasePort.listSchemaNames(workspaceName));
        var classesBySchemaName =
                classes.stream()
                        .filter(cls -> cls.getSchemaName() != null && cls.getUuid() != null)
                        .filter(cls -> existingSchemaNames.contains(cls.getSchemaName()))
                        .collect(Collectors.groupingBy(cls -> cls.getSchemaName()));

        var classUriByUuid = new HashMap<UUID, String>();
        for (var entry : classesBySchemaName.entrySet()) {
            var identifier = new GraphIdentifier(workspaceName, entry.getKey());
            try (var transaction =
                    databasePort.beginTransaction(identifier.workspaceName(), ReadWrite.READ)) {
                var ctx = transaction.graph(identifier.schemaName());
                var model =
                        new CIMModelFacade(
                                entry.getKey(),
                                ModelFactory.createModelForGraph(ctx.getRdfGraph()));
                classUriByUuid.putAll(
                        MergedClasses.classUriByUuid(
                                entry.getValue(), Map.of(entry.getKey(), model)));
            }
        }
        return classUriByUuid;
    }

    @Override
    public void removeClassesFromCustomDatasetDiagram(
            String workspaceName, UUID diagramUUID, List<UUID> classUUIDs) {
        if (classUUIDs.isEmpty()) {
            return;
        }

        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var model = transaction.layout().getDiagramLayoutModel();
            var diagram = transaction.diagrams().get(diagramUUID);
            if (diagram == null) {
                deleteLayoutForClasses(model, diagramUUID, classUUIDs);
            } else {
                var updated = diagram.getClasses();
                var classUriByUuid = classUriByUuid(workspaceName, updated);
                updated.removeIf(removedByAnyOf(classUUIDs, classUriByUuid));
                diagram.setClasses(updated);

                var stillRendered = mergedUuidsOf(updated, classUriByUuid);
                deleteLayoutForClasses(
                        model,
                        diagramUUID,
                        classUUIDs.stream().filter(uuid -> !stillRendered.contains(uuid)).toList());
            }
            EdgeLayoutSync.syncEdges(
                    model, diagramUUID, EdgeResolver.forDataset(databasePort, workspaceName));
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Removed classes from",
                            "diagram",
                            ChangeDescriptions.diagramName(diagram)));
        }
    }

    @Override
    public void migrateLayoutToNewClassUri(
            String workspaceName,
            UUID oldMergedUuid,
            UUID newMergedUuid,
            String newClassUri,
            Map<UUID, UUID> renamedProperties,
            Set<UUID> diagramsShowingOldClass) {
        var renamed = new HashMap<>(renamedProperties);
        renamed.put(oldMergedUuid, newMergedUuid);
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            var model = transaction.layout().getDiagramLayoutModel();

            var diagramUUIDs = new LinkedHashSet<UUID>();
            diagramUUIDs.add(transaction.crossProfileDiagramId());
            diagramUUIDs.addAll(transaction.diagrams().keySet());
            diagramUUIDs.removeAll(diagramsShowingOldClass);

            for (var diagramUUID : diagramUUIDs) {
                migrateLayoutToNewClassUri(
                        model, diagramUUID, oldMergedUuid, newMergedUuid, newClassUri, renamed);
            }
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Moved the layout of",
                            "class",
                            ChangeDescriptions.localName(newClassUri)));
        }
    }

    private static void migrateLayoutToNewClassUri(
            Model model,
            UUID diagramUUID,
            UUID oldMergedUuid,
            UUID newMergedUuid,
            String newClassUri,
            Map<UUID, UUID> renamed) {
        if (DLObjectFetcher.fetchDiagram(model, diagramUUID) == null) {
            return;
        }

        var existingNew =
                DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                        model, diagramUUID, newMergedUuid, DiagramObjectStyle.CLASS);
        if (existingNew != null) {
            return;
        }

        var oldDO =
                DLObjectFetcher.fetchDiagramDOForIdentifiedObject(
                        model, diagramUUID, oldMergedUuid, DiagramObjectStyle.CLASS);
        if (oldDO == null) {
            return;
        }

        var oldDOP = DiagramLayoutServiceUtils.classPointOf(model, oldDO.getMRID());
        var position = oldDOP.getPosition();

        var gluePointMRID = oldDOP.getBelongsToGluePoint();
        if (gluePointMRID == null) {
            gluePointMRID = DiagramLayoutServiceUtils.insertDiagramObjectGluePoint(model);
        } else {
            // The old class layout is deleted later; without its reference the glue point survives
            // that, so the docking points glued to it follow the class to its new layout.
            model.removeAll(
                    model.getResource(oldDOP.getMRID().getFullMRID()), DL.belongsToGluePoint, null);
        }
        rekeyEdgesAndLabels(model, diagramUUID, renamed);
        var newDoMRID =
                DiagramLayoutServiceUtils.insertDiagramObject(
                        model, diagramUUID, newClassUri, newMergedUuid, DiagramObjectStyle.CLASS);

        var newDiagramObjectPoint =
                DiagramObjectPoint.builder()
                        .mRID(new MRID(UUID.randomUUID()))
                        .position(
                                new XYZPosition(
                                        position.getX(), position.getY(), position.getZ() + 1))
                        .belongsToDiagramObject(newDoMRID)
                        .belongsToGluePoint(gluePointMRID)
                        .build();
        DLUpdates.insertDiagramObjectPoint(model, newDiagramObjectPoint);
    }

    /**
     * Points the edges and labels of a renamed class to the new merged UUIDs of the class and of
     * its properties, so they keep their points and positions. In workspace diagrams they are
     * identified by these UUIDs, which are derived from the IRIs: inheritance edges by their
     * classes, association edges and their labels by the association ends.
     */
    private static void rekeyEdgesAndLabels(
            Model model, UUID diagramUUID, Map<UUID, UUID> renamed) {
        var renamedResources = new HashMap<Resource, Resource>();
        renamed.forEach(
                (oldUuid, newUuid) ->
                        renamedResources.put(
                                ResourceFactory.createResource(new MRID(oldUuid).getFullMRID()),
                                ResourceFactory.createResource(new MRID(newUuid).getFullMRID())));
        var diagramObjects =
                new ArrayList<>(DLObjectFetcher.fetchDiagramEdgeDOs(model, new MRID(diagramUUID)));
        diagramObjects.addAll(DLObjectFetcher.fetchDiagramLabelDOs(model, diagramUUID));
        for (var diagramObject : diagramObjects) {
            var resource = model.getResource(diagramObject.getMRID().getFullMRID());
            for (var property : List.of(DL.belongsToIdentifiedObject, DL.otherClass)) {
                var statement = resource.getProperty(property);
                var newObject =
                        statement == null ? null : renamedResources.get(statement.getObject());
                if (newObject != null) {
                    model.remove(statement);
                    model.add(resource, property, newObject);
                }
            }
        }
    }
}
