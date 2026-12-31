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

package org.rdfarchitect.shacl.profile;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.vocabulary.DCAT;
import org.apache.jena.vocabulary.DCTerms;
import org.apache.jena.vocabulary.OWL2;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.rdf.resources.PROF;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/** Reads the profiles a PROF file describes. Never follows an IRI the file names. */
@UtilityClass
public class ProfileReader {

    /**
     * The most links to resources and artifacts a file may hold. The files of a whole release hold
     * a few hundred. Many profiles sharing many artifacts would multiply a small file into a huge
     * answer.
     */
    static final int MAX_LINKS = 10_000;

    private static final int MAX_TOKEN_LENGTH = 60;

    private static final List<Property> TOKEN_PROPERTIES =
            List.of(PROF.hasToken, DCAT.keyword, DCTerms.title, RDFS.label);

    /** The roles of the resources that are constraints files, by the name shown for them. */
    private static final Map<String, Node> FILE_ROLES =
            Map.of(
                    "constraints", PROF.constraints.asNode(),
                    "validation", PROF.validation.asNode());

    private record ProfileResource(
            boolean isVocabulary, Set<String> roles, Set<String> artifactNames) {}

    /**
     * Reads the profiles of a graph.
     *
     * @param graph the graph of a constraints file
     * @return the profiles that name at least one resource, none if the graph holds more than
     *     {@link #MAX_LINKS} links
     */
    public List<Profile> read(Graph graph) {
        var resources = new HashMap<Node, ProfileResource>();
        var profiles = new ArrayList<Profile>();
        var links = 0;
        for (var subject :
                graph.find(Node.ANY, RDF.type.asNode(), PROF.profile.asNode())
                        .mapWith(Triple::getSubject)
                        .toList()) {
            var versionIris = new TreeSet<String>();
            objects(graph, subject, OWL2.versionIRI)
                    .map(ProfileReader::text)
                    .filter(Objects::nonNull)
                    .forEach(versionIris::add);
            var rolesByFileName = new TreeMap<String, Set<String>>();
            var resourceNodes = objects(graph, subject, PROF.hasResource).toList();
            for (var node : resourceNodes) {
                var resource = resources.computeIfAbsent(node, _ -> resource(graph, node));
                links += 1 + resource.artifactNames().size();
                if (links > MAX_LINKS) {
                    return List.of();
                }
                if (resource.isVocabulary() && node.isURI()) {
                    versionIris.add(node.getURI());
                }
                if (!resource.roles().isEmpty()) {
                    resource.artifactNames()
                            .forEach(
                                    name ->
                                            rolesByFileName
                                                    .computeIfAbsent(name, _ -> new TreeSet<>())
                                                    .addAll(resource.roles()));
                }
            }
            if (!resourceNodes.isEmpty()) {
                profiles.add(new Profile(token(graph, subject), versionIris, rolesByFileName));
            }
        }
        return profiles;
    }

    private ProfileResource resource(Graph graph, Node node) {
        var roles = new TreeSet<String>();
        FILE_ROLES.forEach(
                (name, role) -> {
                    if (graph.contains(node, PROF.hasRole.asNode(), role)) {
                        roles.add(name);
                    }
                });
        var artifactNames = new TreeSet<String>();
        objects(graph, node, PROF.hasArtifact)
                .map(ProfileReader::fileName)
                .filter(name -> name != null && !name.isBlank())
                .forEach(artifactNames::add);
        return new ProfileResource(
                graph.contains(node, PROF.hasRole.asNode(), PROF.vocabulary.asNode()),
                roles,
                artifactNames);
    }

    private String token(Graph graph, Node profile) {
        return TOKEN_PROPERTIES.stream()
                .flatMap(
                        property ->
                                objects(graph, profile, property)
                                        .map(ProfileReader::text)
                                        .filter(text -> text != null && !text.isBlank())
                                        .sorted()
                                        .limit(1))
                .findFirst()
                .map(String::strip)
                .map(text -> text.substring(0, Math.min(text.length(), MAX_TOKEN_LENGTH)))
                .orElse(null);
    }

    private Stream<Node> objects(Graph graph, Node subject, Property property) {
        return graph
                .find(subject, property.asNode(), Node.ANY)
                .mapWith(Triple::getObject)
                .toList()
                .stream();
    }

    /**
     * Returns the last path segment of an artifact, {@code null} for a blank node. Only an IRI has
     * a query and a fragment to leave out; in a literal, {@code ?} and {@code #} belong to the
     * name.
     */
    private String fileName(Node artifact) {
        var text = text(artifact);
        if (text == null) {
            return null;
        }
        var path = artifact.isURI() ? text.split("[?#]", 2)[0] : text;
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** Returns the IRI or the literal text of a node, {@code null} for a blank node. */
    private String text(Node node) {
        if (node.isURI()) {
            return node.getURI();
        }
        return node.isLiteral() ? node.getLiteralLexicalForm() : null;
    }
}
