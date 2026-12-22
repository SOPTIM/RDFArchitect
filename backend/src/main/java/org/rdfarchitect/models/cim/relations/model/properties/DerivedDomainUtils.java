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
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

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
                .filterKeep(DerivedDomainUtils::hasDerivedDomain)
                .toList()
                .forEach(
                        property ->
                                listIncludedClasses(property).stream()
                                        .filter(other -> !other.equals(classResource))
                                        .findFirst()
                                        .ifPresent(other -> setDerivedDomain(property, other)));
    }

    /**
     * Returns the statements about the classes of a property that the editor does not show and that
     * have to be written again when it rewrites the property. If the property gets another domain,
     * that class takes the place of the derived one.
     *
     * @param graph the schema before the property is rewritten
     * @param uuid the UUID of the property
     * @param newUri the IRI the property is written under
     * @param newDomain the domain the property is written with
     * @return the statements, empty if the property has no {@code schema:domainIncludes}
     */
    public List<Triple> listStatementsToKeep(Graph graph, UUID uuid, Node newUri, Node newDomain) {
        var statements = new ArrayList<Triple>();
        ModelFactory.createModelForGraph(graph)
                .listSubjectsWithProperty(RDFA.uuid, uuid.toString())
                .forEach(
                        property -> {
                            var isDerived = hasDerivedDomain(property);
                            var oldDomain = property.getPropertyResourceValue(RDFS.domain);
                            for (var predicate : SchemaOrg.domainIncludes) {
                                property.listProperties(predicate)
                                        .mapWith(statement -> statement.getObject())
                                        .mapWith(
                                                included ->
                                                        isDerived && included.equals(oldDomain)
                                                                ? newDomain
                                                                : included.asNode())
                                        .forEach(
                                                included ->
                                                        statements.add(
                                                                Triple.create(
                                                                        newUri,
                                                                        predicate.asNode(),
                                                                        included)));
                            }
                            if (isDerived) {
                                statements.add(
                                        Triple.create(
                                                newUri, RDFA.derivedDomain.asNode(), newDomain));
                            }
                        });
        return statements;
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
