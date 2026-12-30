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

package org.rdfarchitect.rdf;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.shared.PrefixMapping;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.rdfarchitect.rdf.model.wrapper.CimSortedModel;

import java.io.ByteArrayOutputStream;

/** Writes schemas as files for other tools. */
@UtilityClass
public class SchemaSerializer {

    /**
     * Copies a stored schema like {@link CIMModifyingUtils#copyForExport}, with the prefixes and
     * without the internal UUIDs.
     */
    public Graph copyForExport(Graph schema, PrefixMapping prefixes, Lang lang) {
        var copy = CIMModifyingUtils.copyForExport(schema, lang);
        copy.getPrefixMapping().setNsPrefixes(prefixes);
        GraphUtils.removeUUIDs(copy);
        return copy;
    }

    /** Writes the graph in a stable order, so that the same graph gives the same file. */
    public ByteArrayOutputStream write(Graph graph, Lang lang) {
        var out = new ByteArrayOutputStream();
        new CimSortedModel(ModelFactory.createModelForGraph(graph)).write(out, lang.getName());
        return out;
    }
}
