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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.rdfarchitect.rdf.graph.GraphComparison.Result;

import java.util.Random;

@Timeout(20)
class GraphComparisonTest {

    @ParameterizedTest
    @CsvSource({
        "<urn:a> <urn:p> 1 ., <urn:a> <urn:p> 1 ., SAME",
        "<urn:a> <urn:p> 1 ., <urn:a> <urn:p> 2 ., DIFFERENT",
        "<urn:a> <urn:p> [ <urn:q> 1 ; <urn:r> [] ] ., <urn:a> <urn:p> [ <urn:r> [] ; <urn:q> 1 ] ., SAME",
        "<urn:a> <urn:p> [ <urn:q> 1 ] ., <urn:a> <urn:p> [ <urn:q> 2 ] ., DIFFERENT",
        "<urn:a> <urn:p> [ <urn:q> [] ] ., [] <urn:p> [ <urn:q> <urn:a> ] ., DIFFERENT",
        "'<urn:a> <urn:p> [], [] .', '<urn:a> <urn:p> [], [] .', SAME",
        "<urn:a> <urn:p> (1 2 3) ., <urn:a> <urn:p> (1 3 2) ., DIFFERENT",
        "[] <urn:p> <<( <urn:a> <urn:q> 1 )>> ; <urn:n> 1 ., [] <urn:p> <<( <urn:a> <urn:q> 1 )>> ; <urn:n> 1 ., SAME",
        "[] <urn:p> <<( <urn:a> <urn:q> 1 )>> ; <urn:n> 1 ., [] <urn:p> <<( <urn:a> <urn:q> 1 )>> ; <urn:n> 2 ., DIFFERENT",
        "<urn:a> <urn:p> <<( <urn:a> <urn:q> 1 )>> ., <urn:a> <urn:p> <<( <urn:a> <urn:q> 2 )>> ., DIFFERENT",
        "_:x <urn:p> <<( _:x <urn:q> 1 )>> ., _:y <urn:p> <<( _:y <urn:q> 1 )>> ., SAME",
        "_:x <urn:p> <<( _:x <urn:q> 1 )>> ., _:x <urn:p> <<( _:y <urn:q> 1 )>> ., DIFFERENT",
        "<urn:a> <urn:p> <<( <urn:a> <urn:q> <<( _:x <urn:q> 1 )>> )>> ., <urn:a> <urn:p> <<( <urn:a> <urn:q> <<( _:y <urn:q> 2 )>> )>> ., DIFFERENT"
    })
    void compare_smallGraphs_ignoresOnlyBlankNodeIds(String first, String second, Result result) {
        assertThat(GraphComparison.compare(graph(first), graph(second))).isEqualTo(result);
    }

    @Test
    void compare_fewBlankNodesInDifferentCycles_areDifferent() {
        assertThat(GraphComparison.compare(cycles(2, 3), cycles(1, 6))).isEqualTo(Result.DIFFERENT);
    }

    @Test
    void compare_manyBlankNodesThatLookAlike_isUndecidedInsteadOfRunningForever() {
        assertThat(GraphComparison.compare(cycles(20, 3), cycles(10, 6)))
                .isEqualTo(Result.UNDECIDED);
    }

    @Test
    void compare_longListsWithDifferentValues_areTheSame() {
        var items = new StringBuilder("<urn:a> <urn:p> (");
        new Random(1).ints(2_000).forEach(value -> items.append(value).append(' '));
        var list = items.append(") .").toString();

        assertThat(GraphComparison.compare(graph(list), graph(list))).isEqualTo(Result.SAME);
    }

    private static Graph cycles(int count, int length) {
        var turtle = new StringBuilder();
        for (var cycle = 0; cycle < count; cycle++) {
            for (var node = 0; node < length; node++) {
                turtle.append(
                        "_:c%dn%d <urn:p> _:c%dn%d .\n"
                                .formatted(cycle, node, cycle, (node + 1) % length));
            }
        }
        return graph(turtle.toString());
    }

    private static Graph graph(String turtle) {
        return RDFParser.fromString(turtle, Lang.TURTLE).toGraph();
    }
}
