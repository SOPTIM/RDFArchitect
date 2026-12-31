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

import org.apache.jena.graph.Graph;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.rdfarchitect.rdf.graph.GraphComparison.Result;

@Timeout(20)
class GraphComparisonTest {

    @ParameterizedTest
    @CsvSource({
        "<urn:a> <urn:p> 1 ., <urn:a> <urn:p> 1 ., SAME",
        "<urn:a> <urn:p> 1 ., <urn:a> <urn:p> 2 ., DIFFERENT",
        "<urn:a> <urn:p> [ <urn:q> 1 ; <urn:r> [] ] ., <urn:a> <urn:p> [ <urn:r> [] ; <urn:q> 1 ] ., SAME",
        "<urn:a> <urn:p> [ <urn:q> 1 ] ., <urn:a> <urn:p> [ <urn:q> 2 ] ., DIFFERENT",
        "<urn:a> <urn:p> (1 2 3) ., <urn:a> <urn:p> (1 3 2) ., DIFFERENT"
    })
    void compare_smallGraphs_ignoresOnlyBlankNodeIds(String first, String second, Result result) {
        assertThat(GraphComparison.compare(graph(first), graph(second))).isEqualTo(result);
    }

    @ParameterizedTest
    @CsvSource({"0, UNDECIDED", "1, DIFFERENT"})
    void compare_manyBlankNodes_findsOnlyChangedValues(int value, Result result) {
        var nodes = "[] <urn:p> [] .\n".repeat(50);

        assertThat(
                        GraphComparison.compare(
                                graph(nodes + "[] <urn:q> 0 ."),
                                graph(nodes + "[] <urn:q> " + value + " .")))
                .isEqualTo(result);
    }

    private static Graph graph(String turtle) {
        return RDFParser.fromString(turtle, Lang.TURTLE).toGraph();
    }
}
