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

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** Utility class for graph operations */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class GraphUtils {

    private static final Set<String> RELEVANT_TYPES =
            Set.of(RDF.Property.toString(), RDFS.Class.toString());

    public static Graph deepCopy(Graph graph) {
        var newGraph = GraphFactory.createDefaultGraph();
        var iterator = graph.find();
        while (iterator.hasNext()) {
            newGraph.add(iterator.next());
        }
        return newGraph;
    }

    /**
     * Copies {@code subject}'s statements from {@code source} to {@code target}, together with the
     * statements of every blank node they lead to, however deeply nested. A named object is
     * followed only when the statement's predicate is in {@code alsoFollow}. Each resource is
     * visited once, so cyclic structures are copied completely and the copy ends.
     *
     * @param source the model to copy from
     * @param target the model to copy to
     * @param subject the resource whose statements are copied
     * @param alsoFollow the predicates whose named objects are copied as well
     */
    public static void copyWithBlankNodes(
            Model source, Model target, Resource subject, Set<Property> alsoFollow) {
        var visited = new HashSet<RDFNode>();
        var pending = new ArrayDeque<Resource>();
        pending.push(subject);
        visited.add(subject);
        while (!pending.isEmpty()) {
            var statements = source.listStatements(pending.pop(), null, (RDFNode) null);
            while (statements.hasNext()) {
                var statement = statements.nextStatement();
                target.add(statement);
                var object = statement.getObject();
                var follow =
                        object.isAnon()
                                || (object.isResource()
                                        && alsoFollow.contains(statement.getPredicate()));
                if (follow && visited.add(object)) {
                    pending.push(object.asResource());
                }
            }
        }
    }

    public static Node commentForComparison(Node value) {
        return value.isLiteral() && RDF.xmlLiteral.getURI().equals(value.getLiteralDatatypeURI())
                ? plainComment(value)
                : value;
    }

    /** Returns a literal without its language tag and datatype, any other node as it is. */
    public static Node plainComment(Node value) {
        return !value.isLiteral()
                ? value
                : NodeFactory.createLiteralString(value.getLiteralLexicalForm());
    }

    /**
     * Replaces the value of every {@code rdfs:comment} in a graph.
     *
     * @param graph the graph to change
     * @param transform returns the new value for a stored one
     */
    public static void mapComments(Graph graph, UnaryOperator<Node> transform) {
        for (var triple : graph.find(Node.ANY, RDFS.comment.asNode(), Node.ANY).toList()) {
            var value = triple.getObject();
            var replacement = transform.apply(value);
            if (!replacement.equals(value)) {
                graph.delete(triple);
                graph.add(triple.getSubject(), triple.getPredicate(), replacement);
            }
        }
    }

    public static Graph enhanceWithUUIDs(Graph graph) {
        var model = ModelFactory.createModelForGraph(graph);
        addUUIDsToTypedResources(model);
        addUUIDsToReferencedOnlyResources(model);
        return graph;
    }

    public static void removeUUIDs(Graph graph) {
        graph.find(Node.ANY, RDFA.uuid.asNode(), Node.ANY).toList().forEach(graph::delete);
    }

    private static void addUUIDsToTypedResources(Model model) {
        var subjects =
                model.listResourcesWithProperty(RDF.type)
                        .filterKeep(r -> r.isURIResource() && !r.hasProperty(RDFA.uuid))
                        .toSet();
        for (var subject : subjects) {
            subject.addProperty(RDFA.uuid, UUID.randomUUID().toString());
        }
    }

    private static void addUUIDsToReferencedOnlyResources(Model model) {
        var objects = new HashSet<Resource>();
        model.listResourcesWithProperty(RDF.type)
                .filterKeep(r -> r.isURIResource() && hasAnyType(r))
                .forEachRemaining(
                        subject ->
                                subject.listProperties()
                                        .mapWith(Statement::getObject)
                                        .filterKeep(GraphUtils::isReferencedOnlyURI)
                                        .mapWith(RDFNode::asResource)
                                        .forEachRemaining(objects::add));
        objects.forEach(o -> o.addProperty(RDFA.uuid, UUID.randomUUID().toString()));
    }

    private static boolean hasAnyType(Resource resource) {
        return resource.listProperties(RDF.type)
                .mapWith(Statement::getObject)
                .filterKeep(o -> RELEVANT_TYPES.contains(o.asResource().getURI()))
                .hasNext();
    }

    private static boolean isReferencedOnlyURI(RDFNode node) {
        return node.isURIResource()
                && !RELEVANT_TYPES.contains(node.asResource().getURI())
                && !node.asResource().hasProperty(RDFA.uuid)
                && !node.asResource().listProperties().hasNext();
    }
}
