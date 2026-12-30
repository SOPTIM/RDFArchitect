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

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@UtilityClass
public class CIMResourceUtils {

    public boolean containsClass(Graph graph, URI uri) {
        return graph.contains(uri.toNode(), RDF.type.asNode(), RDFS.Class.asNode());
    }

    public boolean containsPackage(Graph graph, URI uri) {
        return graph.contains(uri.toNode(), RDF.type.asNode(), CIMS.classCategory.asNode());
    }

    /**
     * Finds the uuid of an external package: an IRI that classes reference with {@code
     * cims:belongsToCategory} and that has no other properties than its uuid.
     *
     * @param graph The graph to search in.
     * @param uri The IRI of the package.
     * @return The uuid of the external package, or empty if the IRI is no external package.
     */
    public Optional<UUID> findExternalPackageUuid(Graph graph, URI uri) {
        var node = uri.toNode();
        if (!graph.contains(node, RDFA.uuid.asNode(), Node.ANY)
                || !graph.contains(Node.ANY, CIMS.belongsToCategory.asNode(), node)) {
            return Optional.empty();
        }
        var resource = ModelFactory.createModelForGraph(graph).wrapAsResource(node);
        if (!isExternalResource(resource)) {
            return Optional.empty();
        }
        return Optional.of(findUuidForResource(resource));
    }

    /**
     * Checks whether a resource is external/referenced only. In our model this would mean it only
     * has a {@link RDFA uuid} property, but no other properties.
     *
     * @param resource The resource to check for.
     * @return True if the resource is an external resource, false otherwise.
     */
    public boolean isExternalResource(Resource resource) {
        return !resource.listProperties()
                .filterDrop(stmt -> stmt.getPredicate().equals(RDFA.uuid))
                .hasNext();
    }

    /**
     * Sorts resources by their URI.
     *
     * @param resources The resources to sort.
     * @return The resources in ascending order of their URI.
     */
    public List<Resource> sortByUri(List<Resource> resources) {
        return resources.stream()
                .sorted(Comparator.comparing(resource -> String.valueOf(resource.getURI())))
                .toList();
    }

    /**
     * Finds the uuid of a resource.
     *
     * @param resource The resource to find the uuid for.
     * @return The uuid of the resource.
     */
    public UUID findUuidForResource(Resource resource) {
        if (!resource.hasProperty(RDFA.uuid)) {
            throw new IllegalStateException("Resource " + resource + " does not have a UUID.");
        }
        return UUID.fromString(resource.getProperty(RDFA.uuid).getString());
    }

    public Resource findResourceForUuid(Graph graph, UUID uuid) {
        var model = ModelFactory.createModelForGraph(graph);
        var results = model.listSubjectsWithProperty(RDFA.uuid, uuid.toString()).toList();
        if (results.isEmpty()) {
            throw new IllegalStateException("No resource with UUID " + uuid + " found in graph.");
        }
        if (results.size() > 1) {
            throw new IllegalStateException(
                    "Multiple resources with UUID " + uuid + " found in graph.");
        }
        return results.getFirst();
    }

    /**
     * Finds a class that is about to be saved. A deleted class that is still referenced keeps its
     * uuid, but not its type.
     *
     * @param graph The graph to search in.
     * @param uuid The uuid of the class.
     * @return The class.
     * @throws ResourceConflictException if the graph does not define the class (any more).
     */
    public Resource findClassToSave(Graph graph, UUID uuid) {
        return ModelFactory.createModelForGraph(graph)
                .listSubjectsWithProperty(RDFA.uuid, uuid.toString())
                .filterKeep(resource -> resource.hasProperty(RDF.type, RDFS.Class))
                .nextOptional()
                .orElseThrow(
                        () ->
                                new ResourceConflictException(
                                        "The class no longer exists in the schema. It may have"
                                                + " been deleted in the meantime."));
    }

    public Resource findResourceForUri(Graph graph, String uri) {
        var model = ModelFactory.createModelForGraph(graph);
        var resource = model.getResource(uri);
        if (!resource.listProperties().hasNext()) {
            throw new IllegalStateException("No resource with URI " + uri + " found in graph.");
        }
        return resource;
    }

    public String findLabelForResource(Resource resource) {
        if (!resource.hasProperty(RDFS.label)) {
            throw new IllegalStateException("Resource " + resource + " does not have a label.");
        }
        return resource.getProperty(RDFS.label).getString();
    }
}
