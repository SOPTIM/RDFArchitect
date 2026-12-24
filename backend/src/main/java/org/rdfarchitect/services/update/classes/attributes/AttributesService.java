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

package org.rdfarchitect.services.update.classes.attributes;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.api.dto.attributes.AttributeDTO;
import org.rdfarchitect.api.dto.attributes.AttributeMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.services.ChangeDescriptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class AttributesService implements CreateAttributeUseCase, UpdateAttributesUseCase {

    private final DatabasePort databasePort;
    private final AttributeMapper attributeMapper;
    private final boolean newValuesAsBlankNode;

    public AttributesService(
            DatabasePort databasePort,
            AttributeMapper attributeMapper,
            @Value("${attributes.newValuesBlankNode:false}") boolean newValuesAsBlankNode) {
        this.databasePort = databasePort;
        this.attributeMapper = attributeMapper;
        this.newValuesAsBlankNode = newValuesAsBlankNode;
    }

    @Override
    public UUID createAttribute(
            GraphIdentifier graphIdentifier, UUID classUUID, AttributeDTO attributeDTO) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            var classResource = CIMResourceUtils.findResourceForUuid(graph, classUUID);
            attributeDTO.setDomain(classResource.getURI());
            var cimAttribute = attributeMapper.toCIMObject(attributeDTO);
            if (cimAttribute.getUuid() == null) {
                cimAttribute.setUuid(UUID.randomUUID());
            }
            assertAttributeUriIsFree(graph, cimAttribute.getUri().toNode());
            CIMUpdates.replaceAttribute(
                    graph,
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID,
                    cimAttribute,
                    newValuesAsBlankNode);
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Created", "attribute", attributeName(classResource, attributeDTO)));
            return cimAttribute.getUuid();
        }
    }

    @Override
    public UUID replaceAttribute(
            GraphIdentifier graphIdentifier, UUID classUUID, AttributeDTO attributeDTO) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            CIMUpdates.replaceAttribute(
                    graph,
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID,
                    attributeMapper.toCIMObject(attributeDTO),
                    newValuesAsBlankNode);
            var classResource = CIMResourceUtils.findResourceForUuid(graph, classUUID);
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Replaced", "attribute", attributeName(classResource, attributeDTO)));
        }
        return attributeDTO.getUuid();
    }

    @Override
    public void replaceAllAttributes(
            GraphIdentifier graphIdentifier, UUID classUUID, List<AttributeDTO> attributeList) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var graph = ctx.getRdfGraph();
            CIMUpdates.replaceAttributes(
                    graph,
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID,
                    attributeMapper.toCIMObjectList(attributeList),
                    newValuesAsBlankNode);
            var classResource = CIMResourceUtils.findResourceForUuid(graph, classUUID);
            var classLabel = CIMResourceUtils.findLabelForResource(classResource);
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            "Replaced all attributes of",
                            "class",
                            ChangeDescriptions.name(classLabel)));
        }
    }

    /** {@code Class.attribute}, or {@code ""} when the attribute itself has no name to show. */
    private static String attributeName(Resource classResource, AttributeDTO attributeDTO) {
        var attribute = ChangeDescriptions.name(attributeDTO.getLabel());
        var owner = ChangeDescriptions.name(CIMResourceUtils.findLabelForResource(classResource));
        if (attribute.isEmpty() || owner.isEmpty()) {
            return attribute;
        }
        return owner + "." + attribute;
    }

    /**
     * Guards against creating an attribute whose IRI is already taken by another property. An
     * attribute's IRI is derived from its class and label ({@code <classIRI>.<label>}), so a second
     * attribute with the same label on the same class would reuse that IRI. Without this guard the
     * INSERT would stack a fresh {@code rdfa:uuid} (and any other diverging value) onto the
     * existing property node, turning it into an ambiguous resource that the class editor then
     * renders once per value combination.
     */
    private void assertAttributeUriIsFree(Graph graph, Node attributeUri) {
        if (graph.contains(attributeUri, RDF.type.asNode(), RDF.Property.asNode())) {
            throw new ResourceConflictException(
                    "Cannot create attribute "
                            + attributeUri.getURI()
                            + " because a property with the same IRI already exists.");
        }
    }
}
