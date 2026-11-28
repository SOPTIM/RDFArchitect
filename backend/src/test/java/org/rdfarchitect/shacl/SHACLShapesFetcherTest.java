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

package org.rdfarchitect.shacl;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.Test;

class SHACLShapesFetcherTest {

    @Test
    void getPropertyShape_shapeWithCyclicList_returnsTheShape() {
        var shapes =
                ModelFactory.createModelForGraph(
                        RDFParser.fromString(
                                        """
                                        @prefix sh: <http://www.w3.org/ns/shacl#> .
                                        @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                                        <urn:Shape> a sh:PropertyShape ; sh:in _:l .
                                        _:l rdf:first "a" ; rdf:rest _:l .
                                        """,
                                        Lang.TURTLE)
                                .toGraph());

        var shape = new SHACLShapesFetcher(shapes).getPropertyShape("urn:Shape");

        assertThat(shape.getTriples()).contains("rdf:rest").contains("\"a\"");
    }
}
