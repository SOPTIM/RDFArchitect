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

package org.rdfarchitect.models.cim.queries.update;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.GraphMemFactory;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.apache.jena.vocabulary.XSD;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.models.cim.data.dto.CIMAttribute;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSIsDefault;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSIsFixed;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSDataType;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;

import java.util.UUID;

class AttributeFixedDefaultResolverTest {

    private static final UUID ATTRIBUTE_UUID =
            UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String ATTRIBUTE_URI = "http://example.com#TestAttribute";

    @Test
    @DisplayName("does nothing when attribute has no fixed/default value")
    void resolve_noFixedOrDefault_doesNothing() {
        var attribute = baseAttribute().build();

        resolveInTxn(emptyGraph(), attribute, false);

        assertThat(attribute.getFixedValue()).isNull();
        assertThat(attribute.getDefaultValue()).isNull();
    }

    @Test
    @DisplayName(
            "with newValuesAsBlankNode=false and no existing graph match, blankNode stays false")
    void resolve_newValueWithLiteralDefault_blankNodeStaysFalse() {
        var attribute =
                baseAttribute()
                        .fixedValue(new CIMSIsFixed("fixed"))
                        .defaultValue(new CIMSIsDefault("default"))
                        .build();

        resolveInTxn(emptyGraph(), attribute, false);

        assertThat(attribute.getFixedValue().isBlankNode()).isFalse();
        assertThat(attribute.getDefaultValue().isBlankNode()).isFalse();
        assertThat(attribute.getFixedValue().getDataType())
                .isEqualTo(new URI(XSD.xstring.getURI()));
        assertThat(attribute.getDefaultValue().getDataType())
                .isEqualTo(new URI(XSD.xstring.getURI()));
    }

    @Test
    @DisplayName(
            "a value on a primitive named differently from its XSD datatype gets that datatype")
    void resolve_valueOnMonthDay_typesValueAsGMonthDay() {
        var attribute =
                baseAttribute()
                        .dataType(primitive("http://iec.ch/TC57/CIM100#MonthDay", "MonthDay"))
                        .fixedValue(new CIMSIsFixed("--12-24"))
                        .build();

        resolveInTxn(emptyGraph(), attribute, false);

        assertThat(attribute.getFixedValue().getDataType())
                .isEqualTo(new URI(XSD.gMonthDay.getURI()));
    }

    @Test
    @DisplayName("a value on a language-tagged primitive is an xsd:string, having no language tag")
    void resolve_valueOnLangString_typesValueAsXsdString() {
        var attribute =
                baseAttribute()
                        .dataType(primitive(RDF.getURI() + "LangString", "LangString"))
                        .fixedValue(new CIMSIsFixed("fixed"))
                        .build();

        resolveInTxn(emptyGraph(), attribute, false);

        assertThat(attribute.getFixedValue().getDataType())
                .isEqualTo(new URI(XSD.xstring.getURI()));
    }

    @Test
    @DisplayName("with newValuesAsBlankNode=true and no existing graph match, blankNode is true")
    void resolve_newValueWithBlankNodeDefault_blankNodeBecomesTrue() {
        var attribute =
                baseAttribute()
                        .fixedValue(new CIMSIsFixed("fixed"))
                        .defaultValue(new CIMSIsDefault("default"))
                        .build();

        resolveInTxn(emptyGraph(), attribute, true);

        assertThat(attribute.getFixedValue().isBlankNode()).isTrue();
        assertThat(attribute.getDefaultValue().isBlankNode()).isTrue();
    }

    @Test
    @DisplayName("existing blank-node fixed value preserves blankNode=true regardless of config")
    void resolve_existingBlankNode_preservesBlankNodeTrue() {
        var attribute = baseAttribute().fixedValue(new CIMSIsFixed("new")).build();

        resolveInTxn(graphWithBlankNodeFixedValue(), attribute, false);

        assertThat(attribute.getFixedValue().isBlankNode()).isTrue();
    }

    @Test
    @DisplayName("existing literal fixed value preserves blankNode=false regardless of config")
    void resolve_existingLiteral_preservesBlankNodeFalse() {
        var attribute = baseAttribute().fixedValue(new CIMSIsFixed("new")).build();

        resolveInTxn(graphWithLiteralFixedValue(), attribute, true);

        assertThat(attribute.getFixedValue().isBlankNode()).isFalse();
    }

    private static void resolveInTxn(
            Graph graph, CIMAttribute attribute, boolean newValuesAsBlankNode) {
        AttributeFixedDefaultResolver.resolve(graph, attribute, newValuesAsBlankNode);
    }

    private static CIMAttribute.CIMAttributeBuilder baseAttribute() {
        return CIMAttribute.builder()
                .uuid(ATTRIBUTE_UUID)
                .uri(new URI(ATTRIBUTE_URI))
                .label(new RDFSLabel("test", "en"));
    }

    private static CIMSDataType primitive(String uri, String label) {
        return new CIMSDataType(new URI(uri), new RDFSLabel(label), CIMSDataType.Type.PRIMITIVE);
    }

    private static Graph emptyGraph() {
        return GraphMemFactory.createDefaultGraph();
    }

    private static Graph graphWithBlankNodeFixedValue() {
        var base = GraphMemFactory.createDefaultGraph();
        var model = ModelFactory.createModelForGraph(base);
        var attribute = model.createResource(ATTRIBUTE_URI);
        attribute.addProperty(RDF.type, RDF.Property);
        attribute.addProperty(RDFA.uuid, model.createLiteral(ATTRIBUTE_UUID.toString()));
        var blank = model.createResource();
        blank.addProperty(
                ResourceFactory.createProperty(RDFS.Literal.getURI()),
                ResourceFactory.createPlainLiteral("existing"));
        attribute.addProperty(CIMS.isFixed, blank);
        return base;
    }

    private static Graph graphWithLiteralFixedValue() {
        var base = GraphMemFactory.createDefaultGraph();
        var model = ModelFactory.createModelForGraph(base);
        var attribute = model.createResource(ATTRIBUTE_URI);
        attribute.addProperty(RDF.type, RDF.Property);
        attribute.addProperty(RDFA.uuid, model.createLiteral(ATTRIBUTE_UUID.toString()));
        attribute.addProperty(CIMS.isFixed, ResourceFactory.createPlainLiteral("existing"));
        return base;
    }
}
