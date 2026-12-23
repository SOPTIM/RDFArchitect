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

package org.rdfarchitect.models.cim;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.context.UserSettingsContext;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.rdf.graph.GraphUtils;

import java.util.function.UnaryOperator;

@UtilityClass
public class CIMModifyingUtils {

    private static final String PACKAGE_PREFIX = "Package_";

    /**
     * Standardizes all Package prefixes in a cim graph.
     *
     * @param graph The graph holding the cim schema
     * @param usePackagePrefix Whether the {@code Package_} prefix should be used or not
     */
    public void standardizePackagePrefix(Graph graph, boolean usePackagePrefix) {
        var model = ModelFactory.createModelForGraph(graph);
        var packages = model.listResourcesWithProperty(RDF.type, CIMS.classCategory).toList();

        for (var packageResource : packages) {
            var labelStmt = packageResource.getProperty(RDFS.label);
            if (labelStmt == null) {
                continue;
            }

            var currentLabel = labelStmt.getString();
            var currentUri = packageResource.getURI();
            var sepIdx = Math.max(currentUri.lastIndexOf('#'), currentUri.lastIndexOf('/'));
            var uriBase = currentUri.substring(0, sepIdx + 1);
            var uriSuffix = currentUri.substring(sepIdx + 1);

            var newLabel = applyPrefix(currentLabel, usePackagePrefix);
            var newUriSuffix = applyPrefix(uriSuffix, usePackagePrefix);
            var newUri = uriBase + newUriSuffix;

            applyChanges(
                    packageResource, labelStmt, currentUri, newUri, currentLabel, newLabel, model);
        }
    }

    private String applyPrefix(String value, boolean usePackagePrefix) {
        if (usePackagePrefix) {
            return value.startsWith(PACKAGE_PREFIX) ? value : PACKAGE_PREFIX + value;
        }
        return value.startsWith(PACKAGE_PREFIX) ? value.substring(PACKAGE_PREFIX.length()) : value;
    }

    private void applyChanges(
            Resource packageResource,
            Statement labelStmt,
            String currentUri,
            String newUri,
            String currentLabel,
            String newLabel,
            Model model) {
        var uriChanged = !newUri.equals(currentUri);
        var labelChanged = !newLabel.equals(currentLabel);

        if (uriChanged) {
            changeURIAndLabel(packageResource, labelChanged, newUri, newLabel, model);
        } else if (labelChanged) {
            changeLabel(packageResource, labelStmt, newLabel);
        }
    }

    private void changeURIAndLabel(
            Resource packageResource,
            boolean labelChanged,
            String newUri,
            String newLabel,
            Model model) {
        var newResource = model.createResource(newUri);
        packageResource
                .listProperties()
                .toList()
                .forEach(
                        stmt -> {
                            if (stmt.getPredicate().equals(RDFS.label) && labelChanged) {
                                changeLabel(newResource, stmt, newLabel);
                            } else {
                                newResource.addProperty(stmt.getPredicate(), stmt.getObject());
                            }
                        });

        model.listStatements(null, null, packageResource)
                .toList()
                .forEach(stmt -> model.add(stmt.getSubject(), stmt.getPredicate(), newResource));
        model.listStatements(null, null, packageResource).toList().forEach(model::remove);

        model.removeAll(packageResource, null, null);
    }

    private void changeLabel(Resource packageResource, Statement labelStmt, String newLabel) {
        var lang = labelStmt.getLanguage();
        packageResource.removeAll(RDFS.label);
        if (lang != null && !lang.isEmpty()) {
            packageResource.addProperty(RDFS.label, newLabel, lang);
        } else {
            packageResource.addProperty(RDFS.label, newLabel);
        }
    }

    /** Escaped examples such as {@code &lt;md:Model.created&gt;} are text in CGMES comments. */
    public Node commentForComparison(Node value) {
        if (!value.isLiteral() || !RDF.xmlLiteral.getURI().equals(value.getLiteralDatatypeURI())) {
            return value;
        }
        var text = value.getLiteralLexicalForm();
        return text.contains("<") ? value : NodeFactory.createLiteralString(text);
    }

    /** Copies a schema for RDFS export, optionally writing all comment literals as strings. */
    public Graph copyForExport(Graph schema) {
        var copy = GraphUtils.deepCopy(schema);
        if (UserSettingsContext.get().normalizeComments()) {
            mapComments(
                    copy, value -> NodeFactory.createLiteralString(value.getLiteralLexicalForm()));
        }
        return copy;
    }

    private void mapComments(Graph graph, UnaryOperator<Node> transform) {
        for (var triple : graph.find(Node.ANY, RDFS.comment.asNode(), Node.ANY).toList()) {
            var value = triple.getObject();
            if (!value.isLiteral()) {
                continue;
            }
            var replacement = transform.apply(value);
            if (!replacement.equals(value)) {
                graph.delete(triple);
                graph.add(triple.getSubject(), triple.getPredicate(), replacement);
            }
        }
    }
}
