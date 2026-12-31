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

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.shacl.vocabulary.SHACLM;
import org.apache.jena.vocabulary.RDF;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.shacl.dto.PropertyShapesWrapper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Assigns the property shapes of one SHACL graph to a class and its superclasses. Reads only the
 * SHACL graph: what the ontology says about the class comes in as {@link ClassShapeTargets}, read
 * once for all graphs.
 */
@SuppressWarnings("java:S1192")
public class PropertyShapeToClassAssigner {

    private final Model shaclModel;

    /** The groups of the class, then those of each superclass, the nearest first. */
    private final List<List<PropertyShapesWrapper>> groupsByClass;

    private final SHACLShapesFetcher fetcher;

    /** The terms the graph's paths name: as {@code sh:path}, in a list, or as an inverse path. */
    private final Set<String> pathTerms = new HashSet<>();

    private final Set<String> inversePathTerms = new HashSet<>();

    public PropertyShapeToClassAssigner(Model shaclModel, ClassShapeTargets targets) {
        this.shaclModel = shaclModel;
        this.fetcher = new SHACLShapesFetcher(shaclModel);
        collectUris(shaclModel.listObjectsOfProperty(SHACLM.path).toList(), pathTerms);
        collectUris(shaclModel.listObjectsOfProperty(RDF.first).toList(), pathTerms);
        collectUris(
                shaclModel.listObjectsOfProperty(SHACLM.inversePath).toList(), inversePathTerms);
        var classes = new ArrayList<ClassShapeTargets.Target>();
        classes.add(targets.target());
        classes.addAll(targets.superClasses());
        this.groupsByClass = groupsOf(classes);
    }

    /**
     * Returns the property shapes of the class, grouped by property.
     *
     * @return the groups, sorted by the lowest order of their shapes, then by label
     */
    public List<PropertyShapesWrapper> getPropertyShapes() {
        return groupsByClass.getFirst();
    }

    /**
     * Returns the property shapes of the superclasses of the class, grouped by property.
     *
     * @return the groups of each superclass, the nearest superclass first
     */
    public List<PropertyShapesWrapper> getDerivedPropertyShapes() {
        return groupsByClass.stream().skip(1).flatMap(List::stream).toList();
    }

    /**
     * Returns the sorted groups of each class. A property shape that belongs to no property of the
     * classes is listed once, with the last class that has it.
     */
    private List<List<PropertyShapesWrapper>> groupsOf(List<ClassShapeTargets.Target> classes) {
        var result = classes.stream().map(this::propertyGroupsOf).toList();
        var listed = new HashSet<String>();
        result.stream()
                .flatMap(List::stream)
                .flatMap(group -> group.getPropertyShapes().stream())
                .forEach(shape -> listed.add(shape.getId()));
        for (var i = classes.size() - 1; i >= 0; i--) {
            var ofClass = result.get(i);
            addRemainingPropertyShapes(classes.get(i), ofClass, listed);
            ofClass.sort(Comparator.comparing(PropertyShapesWrapper::getLabel));
            ofClass.sort(
                    Comparator.comparing(group -> group.getPropertyShapes().getFirst().getOrder()));
        }
        return result;
    }

    private List<PropertyShapesWrapper> propertyGroupsOf(ClassShapeTargets.Target target) {
        var propertyGroups = new ArrayList<PropertyShapesWrapper>();
        for (var attribute : target.attributes()) {
            addPropertyGroup(target, "attribute", attribute, Set.of(), propertyGroups);
        }
        for (var association : target.associations()) {
            addPropertyGroup(
                    target,
                    "association",
                    association.uri(),
                    association.inverseProperties(),
                    propertyGroups);
        }
        return propertyGroups;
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

    /**
     * Returns the {@code sh:property} shapes with a constraint of the node shapes with {@code
     * sh:targetClass} of the class.
     */
    private Set<Resource> propertyShapesOf(ClassShapeTargets.Target target) {
        var shapes = new LinkedHashSet<Resource>();
        shaclModel
                .listSubjectsWithProperty(
                        SHACLM.targetClass, shaclModel.createResource(target.uri()))
                .forEach(
                        node ->
                                node.listProperties(SHACLM.property)
                                        .filterKeep(property -> property.getObject().isResource())
                                        .mapWith(property -> property.getResource())
                                        .filterDrop(SHACLShapesFetcher::holdsOnlyAPath)
                                        .forEach(shapes::add));
        return shapes;
    }

    /**
     * Adds a group for each property shape of the node shapes targeting the class that is not
     * listed yet.
     *
     * @param target the class
     * @param groups the groups of the class
     * @param listed the ids of the shapes listed so far, for any class
     */
    private void addRemainingPropertyShapes(
            ClassShapeTargets.Target target,
            List<PropertyShapesWrapper> groups,
            Set<String> listed) {
        for (var shape : propertyShapesOf(target)) {
            if (!listed.add(shape.toString())) {
                continue;
            }
            groups.add(
                    PropertyShapesWrapper.builder()
                            .domain(target.uuid())
                            .propertyType(shape.hasProperty(SHACLM.sparql) ? "sparql" : "other")
                            .label(labelOf(shape))
                            .propertyShapes(
                                    new ArrayList<>(List.of(fetcher.getPropertyShape(shape))))
                            .build());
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
