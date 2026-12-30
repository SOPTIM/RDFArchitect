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

package org.rdfarchitect.services;

import lombok.AllArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.api.dto.ClassExtensionResultDTO;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.models.cim.data.CIMObjectFetcher;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.facade.ICIMResource;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSBelongsToCategory;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.relations.CIMClassRelationFinder;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.services.select.LocateClassUseCase;
import org.rdfarchitect.services.update.packages.AddPackageUseCase;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class ClassExtensionService implements ClassExtensionUseCase, PreviewClassExtensionUseCase {

    private DatabasePort databasePort;
    private LocateClassUseCase locateClassUseCase;
    private AddPackageUseCase addPackageUseCase;

    @Override
    public List<ClassExtensionResultDTO> extendClasses(
            String workspaceName,
            List<String> classUUIDs,
            GraphIdentifier newGraphIdentifier,
            boolean withInheritance,
            String superClassPackage) {
        var plan = plan(workspaceName, classUUIDs, newGraphIdentifier, withInheritance);
        var superClassCategory =
                superClassPackage == null
                        ? null
                        : new CIMSBelongsToCategory(
                                new URI(superClassPackage), new RDFSLabel(), null);
        plan.newSuperClassStubs().forEach(stub -> stub.setBelongsToCategory(superClassCategory));
        var stubs = new ArrayList<>(plan.newSuperClassStubs());
        stubs.addAll(plan.stubsBySourceUUID().values());

        try (var transaction =
                databasePort.beginTransaction(
                        newGraphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var newGraph = transaction.graph(newGraphIdentifier.schemaName()).getRdfGraph();
            var insertedUris =
                    insertStubs(newGraphIdentifier, newGraph, stubs, plan.packageComments());
            var model = ModelFactory.createModelForGraph(newGraph);
            var results =
                    plan.stubsBySourceUUID().entrySet().stream()
                            .map(
                                    entry ->
                                            result(
                                                    newGraphIdentifier,
                                                    model,
                                                    entry.getKey(),
                                                    entry.getValue(),
                                                    insertedUris))
                            .toList();
            if (!insertedUris.isEmpty()) {
                transaction.commit(describeAddition(stubs, insertedUris, newGraphIdentifier));
            }
            return results;
        }
    }

    /** Reports a requested class with the uuids it has in the new graph, after the inserts. */
    private static ClassExtensionResultDTO result(
            GraphIdentifier newGraphIdentifier,
            Model newModel,
            String sourceUUID,
            CIMClass stub,
            Set<String> insertedUris) {
        var uri = stub.getUri().toString();
        var target =
                org.rdfarchitect.models.cim.data.dto.facade.CIMClass.fromResource(
                        newGraphIdentifier.schemaName(), newModel, newModel.getResource(uri));
        return new ClassExtensionResultDTO(
                UUID.fromString(sourceUUID),
                uuidOf(target),
                uuidOf(target.getBelongsToCategory()),
                insertedUris.contains(uri));
    }

    @Override
    public List<String> previewExtension(
            String workspaceName, List<String> classUUIDs, GraphIdentifier newGraphIdentifier) {
        return plan(workspaceName, classUUIDs, newGraphIdentifier, true)
                .newSuperClassStubs()
                .stream()
                .map(CIMClass::getUri)
                .sorted(Comparator.comparing(URI::getSuffix, String.CASE_INSENSITIVE_ORDER))
                .map(URI::toString)
                .toList();
    }

    /**
     * Reads the stubs of the requested classes and of their superclasses from their source graphs,
     * and finds the superclass stubs the new graph does not define yet. A superclass that is itself
     * requested is extended as a requested class.
     */
    private ExtensionPlan plan(
            String workspaceName,
            List<String> classUUIDs,
            GraphIdentifier newGraphIdentifier,
            boolean withInheritance) {
        var stubsBySourceUUID = new LinkedHashMap<String, CIMClass>();
        var superClassStubsByUri = new LinkedHashMap<String, CIMClass>();
        var packageComments = new HashMap<String, String>();

        for (var classUUID : classUUIDs) {
            var located = locateClassUseCase.locate(workspaceName, classUUID);
            var sourceGraph = new GraphIdentifier(workspaceName, located.schemaName());
            try (var transaction =
                    databasePort.beginTransaction(sourceGraph.workspaceName(), ReadWrite.READ)) {
                var graph = transaction.graph(sourceGraph.schemaName()).getRdfGraph();
                var stub =
                        fetchStubbedClassCopy(graph, sourceGraph, located.classUUID().toString());
                stubsBySourceUUID.put(classUUID, stub);
                rememberPackageComment(graph, stub, packageComments);
                if (withInheritance) {
                    for (var superClass : fetchStubbedSuperClasses(graph, located.classUUID())) {
                        superClassStubsByUri.putIfAbsent(
                                superClass.getUri().toString(), superClass);
                    }
                }
            }
        }

        var requestedUris =
                stubsBySourceUUID.values().stream()
                        .map(stub -> stub.getUri().toString())
                        .collect(Collectors.toSet());
        try (var transaction =
                databasePort.beginTransaction(newGraphIdentifier.workspaceName(), ReadWrite.READ)) {
            var newGraph = transaction.graph(newGraphIdentifier.schemaName()).getRdfGraph();
            var newSuperClassStubs =
                    superClassStubsByUri.values().stream()
                            .filter(stub -> !requestedUris.contains(stub.getUri().toString()))
                            .filter(
                                    stub ->
                                            !CIMResourceUtils.containsClass(
                                                    newGraph, stub.getUri()))
                            .toList();
            return new ExtensionPlan(stubsBySourceUUID, newSuperClassStubs, packageComments);
        }
    }

    private CIMClass fetchStubbedClassCopy(
            Graph graph, GraphIdentifier graphIdentifier, String classUUID) {
        var cimObjectFetcher =
                new CIMObjectFetcher(
                        graph,
                        graphIdentifier.schemaName(),
                        databasePort.getPrefixMapping(graphIdentifier.workspaceName()));

        var classCopy = cimObjectFetcher.fetchCIMClass(classUUID);
        if (classCopy == null) {
            throw new IllegalArgumentException(
                    "Class with UUID "
                            + classUUID
                            + " not found in graph "
                            + graphIdentifier.schemaName());
        }

        return asStub(classCopy);
    }

    /** Remembers the comment of the package a stub belongs to in its source graph. */
    private static void rememberPackageComment(
            Graph sourceGraph, CIMClass stub, Map<String, String> packageComments) {
        if (stub.getBelongsToCategory() == null) {
            return;
        }
        var packageUri = stub.getBelongsToCategory().getUri().toString();
        var comment =
                ModelFactory.createModelForGraph(sourceGraph)
                        .getResource(packageUri)
                        .getProperty(RDFS.comment);
        if (comment != null) {
            packageComments.put(packageUri, comment.getString());
        }
    }

    /** Turns a copy of a class into an abstract stub with a uuid of its own. */
    private static CIMClass asStub(CIMClass classCopy) {
        classCopy.setUuid(UUID.randomUUID());
        classCopy.setStereotypes(CIMStereotypes.withoutConcrete(classCopy.getStereotypes()));
        return classCopy;
    }

    private List<CIMClass> fetchStubbedSuperClasses(Graph graph, UUID classUUID) {
        var model = ModelFactory.createModelForGraph(graph);
        var relationFinder = new CIMClassRelationFinder(model);

        return relationFinder.findSuperClasses(classUUID).stream()
                .filter(Objects::nonNull)
                .map(ClassExtensionService::asStub)
                .toList();
    }

    /**
     * Inserts the stubs that the new graph does not define yet, each with its package. Missing
     * packages are created; an external package becomes a real one.
     *
     * @return the uris of the classes that were inserted
     */
    private Set<String> insertStubs(
            GraphIdentifier newGraphIdentifier,
            Graph newGraph,
            List<CIMClass> stubs,
            Map<String, String> packageComments) {
        var insertedUris = new LinkedHashSet<String>();
        for (var stub : stubs) {
            if (CIMResourceUtils.containsClass(newGraph, stub.getUri())) {
                continue;
            }
            if (stub.getBelongsToCategory() != null) {
                var packageUri = stub.getBelongsToCategory().getUri();
                providePackage(
                        newGraphIdentifier,
                        newGraph,
                        packageUri,
                        packageComments.get(packageUri.toString()));
            }
            CIMUpdates.insertClass(newGraph, newGraph.getPrefixMapping(), stub);
            insertedUris.add(stub.getUri().toString());
        }
        return insertedUris;
    }

    private static String describeAddition(
            List<CIMClass> stubs, Set<String> insertedUris, GraphIdentifier newGraphIdentifier) {
        var labels =
                stubs.stream()
                        .filter(stub -> insertedUris.contains(stub.getUri().toString()))
                        .map(stub -> ChangeDescriptions.name(stub.getLabel()))
                        .filter(label -> !label.isEmpty())
                        .distinct()
                        .toList();
        var added =
                labels.isEmpty()
                        ? "%d classes".formatted(insertedUris.size())
                        : String.join(", ", labels);
        return ChangeDescriptions.actionOn(
                "Added " + added + " to", "schema", newGraphIdentifier.schemaName());
    }

    /** Creates the package in the new graph unless it is defined there already. */
    private void providePackage(
            GraphIdentifier newGraphIdentifier, Graph newGraph, URI packageUri, String comment) {
        if (CIMResourceUtils.containsPackage(newGraph, packageUri)) {
            return;
        }
        addPackageUseCase.addPackage(
                newGraphIdentifier,
                PackageDTO.builder()
                        .prefix(packageUri.getPrefix())
                        .label(packageUri.getSuffix())
                        .comment(comment)
                        .build());
    }

    private static UUID uuidOf(ICIMResource resource) {
        return resource == null ? null : resource.getUuid();
    }

    /**
     * The stubs of an extension: the requested classes by the uuid they were requested with, the
     * superclass stubs the new graph does not define yet, and the comments of the source packages
     * by package IRI.
     */
    private record ExtensionPlan(
            Map<String, CIMClass> stubsBySourceUUID,
            List<CIMClass> newSuperClassStubs,
            Map<String, String> packageComments) {}
}
