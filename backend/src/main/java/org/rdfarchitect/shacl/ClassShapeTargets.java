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
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the ontology says about a class for finding its shapes in SHACL graphs: its IRI, its
 * superclasses, and the attributes and associations of each. Read from the ontology once and used
 * for every SHACL graph, so that the work on the ontology does not grow with the number of graphs.
 *
 * @param target the class
 * @param superClasses its superclasses, the nearest first
 */
public record ClassShapeTargets(Target target, List<Target> superClasses) {

    /**
     * A class with the properties whose shapes belong to it.
     *
     * @param uuid the uuid of the class
     * @param uri the IRI of the class
     * @param attributes the IRIs of its attributes
     * @param associations its associations
     * @param superClassLabels the labels of its superclasses
     */
    public record Target(
            UUID uuid,
            String uri,
            List<String> attributes,
            List<Association> associations,
            Set<String> superClassLabels) {}

    /**
     * An association with the properties whose {@code sh:inversePath} reaches it.
     *
     * @param uri the IRI of the association
     * @param inverseProperties the IRIs of the properties that name it as {@code
     *     cims:inverseRoleName}
     */
    public record Association(String uri, Set<String> inverseProperties) {}

    /**
     * Reads a class, its superclasses and their properties from the ontology.
     *
     * @param ontology the schema the class belongs to
     * @param classUUID the uuid of the class
     * @return what the shapes of the class can refer to
     * @throws java.util.NoSuchElementException if the ontology has no class with this uuid
     */
    public static ClassShapeTargets of(Model ontology, UUID classUUID) {
        var classResource =
                ontology.listSubjectsWithProperty(RDFA.uuid, classUUID.toString()).next();
        var superClasses =
                superClassesOf(classResource).stream()
                        .filter(superClass -> superClass.hasProperty(RDFA.uuid))
                        .map(ClassShapeTargets::targetOf)
                        .toList();
        return new ClassShapeTargets(targetOf(classResource), superClasses);
    }

    /**
     * Returns the properties that name a property as their {@code cims:inverseRoleName}.
     *
     * @param ontology the schema the property belongs to
     * @param propertyUri the IRI of the property
     * @return the IRIs of these properties
     */
    public static Set<String> inversePropertiesOf(Model ontology, String propertyUri) {
        var inverse = new LinkedHashSet<String>();
        ontology.listSubjectsWithProperty(
                        CIMS.inverseRoleName, ontology.createResource(propertyUri))
                .filterKeep(Resource::isURIResource)
                .forEach(property -> inverse.add(property.getURI()));
        return inverse;
    }

    private static Target targetOf(Resource classResource) {
        var ontology = classResource.getModel();
        var properties =
                ontology
                        .listSubjectsWithProperty(RDFS.domain, classResource)
                        .filterKeep(
                                property ->
                                        property.isURIResource()
                                                && property.hasProperty(RDF.type, RDF.Property))
                        .toList()
                        .stream()
                        .sorted(Comparator.comparing(Resource::getURI))
                        .toList();
        var attributes =
                properties.stream()
                        .filter(
                                property ->
                                        property.hasProperty(
                                                CIMS.stereotype, CIMStereotypes.attribute))
                        .map(Resource::getURI)
                        .toList();
        var associations =
                properties.stream()
                        .filter(
                                property ->
                                        !property.hasProperty(
                                                CIMS.stereotype, CIMStereotypes.attribute))
                        .filter(property -> property.hasProperty(CIMS.inverseRoleName))
                        .map(
                                property ->
                                        new Association(
                                                property.getURI(),
                                                inversePropertiesOf(ontology, property.getURI())))
                        .toList();
        var superClassLabels = new LinkedHashSet<String>();
        superClassesOf(classResource)
                .forEach(superClass -> superClassLabels.addAll(labelsOf(superClass)));
        return new Target(
                UUID.fromString(classResource.getProperty(RDFA.uuid).getString()),
                classResource.getURI(),
                attributes,
                associations,
                superClassLabels);
    }

    /** The superclasses of a class, all levels up, the nearest first. */
    private static List<Resource> superClassesOf(Resource classResource) {
        var found = new LinkedHashSet<Resource>();
        var queue = new ArrayDeque<Resource>(List.of(classResource));
        while (!queue.isEmpty()) {
            classResource
                    .getModel()
                    .listObjectsOfProperty(queue.pop(), RDFS.subClassOf)
                    .filterKeep(RDFNode::isURIResource)
                    .mapWith(RDFNode::asResource)
                    .toList()
                    .stream()
                    .sorted(Comparator.comparing(Resource::getURI))
                    .filter(found::add)
                    .forEach(queue::add);
        }
        return List.copyOf(found);
    }

    private static List<String> labelsOf(Resource classResource) {
        return classResource.listProperties(RDFS.label).toList().stream()
                .map(statement -> statement.getObject())
                .filter(RDFNode::isLiteral)
                .map(label -> label.asLiteral().getLexicalForm())
                .toList();
    }
}
