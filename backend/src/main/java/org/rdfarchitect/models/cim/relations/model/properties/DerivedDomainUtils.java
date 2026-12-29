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

package org.rdfarchitect.models.cim.relations.model.properties;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;
import org.rdfarchitect.models.cim.relations.model.CIMClassUtils;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Assigns a class to properties that name their classes only through {@code schema:domainIncludes}.
 *
 * <p>The editor finds the class of a property through a single {@code rdfs:domain}. Such a property
 * gets one, marked with {@link RDFA#derivedDomain}, so that it can be left out again on export. The
 * {@code schema:domainIncludes} statements stay as they are.
 */
@UtilityClass
public class DerivedDomainUtils {

    /**
     * Derives the {@code rdfs:domain} of every property that has only {@code
     * schema:domainIncludes}. With several classes, the first one by IRI is taken. Properties
     * without a class in the schema, or without a datatype or target, stay as they are.
     *
     * @param model the schema to change
     */
    public void deriveDomains(Model model) {
        listPropertiesWithDomainIncludes(model).stream()
                .filter(property -> !property.hasProperty(RDFS.domain))
                .filter(DerivedDomainUtils::hasDatatypeOrTarget)
                .forEach(
                        property ->
                                listIncludedClasses(property).stream()
                                        .findFirst()
                                        .ifPresent(domain -> setDerivedDomain(property, domain)));
    }

    /**
     * Removes every derived {@code rdfs:domain} together with its marker.
     *
     * @param graph the schema to change
     */
    public void removeDerivedDomains(Graph graph) {
        ModelFactory.createModelForGraph(graph)
                .listSubjectsWithProperty(RDFA.derivedDomain)
                .toList()
                .forEach(property -> property.removeAll(RDFS.domain).removeAll(RDFA.derivedDomain));
    }

    /**
     * Turns every derived {@code rdfs:domain} into a stated one by removing its marker.
     *
     * @param graph the schema to change
     */
    public void removeMarkers(Graph graph) {
        ModelFactory.createModelForGraph(graph).removeAll(null, RDFA.derivedDomain, null);
    }

    /**
     * Checks whether a triple is only used internally and not part of the schema: a UUID, a derived
     * {@code rdfs:domain} or its marker.
     *
     * @param triple the triple to check
     * @param graph the graph that contains the triple
     * @return true if it is internal, otherwise false
     */
    public boolean isInternal(Triple triple, Graph graph) {
        return RDFA.isInternal(triple.getPredicate())
                || (triple.getPredicate().equals(RDFS.domain.asNode())
                        && graph.contains(
                                triple.getSubject(),
                                RDFA.derivedDomain.asNode(),
                                triple.getObject()));
    }

    /**
     * Moves the properties whose derived domain is the given class to another class they include,
     * so that deleting the class does not delete them. Properties that include no other class of
     * the schema stay.
     *
     * @param classResource the class about to be deleted
     */
    public void moveToOtherIncludedClass(Resource classResource) {
        classResource
                .getModel()
                .listSubjectsWithProperty(RDFS.domain, classResource)
                .toList()
                .forEach(
                        property ->
                                findOtherIncludedClass(property)
                                        .ifPresent(other -> setDerivedDomain(property, other)));
    }

    /**
     * Finds the class a property moves to if its class is deleted.
     *
     * @param property the property
     * @return the class, or empty if the domain of the property is not derived or the property
     *     includes no other class of the schema
     */
    public Optional<Resource> findOtherIncludedClass(Resource property) {
        if (!hasDerivedDomain(property)) {
            return Optional.empty();
        }
        return listIncludedClasses(property).stream()
                .filter(included -> !property.hasProperty(RDFS.domain, included))
                .findFirst();
    }

    /**
     * Derives the domains of an updated schema again, so that a property stays in the class it has
     * in the original schema while it still includes that class.
     *
     * <p>A property that only the updated schema has can be a renamed one. It prefers a class that
     * lost a property. If several classes are left, a superclass comes before its subclasses.
     *
     * @param original the schema before the update
     * @param updated the schema to change
     */
    public void keepDomains(Model original, Model updated) {
        var classesLosingProperties =
                original.listStatements(null, RDFS.domain, (RDFNode) null)
                        .filterDrop(domain -> updated.contains(domain.getSubject(), RDF.type))
                        .mapWith(Statement::getObject)
                        .toSet();
        for (var property : updated.listSubjectsWithProperty(RDFA.derivedDomain).toList()) {
            var oldClasses =
                    original.contains(property, RDF.type)
                            ? original.listObjectsOfProperty(property, RDFS.domain).toSet()
                            : classesLosingProperties;
            var included = listIncludedClasses(property);
            var kept = included.stream().filter(oldClasses::contains).toList();
            findMostGeneral(kept.isEmpty() ? included : kept)
                    .ifPresent(domain -> setDerivedDomain(property, domain));
        }
    }

    private Optional<Resource> findMostGeneral(List<Resource> classes) {
        return classes.stream()
                .filter(cls -> Collections.disjoint(CIMClassUtils.listSuperClasses(cls), classes))
                .findFirst();
    }

    /**
     * Lists the properties with {@code schema:domainIncludes}.
     *
     * @param model the schema
     * @return the properties
     */
    public List<Resource> listPropertiesWithDomainIncludes(Model model) {
        return SchemaOrg.domainIncludes.stream()
                .flatMap(predicate -> model.listSubjectsWithProperty(predicate).toList().stream())
                .filter(
                        property ->
                                property.isURIResource()
                                        && !CIMPropertyUtils.isNotProperty(property))
                .distinct()
                .toList();
    }

    /**
     * Lists the classes a property names through {@code schema:domainIncludes} and that the schema
     * defines.
     *
     * @param property the property
     * @return the classes, sorted by IRI
     */
    public List<Resource> listIncludedClasses(Resource property) {
        return SchemaOrg.domainIncludes.stream()
                .flatMap(predicate -> property.listProperties(predicate).toList().stream())
                .map(statement -> statement.getObject())
                .filter(RDFNode::isURIResource)
                .map(RDFNode::asResource)
                .filter(included -> included.hasProperty(RDF.type, RDFS.Class))
                .distinct()
                .sorted(Comparator.comparing(Resource::getURI))
                .toList();
    }

    /**
     * Checks whether the {@code rdfs:domain} of a property is derived.
     *
     * @param property the property
     * @return true if it is derived, false if the schema states it or there is none
     */
    public boolean hasDerivedDomain(Resource property) {
        return property.hasProperty(RDFA.derivedDomain);
    }

    private void setDerivedDomain(Resource property, Resource domain) {
        property.removeAll(RDFS.domain)
                .removeAll(RDFA.derivedDomain)
                .addProperty(RDFS.domain, domain)
                .addProperty(RDFA.derivedDomain, domain);
    }

    private boolean hasDatatypeOrTarget(Resource property) {
        return property.hasProperty(CIMS.datatype) || property.hasProperty(RDFS.range);
    }
}
