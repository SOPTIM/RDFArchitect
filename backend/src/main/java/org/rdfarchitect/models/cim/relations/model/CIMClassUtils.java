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

package org.rdfarchitect.models.cim.relations.model;

import lombok.experimental.UtilityClass;

import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

@UtilityClass
public class CIMClassUtils {

    /**
     * Finds all deriving classes to a given class
     *
     * @param classResource the class resource to find deriving classes for
     * @return a set of classes that derive from the given class
     */
    public Set<Resource> findDerivingClasses(Resource classResource) {
        var queue = new LinkedList<Resource>();
        var uniqueClassUriSet = new HashSet<Resource>();
        queue.add(classResource);
        while (!queue.isEmpty()) {
            var current = queue.pop();
            var directlyDerivingClassUris = listDirectlyDerivingClasses(current);
            for (var derivingClassUri : directlyDerivingClassUris) {
                if (uniqueClassUriSet.add(derivingClassUri)) {
                    queue.add(derivingClassUri);
                }
            }
        }
        return uniqueClassUriSet;
    }

    /**
     * Lists all directly deriving classes as a list.
     *
     * @param classResource class resource to find deriving classes for
     * @return a list of directly deriving classes
     */
    public List<Resource> listDirectlyDerivingClasses(Resource classResource) {
        return classResource
                .getModel()
                .listSubjectsWithProperty(RDFS.subClassOf, classResource)
                .toList();
    }

    /**
     * returns all superClasses of a specified class, closest first. Superclasses at the same
     * distance are ordered by their URI.
     *
     * @param classResource the class to find superClasses for
     * @return a set of all superClasses of the specified class
     */
    public Set<Resource> listSuperClasses(Resource classResource) {
        var classes = new LinkedHashSet<Resource>();
        var level = List.of(classResource);
        while (!level.isEmpty()) {
            level =
                    CIMResourceUtils.sortByUri(
                            level.stream()
                                    .flatMap(cls -> findDirectSuperClasses(cls).stream())
                                    .filter(superClass -> !classes.contains(superClass))
                                    .distinct()
                                    .toList());
            classes.addAll(level);
        }
        return classes;
    }

    /**
     * Finds all direct super classes of a given class URI.
     *
     * @param classResource the class resource to find direct super classes for
     * @return the direct super classes, ordered by their URI
     */
    public List<Resource> findDirectSuperClasses(Resource classResource) {
        var ontology = classResource.getModel();
        return CIMResourceUtils.sortByUri(
                ontology.listObjectsOfProperty(classResource, RDFS.subClassOf)
                        .mapWith(RDFNode::asResource)
                        .toList());
    }

    /**
     * List all properties belonging to a specified class. Even those through inheritance
     *
     * @param classResource the class
     * @return a set of Resources
     */
    public Set<Resource> listAllProperties(Resource classResource) {
        var ontology = classResource.getModel();
        var properties = ontology.listSubjectsWithProperty(RDFS.domain, classResource).toSet();
        var classes = CIMClassUtils.listSuperClasses(classResource);
        classes.add(classResource); // include the class itself
        classes.forEach(
                superClass ->
                        properties.addAll(
                                ontology.listSubjectsWithProperty(RDFS.domain, superClass)
                                        .toSet()));
        return properties;
    }

    /**
     * Lists all direct properties of a specified class.
     *
     * @param classResource the class
     * @return a set of Resources
     */
    public Set<Resource> listDirectProperties(Resource classResource) {
        var ontology = classResource.getModel();
        return ontology.listSubjectsWithProperty(RDFS.domain, classResource).toSet();
    }

    /**
     * Checks whether a class is instantiable.
     *
     * @param classResource the class resource to check
     * @return true if the class is instantiable, false otherwise
     */
    public boolean isInstantiableClass(Resource classResource) {
        // check if the classResource is a valid resource
        if (classResource == null || !classResource.isURIResource()) {
            return false;
        }
        return classResource.hasProperty(RDF.type, RDFS.Class)
                && // is a class
                classResource.hasProperty(CIMS.stereotype, CIMStereotypes.concrete)
                && // is concrete
                !classResource.hasProperty(CIMS.stereotype, CIMStereotypes.enumeration)
                && // not an enumeration
                !classResource.hasProperty(
                        CIMS.stereotype, CIMStereotypes.cimDataType); // not a CIM datatype
    }

    /**
     * Checks whether a class has the stereotype {@code Compound}.
     *
     * @param classResource the class resource to check
     * @return true if the class is a compound class, false otherwise
     */
    public boolean isCompoundClass(Resource classResource) {
        return classResource != null
                && classResource.isURIResource()
                && classResource.hasProperty(RDF.type, RDFS.Class)
                && classResource.hasProperty(CIMS.stereotype, CIMStereotypes.compound);
    }

    /**
     * Checks whether a class has the stereotype {@code rdf}, such as the {@code Statements} of a
     * difference model header. RDF/XML parsers read its values, written with {@code
     * rdf:parseType="Statements"}, as {@code rdf:XMLLiteral}.
     *
     * @param classResource the class resource to check
     * @return true if the class has the stereotype {@code rdf}, false otherwise
     */
    public boolean isStatementsClass(Resource classResource) {
        return classResource != null
                && classResource.hasProperty(CIMS.stereotype, CIMStereotypes.rdf);
    }
}
