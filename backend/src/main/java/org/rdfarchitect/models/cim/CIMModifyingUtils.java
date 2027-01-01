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
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.riot.Lang;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.context.UserSettingsContext;
import org.rdfarchitect.exception.graph.GraphException;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.springframework.http.HttpStatus;

import java.util.Comparator;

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

    /**
     * Stores comments with a language tag as strings. Other literals keep their datatype.
     *
     * @param graph the graph holding the cim schema
     * @throws GraphException if a comment is an IRI or a blank node, which the editor cannot show
     */
    public void removeCommentLanguageTags(Graph graph) {
        GraphUtils.mapComments(graph, CIMModifyingUtils::withoutLanguageTag);
    }

    private Node withoutLanguageTag(Node comment) {
        if (!comment.isLiteral()) {
            throw new GraphException(
                    HttpStatus.BAD_REQUEST,
                    "The schema has an rdfs:comment that is not a text: " + comment);
        }
        return comment.getLiteralLanguage().isEmpty() ? comment : asStringLiteral(comment);
    }

    /** RDF/XML holds the content of an XML literal as it is, so malformed XML breaks the file. */
    private Node withoutMalformedXml(Node comment) {
        var isMalformedXml =
                RDF.dtXMLLiteral.equals(comment.getLiteralDatatype())
                        && !comment.getLiteral().isWellFormed();
        return isMalformedXml ? asStringLiteral(comment) : comment;
    }

    private Node asStringLiteral(Node value) {
        return NodeFactory.createLiteralString(value.getLiteralLexicalForm());
    }

    /**
     * Copies a stored schema for RDFS export, without the statements that {@link
     * #removeInternalStatements} removes. Depending on the user settings, all comments become
     * strings. For RDF/XML, XML literals that are not well-formed always become strings.
     *
     * @param schema the graph holding the cim schema
     * @param lang the syntax the copy is written in
     * @return the copy
     */
    public Graph copyForExport(Graph schema, Lang lang) {
        var copy = GraphUtils.deepCopy(schema);
        removeInternalStatements(copy);
        if (UserSettingsContext.get().normalizeComments()) {
            GraphUtils.mapComments(copy, CIMModifyingUtils::asStringLiteral);
        } else if (Lang.RDFXML.equals(lang)) {
            GraphUtils.mapComments(copy, CIMModifyingUtils::withoutMalformedXml);
        }
        return copy;
    }

    /**
     * Leaves every class and property with one {@code rdfs:comment}, the one the editor shows. Of
     * several, that is the first in alphabetical order; the others become {@link
     * RDFA#furtherComment}.
     *
     * @param graph the graph holding the cim schema
     */
    public void separateFurtherComments(Graph graph) {
        var model = ModelFactory.createModelForGraph(graph);
        var resources =
                model.listSubjectsWithProperty(RDFS.comment)
                        .filterKeep(
                                resource ->
                                        resource.hasProperty(RDF.type, RDFS.Class)
                                                || resource.hasProperty(RDF.type, RDF.Property))
                        .toList();
        for (var resource : resources) {
            resource.listProperties(RDFS.comment).toList().stream()
                    .sorted(Comparator.comparing(comment -> comment.getObject().toString()))
                    .skip(1)
                    .forEach(comment -> replacePredicate(comment, RDFA.furtherComment));
        }
    }

    /**
     * Copies a stored schema with its prefixes, without the statements that {@link
     * #removeInternalStatements} removes.
     *
     * @param graph the graph holding the cim schema
     * @return the copy
     */
    public Graph copyWithoutInternalStatements(Graph graph) {
        var copy = GraphUtils.deepCopy(graph);
        copy.getPrefixMapping().setNsPrefixes(graph.getPrefixMapping());
        removeInternalStatements(copy);
        return copy;
    }

    /**
     * Removes everything from a stored schema that is not part of it: derived domains and the
     * separation of further comments. UUIDs stay.
     *
     * @param graph the graph holding the cim schema
     */
    public void removeInternalStatements(Graph graph) {
        DerivedDomainUtils.removeDerivedDomains(graph);
        ModelFactory.createModelForGraph(graph)
                .listStatements(null, RDFA.furtherComment, (RDFNode) null)
                .toList()
                .forEach(comment -> replacePredicate(comment, RDFS.comment));
    }

    private void replacePredicate(Statement statement, Property predicate) {
        statement.getModel().add(statement.getSubject(), predicate, statement.getObject());
        statement.remove();
    }
}
