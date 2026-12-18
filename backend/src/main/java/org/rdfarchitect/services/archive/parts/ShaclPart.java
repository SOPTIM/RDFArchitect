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
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.RDFWriter;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;

import java.util.UUID;

/**
 * The {@code shacl.ttl} of a graph. Format 1.0 holds the graph's custom SHACL there and requires
 * the file, so the export writes it empty. The import turns one with triples into a constraints
 * file named {@code <schema>-shacl.ttl}, written as Turtle by Jena, because format 1.0 does not
 * hold the original text.
 */
public final class ShaclPart implements WorkspaceFilePart<GraphScope, Graph> {

    @Override
    public void write(GraphScope source, PartWriter out) {
        out.writeText(WorkspaceArchiveFormat.SHACL, "");
    }

    @Override
    public Graph read(PartReader in) {
        return in.readRdf(WorkspaceArchiveFormat.SHACL);
    }

    @Override
    public void apply(GraphScope target, Graph shacl) {
        if (shacl.isEmpty()) {
            return;
        }
        var file =
                new ConstraintsFile(
                        UUID.randomUUID(),
                        target.schemaName() + "-shacl.ttl",
                        RDFWriter.source(shacl).format(RDFFormat.TURTLE).asString());
        target.transaction().constraintsFiles().put(file.getId(), file);
    }
}
