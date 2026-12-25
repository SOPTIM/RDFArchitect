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

package org.rdfarchitect.models.cim.data.dto.facade;

import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.data.CIMObjectFactory;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

abstract class CIMResource implements ICIMResource {

    private final String schemaName;

    private final Model model;

    private final UUID uuid;

    protected CIMResource(String schemaName, Model model, UUID uuid) {
        this.schemaName = schemaName;
        this.model = model;
        this.uuid = uuid;
    }

    protected CIMResource(String schemaName, Model model, Resource resource) {
        this.schemaName = schemaName;
        this.model = model;
        var uuidObjects = this.model.listObjectsOfProperty(resource, RDFA.uuid).toList();
        if (uuidObjects.isEmpty()) {
            throw new IllegalStateException("No uuid found for resource");
        }
        if (uuidObjects.size() > 1) {
            throw new IllegalStateException("Multiple uuids found for single resource.");
        }
        var subject = uuidObjects.getFirst();
        if (!subject.isLiteral()) {
            throw new IllegalStateException("UUID for resource is not a literal.");
        }
        this.uuid = UUID.fromString(subject.asLiteral().getLexicalForm());
    }

    protected Model getModel() {
        return this.model;
    }

    @Override
    public UUID getUuid() {
        return uuid;
    }

    @Override
    public String getSchemaName() {
        return this.schemaName;
    }

    @Override
    public URI getUri() {
        return new URI(getJenaResource().getURI());
    }

    @Override
    public RDFSLabel getLabel() {
        var label = getLabelOrNull();
        if (label == null) {
            throw new IllegalStateException(
                    "No literal found for required property "
                            + RDFS.label
                            + " of resource with UUID "
                            + uuid
                            + ".");
        }
        return label;
    }

    /**
     * The label of this resource, or null when the model holds none. For the places a label is nice
     * to have rather than required, such as a diagram label that is simply left out when the
     * resource has none. Of several labels, {@link CIMObjectFactory#SHOWN_LABEL_FIRST} decides.
     *
     * @return the label of this resource, or null
     */
    @Override
    public RDFSLabel getLabelOrNull() {
        return getLiterals(RDFS.label)
                .map(literal -> new RDFSLabel(literal.getString(), literal.getLanguage()))
                .min(CIMObjectFactory.SHOWN_LABEL_FIRST)
                .orElse(null);
    }

    /**
     * The comment of this resource, or null when the model holds none. Of several comments, the
     * first in alphabetical order is returned.
     *
     * @return the comment of this resource, or null
     */
    @Override
    public RDFSComment getComment() {
        return getLiterals(RDFS.comment)
                .min(Comparator.comparing(Literal::getString))
                .map(
                        literal ->
                                new RDFSComment(
                                        literal.getString(),
                                        new URI(literal.getDatatype().getURI())))
                .orElse(null);
    }

    // helper

    protected Resource getJenaResource() {
        var subjectsWithUuid = model.listSubjectsWithProperty(RDFA.uuid, uuid.toString()).toList();
        if (subjectsWithUuid.isEmpty()) {
            throw new IllegalStateException("Resource with UUID " + uuid + " not found.");
        }
        if (subjectsWithUuid.size() > 1) {
            throw new IllegalStateException("Multiple uris found for " + uuid + ".");
        }
        var subject = subjectsWithUuid.getFirst();
        if (!subject.isURIResource()) {
            throw new IllegalStateException(
                    "Resource with UUID " + uuid + " is not an URI resource.");
        }
        return subject;
    }

    protected List<Resource> getJenaProperties(Property property) {
        var res = new ArrayList<Resource>();
        for (var prop : getJenaPropertyNodes(property)) {
            res.add(prop.asResource());
        }
        return res;
    }

    protected List<RDFNode> getJenaPropertyNodes(Property property) {
        var resource = getJenaResource();
        return model.listObjectsOfProperty(resource, property).toList();
    }

    private Stream<Literal> getLiterals(Property property) {
        return getJenaPropertyNodes(property).stream()
                .filter(RDFNode::isLiteral)
                .map(RDFNode::asLiteral);
    }

    protected RDFNode getUniqueJenaPropertyNode(Property property) {
        var nodes = getJenaPropertyNodes(property);
        if (nodes.isEmpty()) {
            return null;
        }
        if (nodes.size() > 1) {
            throw new IllegalStateException(
                    "Multiple "
                            + property
                            + " properties found for resource with UUID "
                            + uuid
                            + ".");
        }
        return nodes.getFirst();
    }

    /**
     * The single object of {@code property} on {@code resource}, or null if there is none or more
     * than one. Unlike {@link #getUniqueJenaPropertyNode(Property)} this never throws, so it can be
     * used to check upfront whether a getter would resolve.
     */
    protected RDFNode getUniqueObjectOrNull(Resource resource, Property property) {
        var statements = resource.listProperties(property).toList();
        return statements.size() == 1 ? statements.getFirst().getObject() : null;
    }

    protected List<CIMSStereotype> getStereotypeList() {
        var stereotypes = new ArrayList<CIMSStereotype>();
        for (var node : getJenaPropertyNodes(CIMS.stereotype)) {
            if (node.isLiteral()) {
                stereotypes.add(new CIMSStereotype(node.asLiteral().getLexicalForm()));
            } else if (node.isURIResource()) {
                stereotypes.add(new CIMSStereotype(node.asResource().getURI()));
            }
        }
        return stereotypes;
    }

    protected Resource getUniqueJenaProperty(Property property) {
        var properties = getJenaProperties(property);
        if (properties.isEmpty()) {
            return null;
        }
        if (properties.size() > 1) {
            throw new IllegalStateException(
                    "Multiple "
                            + property
                            + " properties found for resource with UUID "
                            + uuid
                            + ".");
        }
        return properties.getFirst();
    }

    protected Resource getRequiredUniqueJenaProperty(Property property) {
        var propertyResource = getUniqueJenaProperty(property);
        if (propertyResource == null) {
            throw new IllegalStateException(
                    "Required property "
                            + property
                            + " not found for resource with UUID "
                            + uuid
                            + ".");
        }
        return propertyResource;
    }
}
