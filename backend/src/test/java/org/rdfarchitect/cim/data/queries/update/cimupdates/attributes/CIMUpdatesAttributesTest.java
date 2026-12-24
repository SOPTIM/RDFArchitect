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

package org.rdfarchitect.cim.data.queries.update.cimupdates.attributes;

import static org.assertj.core.api.Assertions.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.cim.data.queries.update.cimupdates.CIMUpdatesTestBase;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.CIMAttribute;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSIsDefault;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSIsFixed;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSMultiplicity;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSDomain;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSDataType;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSPrimitiveDataType;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;

import java.util.List;
import java.util.UUID;

class CIMUpdatesAttributesTest extends CIMUpdatesTestBase {

    private static final String ATTRIBUTE_FILE_PATH = "attributes/attribute.ttl";
    private static final String ATTRIBUTE_OPTIONAL_FILE_PATH = "attributes/attribute_optional.ttl";
    private static final String MULTIPLE_ATTRIBUTES_FILE_PATH =
            "attributes/multiple_attributes.ttl";
    private static final String MULTIPLE_CLASSES_FILE_PATH = "attributes/multiple_classes.ttl";

    private CIMAttribute attributeRequired;

    /** New attribute but with all optionals, meaning comment, isFixed and isDefault */
    private CIMAttribute attributeOptional;

    /**
     * New attribute with only requireds like newAttributeRequired, but with a primitive datatype
     * instead of an unknown one.
     */
    private CIMAttribute attributePrimitive;

    private CIMAttribute attributeMultipleStereotypes;

    @BeforeEach
    void setUpAttributeEnvironment() {
        CIMAttribute baseAttribute =
                CIMAttribute.builder()
                        .uuid(MY_UUID)
                        .uri(new URI(ATTRIBUTE_URI))
                        .label(new RDFSLabel(ATTRIBUTE_LABEL, "en"))
                        .domain(
                                new RDFSDomain(
                                        new URI(CLASS_URI), new RDFSLabel(CLASS_LABEL, "en")))
                        .multiplicity(new CIMSMultiplicity(MULTIPLICITY_URI))
                        .stereotypes(List.of(new CIMSStereotype(CIMStereotypes.attribute.getURI())))
                        .dataType(
                                new CIMSDataType(
                                        new URI(CLASS_URI),
                                        new RDFSLabel(CLASS_LABEL, "en"),
                                        CIMSDataType.Type.UNKNOWN))
                        .build();
        attributeRequired = baseAttribute.toBuilder().build();
        attributeOptional =
                baseAttribute.toBuilder()
                        .comment(new RDFSComment(COMMENT, new URI(COMMENT_FORMAT)))
                        .fixedValue(new CIMSIsFixed(IS_FIXED_VALUE))
                        .defaultValue(new CIMSIsDefault(IS_DEFAULT_VALUE))
                        .build();
        attributePrimitive =
                baseAttribute.toBuilder()
                        .dataType(
                                new CIMSPrimitiveDataType(
                                        new URI(CLASS_URI), new RDFSLabel(CLASS_LABEL, "en")))
                        .build();
        attributeMultipleStereotypes =
                baseAttribute.toBuilder()
                        .stereotypes(
                                List.of(
                                        new CIMSStereotype(CIMStereotypes.attribute.getURI()),
                                        new CIMSStereotype("http://example.org#custom")))
                        .build();
    }

    @Nested
    class replaceAttribute {

        @Test
        @DisplayName("Replaces existing attribute with attribute with new label")
        void replaceAttribute_attributeExistsRequired_replacesAttributeRequired() {
            // Arrange
            addGraphFromFile(ATTRIBUTE_FILE_PATH);

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeRequired,
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.range.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Replaces existing attribute with comment, fixed and default value with attribute with new label")
        void replaceAttribute_attributeExistsOptional_replacesAttributeOptional() {
            // Arrange
            addGraphFromFile(ATTRIBUTE_OPTIONAL_FILE_PATH);

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeOptional,
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.range.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.isFixed.asNode(),
                                                NodeFactory.createLiteralString(IS_FIXED_VALUE)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.isDefault.asNode(),
                                                NodeFactory.createLiteralString(IS_DEFAULT_VALUE)))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Throws exception if necessary arguments for the new attribute have not been provided")
        void replaceAttribute_invalidNewAttribute_throwsException() {
            // Arrange
            CIMAttribute newAttribute =
                    CIMAttribute.builder().label(new RDFSLabel("invalid", "en")).build();

            // Act + Assert
            assertThrows(
                    Exception.class,
                    () ->
                            executeWriteTransaction(
                                    g ->
                                            CIMUpdates.replaceAttribute(
                                                    g,
                                                    databasePort.getPrefixMapping(DATASET_NAME),
                                                    uuidOf(g, CLASS_URI),
                                                    newAttribute,
                                                    false)));
        }

        @Test
        @DisplayName(
                "Replaces existing attribute with comment, fixed and default value with attribute with new label")
        void replaceAttribute_attributeExistsPrimitive_replacesAttributePrimitive() {
            // Arrange
            addGraphFromFile(ATTRIBUTE_FILE_PATH);

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributePrimitive,
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.datatype.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Replaces existing attribute without optionals with attribute with new label and optionals")
        void replaceAttribute_attributeExistsRequired_replacesAttributeWithOptional() {
            // Arrange
            addGraphFromFile(ATTRIBUTE_FILE_PATH);

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeOptional,
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.range.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.isFixed.asNode(),
                                                NodeFactory.createLiteralString(IS_FIXED_VALUE)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.isDefault.asNode(),
                                                NodeFactory.createLiteralString(IS_DEFAULT_VALUE)))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Inserts blank-node fixed value exactly once even when the graph has many triples")
        void replaceAttribute_blankNodeFixedValue_insertsExactlyOneWrapper() {
            // Arrange
            addGraphFromFile(MULTIPLE_ATTRIBUTES_FILE_PATH);
            var attributeWithBlankNodeValue =
                    attributeRequired.toBuilder()
                            .fixedValue(new CIMSIsFixed(IS_FIXED_VALUE, null, true))
                            .build();

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeWithBlankNodeValue,
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                var isFixedTriples =
                        ctx.getRdfGraph()
                                .find(
                                        NodeFactory.createURI(ATTRIBUTE_URI),
                                        CIMS.isFixed.asNode(),
                                        Node.ANY)
                                .toList();
                assertThat(isFixedTriples).hasSize(1);
                var blankNode = isFixedTriples.getFirst().getObject();
                assertThat(blankNode.isBlank()).isTrue();
                var literalTriples =
                        ctx.getRdfGraph().find(blankNode, RDFS.Literal.asNode(), Node.ANY).toList();
                assertThat(literalTriples).hasSize(1);
                assertThat(literalTriples.getFirst().getObject().getLiteralLexicalForm())
                        .isEqualTo(IS_FIXED_VALUE);
            }
        }

        @Test
        void replaceAttribute_multipleStereotypes_insertsAllStereotypeTriples() {
            addGraphFromFile(ATTRIBUTE_FILE_PATH);

            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeMultipleStereotypes,
                                    false));

            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                NodeFactory.createURI("http://example.org#custom")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .find(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                Node.ANY)
                                        .toList())
                        .hasSize(2);
            }
        }

        @Test
        void replaceAttribute_fromMultipleToSingleStereotype_removesObsoleteStereotypeTriples() {
            addGraphFromFile(ATTRIBUTE_FILE_PATH);
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeMultipleStereotypes,
                                    false));

            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttribute(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    uuidOf(g, CLASS_URI),
                                    attributeRequired,
                                    false));

            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                NodeFactory.createURI("http://example.org#custom")))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
            }
        }
    }

    @Nested
    class replacesAttribute {

        @Test
        @DisplayName("Replaces two attributes with two new attributes with different labels")
        void replacesAttributes_attributesExist_replacesAttributesWithDifferentLabels() {
            // Arrange
            addGraphFromFile(MULTIPLE_ATTRIBUTES_FILE_PATH);
            CIMAttribute newAttributeOne =
                    attributeRequired.toBuilder()
                            .uri(new URI(ATTRIBUTE_URI))
                            .label(new RDFSLabel(ATTRIBUTE_LABEL, "en"))
                            .build();

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttributes(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    MY_UUID,
                                    List.of(newAttributeOne),
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "A"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "B"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.range.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Replaces only the attributes of one class but does not change the other class")
        void
                replacesAttributes_multipleClassesWithAttributesExist_replacesOnlyAttributesOfProvidedClassUUID() {
            // Arrange
            addGraphFromFile(MULTIPLE_CLASSES_FILE_PATH);

            CIMAttribute newAttributeOne =
                    attributeRequired.toBuilder()
                            .uri(new URI(ATTRIBUTE_URI))
                            .label(new RDFSLabel(ATTRIBUTE_LABEL, "en"))
                            .build();

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttributes(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    MY_UUID,
                                    List.of(newAttributeOne),
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "A"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "B"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        OTHER_ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(OTHER_CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_ATTRIBUTE_URI),
                                                RDFS.range.asNode(),
                                                NodeFactory.createURI(OTHER_CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDF.type.asNode(),
                                                RDF.Property.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ATTRIBUTE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.domain.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                RDFS.range.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.attribute.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ATTRIBUTE_URI),
                                                CIMS.multiplicity.asNode(),
                                                new CIMSMultiplicity(MULTIPLICITY_URI)
                                                        .getUri()
                                                        .toNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName("Deletes attributes of class if no new attributes have been provided")
        void replacesAttributes_attributesExist_deletesAttributes() {
            // Arrange
            addGraphFromFile(MULTIPLE_ATTRIBUTES_FILE_PATH);

            // Act
            executeWriteTransaction(
                    g ->
                            CIMUpdates.replaceAttributes(
                                    g,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    MY_UUID,
                                    List.of(),
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "A"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "B"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
            }
        }

        @Test
        void replacesAttributes_classDoesNotExist_throws() {
            var unknownClass = UUID.randomUUID();

            assertThatThrownBy(
                            () ->
                                    executeWriteTransaction(
                                            g ->
                                                    CIMUpdates.replaceAttributes(
                                                            g,
                                                            databasePort.getPrefixMapping(
                                                                    DATASET_NAME),
                                                            unknownClass,
                                                            List.of(),
                                                            false)))
                    .isInstanceOf(ResourceConflictException.class);
        }
    }

    @Nested
    class deleteAttributesOfType {

        @Test
        @DisplayName("Deletes all attributes with the provided class URI")
        void deleteAttributesOfType_attributesExist_deletesAttributes() {
            // Arrange
            addGraphFromFile(MULTIPLE_ATTRIBUTES_FILE_PATH);

            // Act
            executeUpdateOnTestGraph(
                    CIMUpdates.deleteAttributesOfType(
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    GRAPH_URI,
                                    MY_UUID.toString())
                            .build());

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "A"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ATTRIBUTE_URI + "B"),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
            }
        }
    }
}
