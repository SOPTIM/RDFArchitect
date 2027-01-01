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

package org.rdfarchitect.shacl.property.shapebuilder;

import lombok.Setter;
import lombok.experimental.Accessors;

import org.apache.jena.datatypes.RDFDatatype;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.riot.system.PrefixEntry;
import org.apache.jena.shacl.vocabulary.SHACL;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;

import java.util.Collection;

@Setter
@Accessors(chain = true)
public class DatatypePropertyShapeBuilder {

    private static final String DESCRIPTION_TEXT =
            "This constraint validates the datatype of the property (attribute).";
    private static final String DESCRIPTION_TEXT_UNCHECKED =
            "This shape declares the property (attribute). Its datatype is unknown and not validated.";
    private static final String MESSAGE_TEXT_PRIMITIVE =
            "The datatype is not literal or it violates the xsd datatype.";
    private static final String MESSAGE_TEXT_URI =
            "The value is neither an IRI (Internationalized Resource Identifier) nor a literal of the datatype xsd:anyURI.";
    private static final String MESSAGE_TEXT_ENUMERATION =
            "The datatype is not an IRI (Internationalized Resource Identifier) or its enumerated value is not part of the profile.";
    private static final String MESSAGE_TEXT_COMPOUND =
            "Blank node (compound datatype) violation. Either it is not a blank node (nested structure, compound datatype) or it is not the right class.";
    private static final String MESSAGE_TEXT_LITERAL_OR_COMPOUND =
            "The value is neither a literal of the required datatype nor a blank node (nested structure, compound datatype) of the right class.";

    private static final Literal DESCRIPTION = ResourceFactory.createPlainLiteral(DESCRIPTION_TEXT);
    private static final Literal DESCRIPTION_UNCHECKED =
            ResourceFactory.createPlainLiteral(DESCRIPTION_TEXT_UNCHECKED);
    private static final Literal MESSAGE_PRIMITIVE =
            ResourceFactory.createPlainLiteral(MESSAGE_TEXT_PRIMITIVE);
    private static final Literal MESSAGE_URI = ResourceFactory.createPlainLiteral(MESSAGE_TEXT_URI);
    private static final Literal MESSAGE_ENUMERATION =
            ResourceFactory.createPlainLiteral(MESSAGE_TEXT_ENUMERATION);
    private static final Literal MESSAGE_COMPOUND =
            ResourceFactory.createPlainLiteral(MESSAGE_TEXT_COMPOUND);
    private static final Literal MESSAGE_LITERAL_OR_COMPOUND =
            ResourceFactory.createPlainLiteral(MESSAGE_TEXT_LITERAL_OR_COMPOUND);

    // Set by user
    private PrefixEntry prefixEntry;
    private String attributeUri;
    private double order;
    private String propertyGroupUri;
    private RDFDatatype primitiveDatatype;
    private Collection<String> datatypeUris;
    private String compoundClassUri;

    // Internal state
    private final Model shaclModel;

    public DatatypePropertyShapeBuilder(Model resultModel) {
        this.shaclModel = resultModel;
    }

    public Resource build() {
        var attributeLabel = new URI(attributeUri).getSuffix();
        var propertyShapeName = shaclModel.createLiteral(attributeLabel + "-datatype");
        var shapeUri = prefixEntry.getUri() + propertyShapeName.getString();
        var propertyShape = shaclModel.createResource(shapeUri);

        var validatesDatatype =
                primitiveDatatype != null || datatypeUris != null || compoundClassUri != null;

        propertyShape.addProperty(RDF.type, shaclModel.asRDFNode(SHACL.PropertyShape));
        propertyShape.addProperty(
                asProperty(SHACL.description),
                validatesDatatype ? DESCRIPTION : DESCRIPTION_UNCHECKED);
        propertyShape.addProperty(
                asProperty(SHACL.group), shaclModel.createResource(propertyGroupUri));
        propertyShape.addProperty(asProperty(SHACL.name), propertyShapeName);
        propertyShape.addLiteral(
                asProperty(SHACL.order),
                shaclModel.createTypedLiteral(order, XSDDatatype.XSDdecimal));
        propertyShape.addProperty(asProperty(SHACL.path), shaclModel.createResource(attributeUri));
        propertyShape.addProperty(
                asProperty(SHACL.severity), shaclModel.asRDFNode(SHACL.Violation));

        if (XSDDatatype.XSDanyURI.equals(primitiveDatatype)) {
            // ENTSO-E profiles use both forms, and the schema does not tell which one applies.
            var iriShape =
                    shaclModel
                            .createResource()
                            .addProperty(
                                    asProperty(SHACL.nodeKind), shaclModel.asRDFNode(SHACL.IRI));
            var literalShape = addLiteralConstraints(shaclModel.createResource());
            propertyShape.addProperty(
                    asProperty(SHACL.or), shaclModel.createList(iriShape, literalShape));
            propertyShape.addProperty(asProperty(SHACL.message), MESSAGE_URI);
        } else if (primitiveDatatype != null && compoundClassUri != null) {
            propertyShape.addProperty(
                    asProperty(SHACL.or),
                    shaclModel.createList(
                            addLiteralConstraints(shaclModel.createResource()),
                            addCompoundConstraints(shaclModel.createResource())));
            propertyShape.addProperty(asProperty(SHACL.message), MESSAGE_LITERAL_OR_COMPOUND);
        } else if (primitiveDatatype != null) {
            addLiteralConstraints(propertyShape);
            propertyShape.addProperty(asProperty(SHACL.message), MESSAGE_PRIMITIVE);
        } else if (datatypeUris != null) {
            var datatypes = datatypeUris.stream().map(shaclModel::createResource).iterator();
            propertyShape.addProperty(asProperty(SHACL.in), shaclModel.createList(datatypes));
            propertyShape.addProperty(asProperty(SHACL.message), MESSAGE_ENUMERATION);
            propertyShape.addProperty(asProperty(SHACL.nodeKind), shaclModel.asRDFNode(SHACL.IRI));
        } else if (compoundClassUri != null) {
            addCompoundConstraints(propertyShape);
            propertyShape.addProperty(asProperty(SHACL.message), MESSAGE_COMPOUND);
        }

        return propertyShape;
    }

    private Resource addLiteralConstraints(Resource shape) {
        return shape.addProperty(
                        asProperty(SHACL.datatype),
                        shaclModel.createResource(primitiveDatatype.getURI()))
                .addProperty(asProperty(SHACL.nodeKind), shaclModel.asRDFNode(SHACL.Literal));
    }

    private Resource addCompoundConstraints(Resource shape) {
        return shape.addProperty(
                        asProperty(SHACL.class_), shaclModel.createResource(compoundClassUri))
                .addProperty(asProperty(SHACL.nodeKind), shaclModel.asRDFNode(SHACL.BlankNode));
    }

    private Property asProperty(Node predicate) {
        return shaclModel.createProperty(predicate.getURI());
    }
}
