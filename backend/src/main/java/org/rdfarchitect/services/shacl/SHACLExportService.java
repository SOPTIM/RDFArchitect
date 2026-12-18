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

package org.rdfarchitect.services.shacl;

import lombok.RequiredArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.system.PrefixEntry;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.exception.database.DataAccessException;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.shacl.SHACLFromCIMGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Exports the SHACL shapes generated from a schema. */
@Service
@RequiredArgsConstructor
public class SHACLExportService implements SHACLExportUseCase {

    private static final Logger logger = LoggerFactory.getLogger(SHACLExportService.class);

    public static final PrefixEntry SHACL_NAMESPACE =
            PrefixEntry.create(RDFA.NS_PREFIX_SHACL, RDFA.NS_URI_SHACL);

    private final DatabasePort databasePort;

    @Override
    public ByteArrayOutputStream exportGeneratedSHACLGraph(
            GraphIdentifier graphIdentifier, RDFFormat format) {
        try (var transaction =
                        databasePort.beginTransaction(
                                graphIdentifier.workspaceName(), ReadWrite.READ);
                var outStream = new ByteArrayOutputStream()) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var ontologyModel = ModelFactory.createModelForGraph(ctx.getRdfGraph());
            ontologyModel.setNsPrefixes(
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()));
            var generatedShacl =
                    new SHACLFromCIMGenerator(ontologyModel, SHACL_NAMESPACE, true).generate();

            generatedShacl.write(outStream, format.getLang().getName());
            return outStream;
        } catch (IOException e) {
            throw new DataAccessException("Error while writing SHACL graph to output stream", e);
        }
    }

    @Override
    public ByteArrayOutputStream exportGeneratedSHACLGraph(Graph graph, RDFFormat format) {
        var ontologyModel = ModelFactory.createModelForGraph(graph);
        var generatedShacl =
                new SHACLFromCIMGenerator(ontologyModel, SHACL_NAMESPACE, true).generate();
        try (var outStream = new ByteArrayOutputStream()) {
            generatedShacl.write(outStream, format.getLang().getName());
            return outStream;
        } catch (IOException e) {
            throw new DataAccessException("Error while writing shacl graph to output stream", e);
        }
    }

    @Override
    public ByteArrayOutputStream exportGeneratedSHACLNamespaces(
            GraphIdentifier graphIdentifier, RDFFormat format) {
        try (var outStream = new ByteArrayOutputStream()) {
            var prefixModel = ModelFactory.createDefaultModel();
            prefixModel.setNsPrefixes(
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()));
            prefixModel.setNsPrefix(SHACL_NAMESPACE.getPrefix(), SHACL_NAMESPACE.getUri());
            prefixModel.write(outStream, format.getLang().getName());
            return outStream;
        } catch (Exception e) {
            logger.warn("Error while writing SHACL prefixes to output stream", e);
            return new ByteArrayOutputStream();
        }
    }
}
