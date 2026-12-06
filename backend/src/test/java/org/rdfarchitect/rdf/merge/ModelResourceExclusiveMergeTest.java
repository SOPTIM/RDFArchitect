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

package org.rdfarchitect.rdf.merge;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.Test;

class ModelResourceExclusiveMergeTest {

    private static final String PREFIXES =
            """
            @prefix ex: <http://example.org/> .
            @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
            """;

    private static Model model(String turtle) {
        return ModelFactory.createModelForGraph(
                RDFParser.fromString(PREFIXES + turtle, Lang.TURTLE).toGraph());
    }

    @Test
    void merge_secondaryWithCyclicList_addsOnlyResourcesMissingInPrimary() {
        var primary = model("ex:A ex:p ex:B .");
        var secondary =
                model(
                        """
                        ex:A ex:q "A is in the primary" .
                        ex:C ex:r _:l . _:l rdf:first "a" ; rdf:rest _:l .
                        [] ex:q "blank subject nothing leads to" .
                        """);

        var merged = new ModelResourceExclusiveMerge().merge(primary, secondary);

        var expected =
                model("ex:A ex:p ex:B . ex:C ex:r _:l . _:l rdf:first \"a\" ; rdf:rest _:l .");
        assertThat(merged.isIsomorphicWith(expected)).isTrue();
    }
}
