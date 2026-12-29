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

package org.rdfarchitect.models.cim.relations.model.properties;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.StringReader;

class DerivedDomainUtilsTest {

    private static final String NS = "http://example.com/";

    private static final String CLASSES =
            """
            @prefix rdf:    <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            @prefix rdfs:   <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix cims:   <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
            @prefix schema: <https://schema.org/> .
            @prefix ex:     <http://example.com/> .
            ex:A a rdfs:Class .
            ex:B a rdfs:Class .
            """;

    private static Model schema(String properties) {
        var model = ModelFactory.createDefaultModel();
        model.read(new StringReader(CLASSES + properties), null, "TTL");
        return model;
    }

    private static Resource domainAfterDerivation(Model model) {
        DerivedDomainUtils.deriveDomains(model);
        return model.getResource(NS + "p").getPropertyResourceValue(RDFS.domain);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://schema.org/", "http://schema.org/"})
    void deriveDomains_domainIncludesOnly_restoredByRemoval(String namespace) {
        var text =
                "ex:p a rdf:Property ; cims:dataType ex:T ; <%sdomainIncludes> ex:A ."
                        .formatted(namespace);
        var model = schema(text);

        assertThat(domainAfterDerivation(model)).hasToString(NS + "A");

        DerivedDomainUtils.removeDerivedDomains(model.getGraph());
        assertThat(model.isIsomorphicWith(schema(text))).isTrue();
    }

    @Test
    void deriveDomains_severalClasses_takesFirstDefinedClassByIri() {
        var model =
                schema(
                        "ex:p a rdf:Property ; rdfs:range ex:A ;"
                                + " schema:domainIncludes ex:B , ex:AMissing , ex:C .\n"
                                + "ex:C a rdfs:Class .");

        assertThat(domainAfterDerivation(model)).hasToString(NS + "B");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                // class not in the schema
                "ex:p a rdf:Property ; cims:dataType ex:T ; schema:domainIncludes ex:Missing .",
                // neither datatype nor target
                "ex:p a rdf:Property ; schema:rangeIncludes ex:T ; schema:domainIncludes ex:A .",
                // both predicates
                "ex:p a rdf:Property ; cims:dataType ex:T ; rdfs:domain ex:B ;"
                        + " schema:domainIncludes ex:A , ex:B .",
                // no schema:domainIncludes
                "ex:p a rdf:Property ; cims:dataType ex:T ."
            })
    void deriveDomains_notApplicable_leavesSchemaUnchanged(String property) {
        var model = schema(property);

        DerivedDomainUtils.deriveDomains(model);

        assertThat(model.isIsomorphicWith(schema(property))).isTrue();
    }
}
