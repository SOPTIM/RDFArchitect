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

package org.rdfarchitect.services.update.classes;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.api.dto.ClassUMLAdaptedDTO;
import org.rdfarchitect.api.dto.ClassUMLAdaptedMapper;
import org.rdfarchitect.api.dto.dl.ClassLayoutPositionDTO;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.database.inmemory.diagrams.ClassInDiagram;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSBelongsToCategory;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSSubClassOf;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.CIMClassUtils;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.services.ChangeDescriptions;
import org.rdfarchitect.services.diagrams.CrossProfileUtils;
import org.rdfarchitect.services.diagrams.RemoveFromCustomDiagramUseCase;
import org.rdfarchitect.services.dl.update.SyncDiagramLayoutUseCase;
import org.rdfarchitect.services.dl.update.classlayout.CreateClassLayoutDataUseCase;
import org.rdfarchitect.services.dl.update.classlayout.CrossProfileDiagramLayoutUseCase;
import org.rdfarchitect.services.dl.update.classlayout.DeleteClassLayoutDataUseCase;
import org.rdfarchitect.services.dl.update.classlayout.UpdateDiagramObjectNameUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class UpdateClassService
        implements AddClassUseCase, ReplaceClassUseCase, DeleteClassUseCase {

    private final DatabasePort databasePort;
    private final ClassUMLAdaptedMapper classMapper;
    private final PackageMapper packageMapper;
    private final boolean newValuesAsBlankNode;

    private final CreateClassLayoutDataUseCase createClassLayoutDataUseCase;
    private final UpdateDiagramObjectNameUseCase updateDiagramObjectNameUseCase;
    private final DeleteClassLayoutDataUseCase deleteClassLayoutDataUseCase;
    private final RemoveFromCustomDiagramUseCase removeFromCustomDiagramUseCase;
    private final CrossProfileDiagramLayoutUseCase crossProfileDiagramLayoutUseCase;
    private final SyncDiagramLayoutUseCase syncDiagramLayoutUseCase;

    public UpdateClassService(
            DatabasePort databasePort,
            ClassUMLAdaptedMapper classMapper,
            PackageMapper packageMapper,
            CreateClassLayoutDataUseCase createClassLayoutDataUseCase,
            UpdateDiagramObjectNameUseCase updateDiagramObjectNameUseCase,
            DeleteClassLayoutDataUseCase deleteClassLayoutDataUseCase,
            @Value("${attributes.newValuesBlankNode:false}") boolean newValuesAsBlankNode,
            CrossProfileDiagramLayoutUseCase crossProfileDiagramLayoutUseCase,
            RemoveFromCustomDiagramUseCase removeFromCustomDiagramUseCase,
            SyncDiagramLayoutUseCase syncDiagramLayoutUseCase) {
        this.databasePort = databasePort;
        this.classMapper = classMapper;
        this.packageMapper = packageMapper;
        this.createClassLayoutDataUseCase = createClassLayoutDataUseCase;
        this.updateDiagramObjectNameUseCase = updateDiagramObjectNameUseCase;
        this.deleteClassLayoutDataUseCase = deleteClassLayoutDataUseCase;
        this.newValuesAsBlankNode = newValuesAsBlankNode;
        this.crossProfileDiagramLayoutUseCase = crossProfileDiagramLayoutUseCase;
        this.removeFromCustomDiagramUseCase = removeFromCustomDiagramUseCase;
        this.syncDiagramLayoutUseCase = syncDiagramLayoutUseCase;
    }

    /**
     * Renaming a class also renames it in the layout, in the diagrams it appears in and in the
     * cross-profile view. One enclosing transaction keeps that one change in the history and one
     * step to undo, rather than four the user never asked for separately.
     */
    @Override
    public void replaceClass(GraphIdentifier graphIdentifier, ClassUMLAdaptedDTO newClass) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            var oldClass = CIMResourceUtils.findClassToSave(graph, newClass.getUuid());
            var oldClassUri = oldClass.getURI();
            var oldPropertyUris = propertyUrisByUuid(graph, oldClassUri);
            var oldRanges = RetargetedAssociations.rangesOf(graph, oldClassUri);

            var cimClass = classMapper.toCIMObject(newClass);
            if (newClass.getFurtherSuperClasses() == null) {
                cimClass.setSuperClasses(
                        withFurtherSuperClassesOf(oldClass, cimClass.firstSuperClass()));
            }
            assertNoPackageWithSameIri(graph, cimClass);
            var releasedUuid =
                    CIMUpdates.replaceClass(
                            graph,
                            databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                            cimClass,
                            newValuesAsBlankNode);

            if (releasedUuid != null) {
                deleteClassLayoutDataUseCase.deleteClassLayoutData(graphIdentifier, releasedUuid);
                removeFromCustomDiagramUseCase.removeFromAllDiagrams(graphIdentifier, releasedUuid);
            }

            updateDiagramObjectNameUseCase.updateDiagramObjectName(
                    graphIdentifier, newClass.getUuid(), newClass.getLabel());

            var newClassUri = cimClass.getUri().toString();
            if (!oldClassUri.equals(newClassUri)) {
                crossProfileDiagramLayoutUseCase.migrateLayoutToNewClassUri(
                        graphIdentifier.workspaceName(),
                        CrossProfileUtils.mergedUuid(oldClassUri),
                        CrossProfileUtils.mergedUuid(newClassUri),
                        newClassUri,
                        renamedProperties(oldPropertyUris, propertyUrisByUuid(graph, newClassUri)),
                        diagramsShowing(transaction, oldClassUri));
            }

            RetargetedAssociations.forgetCourseOfRetargeted(
                    transaction, graphIdentifier.schemaName(), oldRanges, oldClassUri, newClassUri);
            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            transaction.commit(describeClassUpdate(oldClassUri, cimClass.getUri().getSuffix()));
        }
    }

    /**
     * Completes the superclass of a client that knows only one. A client sees the first superclass
     * of the class, so a new one, or none, replaces that one. All others are kept.
     */
    private static List<RDFSSubClassOf> withFurtherSuperClassesOf(
            Resource oldClass, RDFSSubClassOf superClass) {
        var oldSuperClasses =
                CIMClassUtils.findDirectSuperClasses(oldClass).stream()
                        .map(resource -> new URI(resource.getURI()))
                        .toList();
        var result = new ArrayList<RDFSSubClassOf>();
        if (superClass != null) {
            result.add(superClass);
        }
        var isKnown = superClass != null && oldSuperClasses.contains(superClass.getUri());
        oldSuperClasses.stream()
                .skip(isKnown ? 0 : 1)
                .filter(uri -> superClass == null || !uri.equals(superClass.getUri()))
                .map(uri -> new RDFSSubClassOf(uri, new RDFSLabel(uri.getSuffix(), "en")))
                .forEach(result::add);
        return result;
    }

    /**
     * The workspace diagrams that still show a class with the given IRI after a rename, e.g. one of
     * a profile it was not renamed in. They keep the layout for it, and the renamed class is placed
     * there as a new one.
     */
    private static Set<UUID> diagramsShowing(WorkspaceTransaction transaction, String classUri) {
        var diagrams = new HashSet<UUID>();
        if (definedInAnySchema(transaction, classUri)) {
            diagrams.add(transaction.crossProfileDiagramId());
        }
        transaction
                .diagrams()
                .forEach(
                        (diagramUUID, diagram) -> {
                            if (diagram.getClasses().stream()
                                    .anyMatch(shown -> hasUri(transaction, shown, classUri))) {
                                diagrams.add(diagramUUID);
                            }
                        });
        return diagrams;
    }

    /**
     * A diagram may still name a class or a schema that no longer exists; it then shows neither.
     */
    private static boolean hasUri(
            WorkspaceTransaction transaction, ClassInDiagram shown, String classUri) {
        if (!transaction.schemaNames().contains(shown.getSchemaName())) {
            return false;
        }
        var model =
                ModelFactory.createModelForGraph(
                        transaction.graph(shown.getSchemaName()).getRdfGraph());
        return model.contains(model.getResource(classUri), RDFA.uuid, shown.getUuid().toString());
    }

    private static boolean definedInAnySchema(WorkspaceTransaction transaction, String classUri) {
        var uri = new URI(classUri);
        return transaction.schemaNames().stream()
                .anyMatch(
                        schemaName ->
                                CIMResourceUtils.containsClass(
                                        transaction.graph(schemaName).getRdfGraph(), uri));
    }

    /** The IRIs of the properties of a class, such as its association ends, by their UUID. */
    private static Map<String, String> propertyUrisByUuid(Graph graph, String classUri) {
        var model = ModelFactory.createModelForGraph(graph);
        var uris = new HashMap<String, String>();
        model.listSubjectsWithProperty(RDFS.domain, model.getResource(classUri))
                .forEachRemaining(
                        property -> {
                            var uuid = property.getProperty(RDFA.uuid);
                            if (uuid != null && property.isURIResource()) {
                                uris.put(uuid.getString(), property.getURI());
                            }
                        });
        return uris;
    }

    /**
     * The merged UUIDs of the properties whose IRI changed with their class, e.g. association ends
     * named after it, mapped to the merged UUIDs of their new IRIs.
     */
    private static Map<UUID, UUID> renamedProperties(
            Map<String, String> oldUris, Map<String, String> newUris) {
        var renamed = new HashMap<UUID, UUID>();
        oldUris.forEach(
                (uuid, oldUri) -> {
                    var newUri = newUris.get(uuid);
                    if (newUri != null && !newUri.equals(oldUri)) {
                        renamed.put(
                                CrossProfileUtils.mergedUuid(oldUri),
                                CrossProfileUtils.mergedUuid(newUri));
                    }
                });
        return renamed;
    }

    /** Names a rename by both names, since that is the change the reader will be looking for. */
    private static String describeClassUpdate(String oldClassUri, String newLabel) {
        var oldLabel = ChangeDescriptions.localName(oldClassUri);
        return oldLabel.equals(newLabel)
                ? "Updated class \"%s\"".formatted(newLabel)
                : "Renamed class \"%s\" to \"%s\"".formatted(oldLabel, newLabel);
    }

    @Override
    public UUID addClass(
            GraphIdentifier graphIdentifier,
            PackageDTO packageDTO,
            String classURIPrefix,
            String className,
            ClassLayoutPositionDTO classLayoutPosition) {
        var cimPackage = packageMapper.toCIMObject(packageDTO);
        UUID newClassUUID;
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            var newClass = constructClass(cimPackage, classURIPrefix, className);
            assertNoPackageWithSameIri(graph, newClass);
            newClassUUID =
                    CIMUpdates.insertClass(
                            graph,
                            databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                            newClass);
            createClassLayoutDataUseCase.createClassLayoutData(
                    graphIdentifier, packageDTO, className, newClassUUID, classLayoutPosition);
            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Added", "class", ChangeDescriptions.name(newClass.getLabel())));
        }

        return newClassUUID;
    }

    private CIMClass constructClass(
            CIMPackage cimPackage, String classURIPrefix, String classLabel) {
        var cimClass =
                CIMClass.builder()
                        .uri(new URI(classURIPrefix + classLabel))
                        .label(new RDFSLabel(classLabel, "en"))
                        .superClasses(List.of())
                        .comment(null);
        if (cimPackage != null) {
            cimClass.belongsToCategory(
                    new CIMSBelongsToCategory(
                            cimPackage.getUri(), cimPackage.getLabel(), cimPackage.getUuid()));
        }
        return cimClass.build();
    }

    private void assertNoPackageWithSameIri(Graph graph, CIMClass newClass) {
        var classUri = newClass.getUri().toNode();
        if (graph.contains(classUri, RDF.type.asNode(), CIMS.classCategory.asNode())) {
            throw new ResourceConflictException(
                    "Cannot save class "
                            + newClass.getUri()
                            + " because a package with the same IRI already exists.");
        }
    }

    /**
     * Deleting a class also takes its layout and its appearances in diagrams with it. As with a
     * rename, one enclosing transaction keeps that one change in the history and one step to undo.
     */
    @Override
    public void deleteClass(GraphIdentifier graphIdentifier, UUID classUUID) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var classResource = CIMResourceUtils.findResourceForUuid(ctx.getRdfGraph(), classUUID);
            var classLabel = CIMResourceUtils.findLabelForResource(classResource);
            CIMUpdates.deleteClass(
                    ctx.getRdfGraph(),
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID);

            deleteClassLayoutDataUseCase.deleteClassLayoutData(graphIdentifier, classUUID);
            removeFromCustomDiagramUseCase.removeFromAllDiagrams(graphIdentifier, classUUID);
            syncDiagramLayoutUseCase.syncDiagramLayout(graphIdentifier);

            transaction.commit("Deleted class \"%s\"".formatted(classLabel));
        }
    }
}
