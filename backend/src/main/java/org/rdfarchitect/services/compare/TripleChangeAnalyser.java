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

package org.rdfarchitect.services.compare;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.changes.triplechanges.TripleClassChange;
import org.rdfarchitect.models.changes.triplechanges.TriplePackageChange;
import org.rdfarchitect.models.changes.triplechanges.TriplePropertyChange;
import org.rdfarchitect.models.changes.triplechanges.TripleResourceChange;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.rdf.graph.GraphUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@UtilityClass
public class TripleChangeAnalyser {

    private static final List<Node> MULTI_VALUED_PREDICATES =
            Stream.concat(Stream.of(CIMS.stereotype), SchemaOrg.domainIncludes.stream())
                    .map(Property::asNode)
                    .toList();

    public List<TriplePackageChange> compareGraphs(Graph originalGraph, Graph updatedGraph) {
        var result = new ArrayList<TriplePackageChange>();

        var packages = getPackages(originalGraph, updatedGraph);
        for (var packageURI : packages) {
            var packageChange = comparePackage(originalGraph, updatedGraph, packageURI);
            if (packageChange != null) {
                result.add(packageChange);
            }
        }

        var defaultPackageChange = compareDefaultPackage(originalGraph, updatedGraph);
        if (defaultPackageChange != null) {
            result.add(defaultPackageChange);
        }

        return result;
    }

    public List<TripleClassChange> compareGraphsDisregardingPackages(
            Graph originalGraph, Graph updatedGraph) {
        var classChanges = new ArrayList<TripleClassChange>();
        var classes = getAllClasses(originalGraph, updatedGraph);
        for (var classURI : classes) {
            var classChange = compareClass(originalGraph, updatedGraph, classURI);
            if (classChange != null) {
                classChanges.add(classChange);
            }
        }
        return classChanges;
    }

    /**
     * Compares a package in the original graph with the same package in the updated graph. If the
     * package is not defined in either graph, it is considered external.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @param packageURI The URI of the package to compare.
     * @return A TriplePackageChange object representing the differences in the package, or null if
     *     there are no changes.
     */
    private TriplePackageChange comparePackage(
            Graph originalGraph, Graph updatedGraph, String packageURI) {
        var label = new URI(packageURI).getSuffix();
        var packageChange = TriplePackageChange.builder().uri(packageURI).label(label).build();
        if (!originalGraph.contains(
                        NodeFactory.createURI(packageURI),
                        RDF.type.asNode(),
                        CIMS.classCategory.asNode())
                && !updatedGraph.contains(
                        NodeFactory.createURI(packageURI),
                        RDF.type.asNode(),
                        CIMS.classCategory.asNode())) {
            packageChange.setExternal(true);
        }

        var packageChanges = compareResource(originalGraph, updatedGraph, packageURI);
        if (!packageChanges.isEmpty()) {
            packageChange.setChanges(packageChanges);
        }

        var classChanges = new ArrayList<TripleClassChange>();
        var classes = getClassesInPackage(originalGraph, updatedGraph, packageURI);
        for (var classURI : classes) {
            var classChange = compareClass(originalGraph, updatedGraph, classURI);
            if (classChange != null) {
                classChanges.add(classChange);
            }
        }
        packageChange.setClasses(classChanges);

        if (packageChange.getChanges() == null && packageChange.getClasses().isEmpty()) {
            return null;
        }
        return packageChange;
    }

    /**
     * Compares all classes without a package and groups them in a default package. Since the
     * default package is not defined in the graph, it can have no changes in the package
     * definition.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @return A TriplePackageChange object representing the differences between the classes, or
     *     null if there are no changes.
     */
    private TriplePackageChange compareDefaultPackage(Graph originalGraph, Graph updatedGraph) {
        var packageChange = TriplePackageChange.builder().label("default").build();

        var classChanges = new ArrayList<TripleClassChange>();
        var classes = getClassesWithoutPackage(originalGraph, updatedGraph);
        for (var classURI : classes) {
            var classChange = compareClass(originalGraph, updatedGraph, classURI);
            if (classChange != null) {
                classChanges.add(classChange);
            }
        }
        packageChange.setClasses(classChanges);

        if (packageChange.getClasses().isEmpty()) {
            return null;
        }
        return packageChange;
    }

    /**
     * Compares a class in the original graph with the same class in the updated graph. It compares
     * the properties, attributes, associations, and enum entries of the class.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @param classURI The URI of the class to compare.
     * @return A ClassChange object representing the differences in the class, or null if there are
     *     no changes.
     */
    private TripleClassChange compareClass(
            Graph originalGraph, Graph updatedGraph, String classURI) {
        var label = new URI(classURI).getSuffix();
        var classChange = TripleClassChange.builder().label(label).uri(classURI).build();

        var classChanges = compareResource(originalGraph, updatedGraph, classURI);
        if (!classChanges.isEmpty()) {
            classChange.setChanges(classChanges);
        }

        var attributeChanges =
                new ArrayList<>(compareAttributes(originalGraph, updatedGraph, classURI));
        if (!attributeChanges.isEmpty()) {
            classChange.setAttributes(attributeChanges);
        }
        var associationsChanges =
                new ArrayList<>(compareAssociations(originalGraph, updatedGraph, classURI));
        if (!associationsChanges.isEmpty()) {
            classChange.setAssociations(associationsChanges);
        }
        var enumEntriesChanges =
                new ArrayList<>(compareEnumEntries(originalGraph, updatedGraph, classURI));
        if (!enumEntriesChanges.isEmpty()) {
            classChange.setEnumEntries(enumEntriesChanges);
        }

        if (classChange.getChanges() == null
                && classChange.getAttributes() == null
                && classChange.getAssociations() == null
                && classChange.getEnumEntries() == null) {
            return null;
        }
        return classChange;
    }

    /**
     * Compares the properties of a resource in the original graph with the properties of the same
     * resource in the updated graph. Internal triples, see {@link DerivedDomainUtils#isInternal},
     * are ignored.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @param uri The URI of the resource to compare.
     * @return A map of property URIs to TriplePropertyChange objects representing the differences
     *     in properties.
     */
    private List<TriplePropertyChange> compareResource(
            Graph originalGraph, Graph updatedGraph, String uri) {
        var originalTriples = schemaTriplesOf(uri, originalGraph);
        var updatedTriples = schemaTriplesOf(uri, updatedGraph);
        var propertyChanges = new ArrayList<TriplePropertyChange>();

        propertyChanges.addAll(compareSimplePredicates(originalTriples, updatedTriples));
        for (var predicate : MULTI_VALUED_PREDICATES) {
            propertyChanges.addAll(compareValueSets(predicate, originalTriples, updatedTriples));
        }

        return propertyChanges;
    }

    private List<Triple> schemaTriplesOf(String uri, Graph graph) {
        return graph.find(NodeFactory.createURI(uri), Node.ANY, Node.ANY)
                .mapWith(
                        triple ->
                                triple.getPredicate().equals(RDFA.furtherComment.asNode())
                                        ? Triple.create(
                                                triple.getSubject(),
                                                RDFS.comment.asNode(),
                                                triple.getObject())
                                        : triple)
                .filterDrop(triple -> DerivedDomainUtils.isInternal(triple, graph))
                .toList();
    }

    /** Compares a predicate that can have several values per resource. */
    private List<TriplePropertyChange> compareValueSets(
            Node predicate, List<Triple> originalTriples, List<Triple> updatedTriples) {
        var changes = new ArrayList<TriplePropertyChange>();

        var originalValues = valuesOf(predicate, originalTriples);
        var updatedValues = valuesOf(predicate, updatedTriples);

        for (var originalValue : originalValues) {
            if (!updatedValues.remove(originalValue)) {
                var change = new TriplePropertyChange();
                change.setPredicate(predicate.toString());
                change.setFrom(originalValue);
                changes.add(change);
            }
        }

        for (var updatedValue : updatedValues) {
            var change = new TriplePropertyChange();
            change.setPredicate(predicate.toString());
            change.setTo(updatedValue);
            changes.add(change);
        }

        return changes;
    }

    private Set<String> valuesOf(Node predicate, List<Triple> triples) {
        return triples.stream()
                .filter(triple -> triple.getPredicate().equals(predicate))
                .map(triple -> triple.getObject().toString())
                .collect(Collectors.toSet());
    }

    private List<TriplePropertyChange> compareSimplePredicates(
            List<Triple> originalTriples, List<Triple> updatedTriples) {
        var changes = new ArrayList<TriplePropertyChange>();

        var originalValues =
                originalTriples.stream()
                        .filter(triple -> !MULTI_VALUED_PREDICATES.contains(triple.getPredicate()))
                        .collect(
                                Collectors.toMap(
                                        Triple::getPredicate,
                                        Triple::getObject,
                                        TripleChangeAnalyser::firstByText));

        var updatedValues =
                updatedTriples.stream()
                        .filter(triple -> !MULTI_VALUED_PREDICATES.contains(triple.getPredicate()))
                        .collect(
                                Collectors.toMap(
                                        Triple::getPredicate,
                                        Triple::getObject,
                                        TripleChangeAnalyser::firstByText));

        Set<Node> allPredicates = new HashSet<>();
        allPredicates.addAll(originalValues.keySet());
        allPredicates.addAll(updatedValues.keySet());

        for (Node predicate : allPredicates) {
            var change = comparePredicate(predicate, originalValues, updatedValues);
            if (change != null) {
                changes.add(change);
            }
        }

        return changes;
    }

    /** Picks the same value of a predicate in both schemas, whatever order they list them in. */
    private Node firstByText(Node a, Node b) {
        return a.toString().compareTo(b.toString()) <= 0 ? a : b;
    }

    private static TriplePropertyChange comparePredicate(
            Node predicate, Map<Node, Node> originalValues, Map<Node, Node> updatedValues) {
        var from = originalValues.get(predicate);
        var to = updatedValues.get(predicate);
        if (RDFS.comment.asNode().equals(predicate)) {
            // Migration compares these values again when it pairs a deletion with an addition.
            from = normalizeCommentValue(from);
            to = normalizeCommentValue(to);
        }

        if (Objects.equals(from, to)) {
            return null;
        }
        var change = new TriplePropertyChange();
        change.setPredicate(predicate.toString());
        change.setFrom(from != null ? from.toString() : null);
        change.setTo(to != null ? to.toString() : null);
        return change;
    }

    private Node normalizeCommentValue(Node comment) {
        if (comment == null || !comment.isLiteral()) {
            return comment;
        }
        var value = GraphUtils.commentForComparison(comment);
        var trimmed = value.getLiteralLexicalForm().strip();
        if (trimmed.equals(value.getLiteralLexicalForm())) {
            return value;
        }
        return NodeFactory.createLiteral(
                trimmed,
                value.getLiteralLanguage(),
                value.getLiteralBaseDirection(),
                value.getLiteralDatatype());
    }

    /**
     * Compares the attributes, associations, and enum entries of a class in the original graph with
     * the same class in the updated graph. The prefix and class name are excluded from the label of
     * the NestedObjectChange objects.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @param classURI The URI of the class to compare.
     * @return A list of NestedObjectChange objects representing the differences in attributes,
     *     associations, or enum entries.
     */
    private List<TripleResourceChange> compareAttributes(
            Graph originalGraph, Graph updatedGraph, String classURI) {
        var attributesChanges = new ArrayList<TripleResourceChange>();
        var attributes = getAttributes(originalGraph, updatedGraph, classURI);

        for (String attributeURI : attributes) {
            var nestedChange = new TripleResourceChange();
            nestedChange.setUri(attributeURI);
            var suffix = new URI(attributeURI).getSuffix();
            nestedChange.setLabel(suffix.substring(suffix.indexOf('.') + 1));

            var attrChanges = compareResource(originalGraph, updatedGraph, attributeURI);
            if (!attrChanges.isEmpty()) {
                nestedChange.setChanges(attrChanges);
                attributesChanges.add(nestedChange);
            }
        }

        return attributesChanges;
    }

    /**
     * Compares the associations of a class in the original graph with the associations of the same
     * class in the updated graph. The prefix is excluded from the label of the NestObjectChange
     * objects.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @param classURI The URI of the class to compare.
     * @return A list of NestedObjectChange objects representing the differences in associations.
     */
    private List<TripleResourceChange> compareAssociations(
            Graph originalGraph, Graph updatedGraph, String classURI) {
        var associationsChanges = new ArrayList<TripleResourceChange>();
        var associations = getAssociations(originalGraph, updatedGraph, classURI);

        for (String associationURI : associations) {
            TripleResourceChange nestedChange = new TripleResourceChange();
            nestedChange.setUri(associationURI);
            nestedChange.setLabel(new URI(associationURI).getSuffix());

            var assocChanges = compareResource(originalGraph, updatedGraph, associationURI);
            if (!assocChanges.isEmpty()) {
                nestedChange.setChanges(assocChanges);
                associationsChanges.add(nestedChange);
            }
        }

        return associationsChanges;
    }

    /**
     * Compares the enum entries of a class in the original graph with the enum entries of the same
     * class in the updatedgraph. The prefix and class name are excluded from the label of the
     * NestedObjectChange objects.
     *
     * @param originalGraph The original version to compare to.
     * @param updatedGraph The Graph which is compared to the original graph.
     * @param classURI The URI of the class to compare.
     * @return A list of NestedObjectChange objects representing the differences in enum entries.
     */
    private List<TripleResourceChange> compareEnumEntries(
            Graph originalGraph, Graph updatedGraph, String classURI) {
        var enumEntriesChanges = new ArrayList<TripleResourceChange>();

        var enumEntries = getEnumEntries(originalGraph, updatedGraph, classURI);
        for (String enumEntryURI : enumEntries) {
            var nestedChange = new TripleResourceChange();
            nestedChange.setUri(enumEntryURI);
            nestedChange.setLabel(new URI(enumEntryURI).getSuffix().split("\\.", 2)[1]);

            var enumEntryChanges = compareResource(originalGraph, updatedGraph, enumEntryURI);
            if (!enumEntryChanges.isEmpty()) {
                nestedChange.setChanges(enumEntryChanges);
                enumEntriesChanges.add(nestedChange);
            }
        }

        return enumEntriesChanges;
    }

    /**
     * Retrieves all packages present in either of the two input graphs. External packages are also
     * retrieved by their usage as a classCategory in a class.
     *
     * @param graph1 The first graph to search for packages.
     * @param graph2 The second graph to search for packages.
     * @return A set of package URIs.
     */
    private HashSet<String> getPackages(Graph graph1, Graph graph2) {
        var packages = new HashSet<String>();
        graph1.find(Node.ANY, RDF.type.asNode(), CIMS.classCategory.asNode())
                .forEachRemaining(triple -> packages.add(triple.getSubject().toString()));
        graph2.find(Node.ANY, RDF.type.asNode(), CIMS.classCategory.asNode())
                .forEachRemaining(triple -> packages.add(triple.getSubject().toString()));
        graph1.find(Node.ANY, CIMS.belongsToCategory.asNode(), Node.ANY)
                .forEachRemaining(triple -> packages.add(triple.getObject().toString()));
        graph2.find(Node.ANY, CIMS.belongsToCategory.asNode(), Node.ANY)
                .forEachRemaining(triple -> packages.add(triple.getObject().toString()));
        return packages;
    }

    private HashSet<String> getAllClasses(Graph graph1, Graph graph2) {
        var classes = new HashSet<String>();
        graph1.find(Node.ANY, RDF.type.asNode(), RDFS.Class.asNode())
                .forEachRemaining(triple -> classes.add(triple.getSubject().toString()));
        graph2.find(Node.ANY, RDF.type.asNode(), RDFS.Class.asNode())
                .forEachRemaining(triple -> classes.add(triple.getSubject().toString()));
        return classes;
    }

    /**
     * Retrieves all classes in a specific package from either of the two input graphs.
     *
     * @param graph1 The first graph to search for classes.
     * @param graph2 The second graph to search for classes.
     * @param packageURI The URI of the package to search for classes.
     * @return A set of class URIs.
     */
    private HashSet<String> getClassesInPackage(Graph graph1, Graph graph2, String packageURI) {
        var classes = new HashSet<String>();
        graph1.find(Node.ANY, CIMS.belongsToCategory.asNode(), NodeFactory.createURI(packageURI))
                .forEachRemaining(triple -> classes.add(triple.getSubject().toString()));
        graph2.find(Node.ANY, CIMS.belongsToCategory.asNode(), NodeFactory.createURI(packageURI))
                .forEachRemaining(triple -> classes.add(triple.getSubject().toString()));
        return classes;
    }

    /**
     * Retrieves all classes without a package from either of the two input graphs. Classes without
     * a package are identified by the absence of the belongsToCategory predicate.
     *
     * @param graph1 The first graph to search for classes.
     * @param graph2 The second graph to search for classes.
     * @return A set of class URIs that do not belong to any package.
     */
    private HashSet<String> getClassesWithoutPackage(Graph graph1, Graph graph2) {
        var classes = new HashSet<String>();
        graph1.find(Node.ANY, RDF.type.asNode(), RDFS.Class.asNode())
                .forEachRemaining(
                        triple -> {
                            if (!graph1.contains(
                                    triple.getSubject(),
                                    CIMS.belongsToCategory.asNode(),
                                    Node.ANY)) {
                                classes.add(triple.getSubject().toString());
                            }
                        });
        graph2.find(Node.ANY, RDF.type.asNode(), RDFS.Class.asNode())
                .forEachRemaining(
                        triple -> {
                            if (!graph2.contains(
                                    triple.getSubject(),
                                    CIMS.belongsToCategory.asNode(),
                                    Node.ANY)) {
                                classes.add(triple.getSubject().toString());
                            }
                        });
        return classes;
    }

    /**
     * Retrieves all attributes of a class from either of the two input graphs.
     *
     * @param graph1 The first graph to search for attributes.
     * @param graph2 The second graph to search for attributes.
     * @param classURI The URI of the class to search for attributes.
     * @return A set of attribute URIs associated with the class.
     */
    private HashSet<String> getAttributes(Graph graph1, Graph graph2, String classURI) {
        var attributes = new HashSet<String>();

        graph1.find(Node.ANY, RDFS.domain.asNode(), NodeFactory.createURI(classURI))
                .forEachRemaining(
                        triple -> {
                            if (graph1.contains(
                                    triple.getSubject(),
                                    CIMS.stereotype.asNode(),
                                    CIMStereotypes.attribute.asNode())) {
                                attributes.add(triple.getSubject().toString());
                            }
                        });
        graph2.find(Node.ANY, RDFS.domain.asNode(), NodeFactory.createURI(classURI))
                .forEachRemaining(
                        triple -> {
                            if (graph2.contains(
                                    triple.getSubject(),
                                    CIMS.stereotype.asNode(),
                                    CIMStereotypes.attribute.asNode())) {
                                attributes.add(triple.getSubject().toString());
                            }
                        });

        return attributes;
    }

    /**
     * Retrieves all associations of a class from either of the two input graphs. Fetches only one
     * direction of the association, as the other direction is compared in the other class.
     *
     * @param graph1 The first graph to search for associations.
     * @param graph2 The second graph to search for associations.
     * @param classURI The URI of the class to search for associations.
     * @return A set of association URIs associated with the class.
     */
    private HashSet<String> getAssociations(Graph graph1, Graph graph2, String classURI) {
        var associations = new HashSet<String>();
        graph1.find(Node.ANY, CIMS.associationUsed.asNode(), Node.ANY)
                .forEachRemaining(
                        triple -> {
                            if (graph1.contains(
                                    triple.getSubject(),
                                    RDFS.domain.asNode(),
                                    NodeFactory.createURI(classURI))) {
                                associations.add(triple.getSubject().toString());
                            }
                        });
        graph2.find(Node.ANY, CIMS.associationUsed.asNode(), Node.ANY)
                .forEachRemaining(
                        triple -> {
                            if (graph2.contains(
                                    triple.getSubject(),
                                    RDFS.domain.asNode(),
                                    NodeFactory.createURI(classURI))) {
                                associations.add(triple.getSubject().toString());
                            }
                        });
        return associations;
    }

    /**
     * Retrieves all enum entries belonging to a class from either of the two input graphs.
     *
     * @param graph1 The first graph to search for enum entries.
     * @param graph2 The second graph to search for enum entries.
     * @param classURI The URI of the class to search for enum entries.
     * @return A set of enum entry URIs associated with the class.
     */
    private HashSet<String> getEnumEntries(Graph graph1, Graph graph2, String classURI) {
        var enumEntries = new HashSet<String>();
        graph1.find(Node.ANY, RDF.type.asNode(), NodeFactory.createURI(classURI))
                .forEachRemaining(triple -> enumEntries.add(triple.getSubject().toString()));
        graph2.find(Node.ANY, RDF.type.asNode(), NodeFactory.createURI(classURI))
                .forEachRemaining(triple -> enumEntries.add(triple.getSubject().toString()));
        return enumEntries;
    }
}
