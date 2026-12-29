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

package org.rdfarchitect.services.archive.parts;

import org.apache.jena.graph.Graph;
import org.apache.jena.rdf.model.ModelFactory;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;

/**
 * The schema of a graph, {@code schema.ttl}. Applying it creates the graph. The file leaves out
 * derived domains and the separation of further comments; applying the schema adds them again.
 */
public final class SchemaPart implements WorkspaceFilePart<GraphScope, Graph> {

    @Override
    public void write(GraphScope source, PartWriter out) {
        out.writeRdf(
                WorkspaceArchiveFormat.SCHEMA,
                CIMModifyingUtils.copyWithoutInternalStatements(source.graph().getRdfGraph()));
    }

    @Override
    public Graph read(PartReader in) {
        return in.readRdf(WorkspaceArchiveFormat.SCHEMA);
    }

    @Override
    public void apply(GraphScope target, Graph schema) {
        DerivedDomainUtils.deriveDomains(ModelFactory.createModelForGraph(schema));
        target.transaction().createGraph(target.schemaName(), schema);
    }
}
