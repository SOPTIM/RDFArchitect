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

package org.rdfarchitect.rdf.graph;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.shacl.vocabulary.SHACLM;
import org.junit.jupiter.api.Test;

import java.util.Set;

class GraphUtilsCopyWithBlankNodesTest {

    private static final String PREFIXES =
            """
            @prefix sh: <http://www.w3.org/ns/shacl#> .
            @prefix ex: <http://example.org/> .
            @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            """;

    private static Model model(String body) {
        return ModelFactory.createModelForGraph(
                RDFParser.fromString(PREFIXES + body, Lang.TURTLE).toGraph());
    }

    /** Copies {@code ex:Shape}, following {@code sh:sparql} to named objects. */
    private static Model copyOfShape(Model source) {
        var target = ModelFactory.createDefaultModel();
        GraphUtils.copyWithBlankNodes(
                source,
                target,
                source.createResource("http://example.org/Shape"),
                Set.of(SHACLM.sparql));
        return target;
    }

    @Test
    void copyWithBlankNodes_blankAndNamedObjects_copiesBlankNodesAndFollowedNamedObjects() {
        var shape =
                """
                ex:Shape sh:property [ sh:path ex:value ; sh:or ( [ sh:minCount 1 ] ) ] ;
                    sh:sparql ex:Query ;
                    sh:node ex:Neighbour .
                ex:Query sh:select "SELECT ?this WHERE { }" .
                """;
        var source = model(shape + "ex:Neighbour sh:name \"left out\" .");

        assertThat(copyOfShape(source).isIsomorphicWith(model(shape))).isTrue();
    }

    @Test
    void copyWithBlankNodes_literalOfFollowedProperty_copiesOnlyTheStatement() {
        var source = model("ex:Shape sh:sparql \"not a constraint\" .");

        assertThat(copyOfShape(source).isIsomorphicWith(source)).isTrue();
    }

    @Test
    void copyWithBlankNodes_cyclicList_copiesTheList() {
        var source =
                model(
                        """
                        ex:Shape sh:in _:loop .
                        _:loop rdf:first "a" ; rdf:rest _:loop .
                        """);

        assertThat(copyOfShape(source).isIsomorphicWith(source)).isTrue();
    }
}
