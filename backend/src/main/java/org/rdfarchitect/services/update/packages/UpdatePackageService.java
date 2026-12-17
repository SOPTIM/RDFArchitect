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

package org.rdfarchitect.services.update.packages;

import static org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder.Mode.REQUIRED;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemorySparqlExecutor;
import org.rdfarchitect.exception.database.DataAccessException;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.CIMObjectFactory;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.queries.select.CIMBaseQueryBuilder;
import org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.services.ChangeDescriptions;
import org.rdfarchitect.services.dl.update.packagelayout.CreatePackageLayoutDataUseCase;
import org.rdfarchitect.services.dl.update.packagelayout.DeletePackageLayoutDataUseCase;
import org.rdfarchitect.services.dl.update.packagelayout.ReplaceDiagramUseCase;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UpdatePackageService
        implements AddPackageUseCase,
                ReplacePackageUseCase,
                DeletePackageUseCase,
                GetPackageUseCase {

    private final DatabasePort databasePort;
    private final PackageMapper packageMapper;

    private final CreatePackageLayoutDataUseCase createPackageLayoutData;
    private final ReplaceDiagramUseCase replaceDiagramUseCase;
    private final DeletePackageLayoutDataUseCase deletePackageLayoutDataUseCase;

    @Override
    public UUID addPackage(GraphIdentifier graphIdentifier, PackageDTO packageDTO) {
        UUID newPackageUUID;
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            var newPackage = packageMapper.toCIMObject(packageDTO);
            assertNoClassWithSameIri(graph, newPackage);
            // Keeps the uuid of an external package, so links to it and its diagram stay valid.
            var externalPackageUUID = findExternalPackageUuid(graph, newPackage);
            newPackageUUID = externalPackageUUID.orElseGet(UUID::randomUUID);
            packageDTO.setUuid(newPackageUUID);
            newPackage.setUuid(newPackageUUID);
            CIMUpdates.insertPackage(
                    graph,
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    newPackage);
            if (externalPackageUUID.isPresent()) {
                replaceDiagramUseCase.replaceDiagram(
                        graphIdentifier, newPackageUUID, packageDTO.getLabel());
            } else {
                createPackageLayoutData.createPackageLayoutData(
                        graphIdentifier, packageDTO, newPackageUUID);
            }
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Added", "package", ChangeDescriptions.name(packageDTO.getLabel())));
        }

        return newPackageUUID;
    }

    @Override
    public void replacePackage(GraphIdentifier graphIdentifier, PackageDTO packageDTO) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            var newPackage = packageMapper.toCIMObject(packageDTO);
            assertNoClassWithSameIri(graph, newPackage);
            CIMUpdates.replacePackage(
                    graph,
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    newPackage);
            replaceDiagramUseCase.replaceDiagram(
                    graphIdentifier, packageDTO.getUuid(), packageDTO.getLabel());
            transaction.commit("Updated package \"%s\"".formatted(packageDTO.getLabel()));
        }
    }

    @Override
    public void deletePackage(GraphIdentifier graphIdentifier, UUID packageUUID) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            // Read before deleting: afterwards there is no label left to name the change with.
            var packageLabel = packageLabel(ctx.getRdfGraph(), packageUUID);
            CIMUpdates.deletePackage(
                    ctx.getRdfGraph(),
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    packageUUID);
            deletePackageLayoutDataUseCase.deletePackageLayoutData(graphIdentifier, packageUUID);
            transaction.commit(
                    packageLabel.isEmpty()
                            ? "Deleted a package"
                            : "Deleted package \"%s\"".formatted(packageLabel));
        }
    }

    /**
     * The name a package carries in the schema, or {@code ""} where it has none. An unnamed package
     * is still deletable, so this answers rather than throwing the way the lookups it wraps do.
     */
    private static String packageLabel(Graph schema, UUID packageUUID) {
        try {
            return ChangeDescriptions.name(
                    CIMResourceUtils.findLabelForResource(
                            CIMResourceUtils.findResourceForUuid(schema, packageUUID)));
        } catch (IllegalStateException _) {
            return "";
        }
    }

    /** Returns the uuid of the IRI if classes reference it as a package that is not defined. */
    private static Optional<UUID> findExternalPackageUuid(Graph graph, CIMPackage newPackage) {
        var uri = newPackage.getUri().toNode();
        if (!graph.contains(uri, RDFA.uuid.asNode(), Node.ANY)
                || !graph.contains(Node.ANY, CIMS.belongsToCategory.asNode(), uri)) {
            return Optional.empty();
        }
        var resource = ModelFactory.createModelForGraph(graph).wrapAsResource(uri);
        if (!CIMResourceUtils.isExternalResource(resource)) {
            return Optional.empty();
        }
        return Optional.of(CIMResourceUtils.findUuidForResource(resource));
    }

    private void assertNoClassWithSameIri(Graph graph, CIMPackage newPackage) {
        if (CIMResourceUtils.containsClass(graph, newPackage.getUri())) {
            throw new ResourceConflictException(
                    "Cannot save package "
                            + newPackage.getUri()
                            + " because a class with the same IRI already exists.");
        }
    }

    @Override
    public PackageDTO getPackage(GraphIdentifier graphIdentifier, UUID packageUUID) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .setDistinct()
                        .addPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()))
                        .setGraph(graphIdentifier.schemaName())
                        .setType(CIMS.classCategory)
                        .addWhereThis(RDFA.uuid, packageUUID.toString())
                        .build();

        var query =
                new CIMQueryBuilder(baseQuery)
                        .appendUUIDQuery(REQUIRED)
                        .appendLabelQuery(REQUIRED)
                        .build();
        var resultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, query, graphIdentifier.schemaName());

        if (!resultSet.hasNext()) {
            throw new DataAccessException("Package not found: " + packageUUID);
        }

        var cimPackage = CIMObjectFactory.createCIMPackage(resultSet.nextSolution());
        return packageMapper.toDTO(cimPackage);
    }
}
