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

package org.rdfarchitect.shacl;

import org.apache.jena.query.QueryExecutionFactory;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.shacl.vocabulary.SHACLM;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.shacl.dto.PropertyShape;
import org.rdfarchitect.shacl.dto.PropertyShapesWrapper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Assigns the property shapes of one SHACL graph to a class and its superclasses. Reads only the
 * SHACL graph: what the ontology says about the class comes in as {@link ClassShapeTargets}, read
 * once for all graphs.
 */
@SuppressWarnings("java:S1192")
public class PropertyShapeToClassAssigner {

    private final Model shaclModel;

    private final ClassShapeTargets targets;

    private final SHACLShapesFetcher fetcher;

    /** The terms the graph's paths name: as {@code sh:path}, in a list, or as an inverse path. */
    private final Set<String> pathTerms = new HashSet<>();

    private final Set<String> inversePathTerms = new HashSet<>();

    public PropertyShapeToClassAssigner(Model shaclModel, ClassShapeTargets targets) {
        this.shaclModel = shaclModel;
        this.targets = targets;
        this.fetcher = new SHACLShapesFetcher(shaclModel);
        collectUris(shaclModel.listObjectsOfProperty(SHACLM.path).toList(), pathTerms);
        collectUris(shaclModel.listObjectsOfProperty(RDF.first).toList(), pathTerms);
        collectUris(
                shaclModel.listObjectsOfProperty(SHACLM.inversePath).toList(), inversePathTerms);
    }

    /**
     * Returns the property shapes of the class, grouped by property.
     *
     * @return the groups, sorted by the order of their first shape, then by label
     */
    public List<PropertyShapesWrapper> getPropertyShapes() {
        return getPropertyShapes(targets.target());
    }

    /**
     * Returns the property shapes of the superclasses of the class, grouped by property.
     *
     * @return the groups of each superclass, the nearest superclass first
     */
    public List<PropertyShapesWrapper> getDerivedPropertyShapes() {
        var propertyShapes = new ArrayList<PropertyShapesWrapper>();
        for (var superClass : targets.superClasses()) {
            propertyShapes.addAll(getPropertyShapes(superClass));
        }
        return propertyShapes;
    }

    private List<PropertyShapesWrapper> getPropertyShapes(ClassShapeTargets.Target target) {
        var resultList = new ArrayList<PropertyShapesWrapper>();
        for (var attribute : target.attributes()) {
            addPropertyGroup(target, "attribute", attribute, Set.of(), resultList);
        }
        for (var association : target.associations()) {
            addPropertyGroup(
                    target,
                    "association",
                    association.uri(),
                    association.inverseProperties(),
                    resultList);
        }
        resultList.addAll(getSparqlConstraints(target));
        addRemainingPropertyShapes(target, resultList);

        resultList.sort(Comparator.comparing(PropertyShapesWrapper::getLabel));
        resultList.sort(
                Comparator.comparing(
                        propertyShapesWrapper -> {
                            if (propertyShapesWrapper.getPropertyShapes().isEmpty()) {
                                return 0.0;
                            }
                            return propertyShapesWrapper.getPropertyShapes().getFirst().getOrder();
                        }));
        return resultList;
    }

    /** Adds the group of a property if the graph has shapes for it, as its property view does. */
    private void addPropertyGroup(
            ClassShapeTargets.Target target,
            String propertyType,
            String propertyUri,
            Collection<String> inverseProperties,
            List<PropertyShapesWrapper> groups) {
        if (!pathTerms.contains(propertyUri)
                && inverseProperties.stream().noneMatch(inversePathTerms::contains)) {
            return;
        }
        var shapes = fetcher.getPropertyShapesOfProperty(propertyUri, inverseProperties);
        if (shapes.isEmpty()) {
            return;
        }
        groups.add(
                PropertyShapesWrapper.builder()
                        .domain(target.uuid())
                        .propertyType(propertyType)
                        .label(new URI(propertyUri).getSuffix())
                        .propertyShapes(shapes)
                        .build());
    }

    private List<PropertyShapesWrapper> getSparqlConstraints(ClassShapeTargets.Target target) {
        var query =
                """
                PREFIX  rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
                PREFIX  sh:   <http://www.w3.org/ns/shacl#>

                SELECT DISTINCT ?PropertyShape
                WHERE {
                    ?NodeShape      sh:targetClass <CLASS_URI>;
                                    rdf:type sh:NodeShape;
                                    sh:property ?PropertyShape.
                    ?PropertyShape  rdf:type sh:PropertyShape;
                                    sh:sparql ?sparql.
                }
                """
                        .replace("CLASS_URI", target.uri());
        try (var quexec = QueryExecutionFactory.create(query, shaclModel)) {
            var results = quexec.execSelect();
            var propertyShapes = new ArrayList<PropertyShapesWrapper>();
            while (results.hasNext()) {
                var propertyShape = results.next().getResource("?PropertyShape");
                var propertyShapeWrapper =
                        PropertyShapesWrapper.builder()
                                .domain(target.uuid())
                                .propertyType("sparql")
                                .label(labelOf(propertyShape))
                                .propertyShapes(
                                        new ArrayList<>(
                                                List.of(fetcher.getPropertyShape(propertyShape))))
                                .build();
                propertyShapes.add(propertyShapeWrapper);
            }
            return propertyShapes;
        }
    }

    /**
     * Adds the property shapes of the node shapes targeting the class that no group holds yet,
     * except those named after a superclass.
     *
     * @param target the class
     * @param propertyShapesWrapperList the list of known property shapes
     */
    private void addRemainingPropertyShapes(
            ClassShapeTargets.Target target,
            List<PropertyShapesWrapper> propertyShapesWrapperList) {
        var knownShapes =
                propertyShapesWrapperList.stream()
                        .flatMap(wrapper -> wrapper.getPropertyShapes().stream())
                        .map(PropertyShape::getId)
                        .collect(Collectors.toSet());
        var query =
                """
                PREFIX  sh:   <http://www.w3.org/ns/shacl#>

                SELECT DISTINCT ?propertyShape
                WHERE {
                    ?NodeShape  sh:targetClass <CLASS_URI>;
                                sh:property ?propertyShape.
                }
                """
                        .replace("CLASS_URI", target.uri());
        try (var qexec = QueryExecutionFactory.create(query, shaclModel)) {
            var results = qexec.execSelect();
            while (results.hasNext()) {
                var propertyShape = results.next().getResource("propertyShape");
                if (knownShapes.contains(propertyShape.toString())) {
                    continue;
                }
                var label = labelOf(propertyShape);
                if (target.superClassLabels().stream().anyMatch(label::startsWith)) {
                    continue;
                }
                var propertyShapeWrapper =
                        PropertyShapesWrapper.builder()
                                .domain(target.uuid())
                                .propertyType("other")
                                .label(label)
                                .propertyShapes(
                                        new ArrayList<>(
                                                List.of(fetcher.getPropertyShape(propertyShape))))
                                .build();
                propertyShapesWrapperList.add(propertyShapeWrapper);
            }
        }
    }

    /**
     * Returns the name a shape is shown under: its local name, or for a blank node the local name
     * of its path, or "anonymous shape" for a path that is no IRI.
     */
    private String labelOf(Resource shape) {
        if (shape.isURIResource()) {
            return new URI(shape.getURI()).getSuffix();
        }
        var path = shape.inModel(shaclModel).getPropertyResourceValue(SHACLM.path);
        return path != null && path.isURIResource()
                ? new URI(path.getURI()).getSuffix()
                : "anonymous shape";
    }

    private static void collectUris(List<RDFNode> nodes, Set<String> uris) {
        nodes.stream()
                .filter(RDFNode::isURIResource)
                .forEach(node -> uris.add(node.asResource().getURI()));
    }
}
