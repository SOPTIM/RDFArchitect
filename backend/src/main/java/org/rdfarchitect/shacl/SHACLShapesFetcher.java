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
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.shacl.vocabulary.SHACL;
import org.apache.jena.shacl.vocabulary.SHACLM;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.rdfarchitect.shacl.dto.NodeShape;
import org.rdfarchitect.shacl.dto.PropertyShape;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class SHACLShapesFetcher {

    private final Model shaclModel;

    public SHACLShapesFetcher(Model shaclModel) {
        this.shaclModel = shaclModel;
    }

    /**
     * Returns the property shapes of a property: every subject of {@code sh:path} whose path is the
     * property, a list holding it, or the inverse of one of the given properties.
     *
     * @param propertyUri the IRI of the property
     * @param inverseProperties the IRIs whose {@code sh:inversePath} reaches the property, see
     *     {@link ClassShapeTargets#inversePropertiesOf}
     * @return the property shapes, each with its triples and order
     */
    public List<PropertyShape> getPropertyShapesOfProperty(
            String propertyUri, Collection<String> inverseProperties) {
        // Every subject of sh:path is a property shape, also without rdf:type sh:PropertyShape.
        var inverseBranch =
                inverseProperties.isEmpty()
                        ? ""
                        : """
                          UNION
                          {
                              ?propertyShape  sh:path [ sh:inversePath ?inverse ].
                              VALUES ?inverse { INVERSE }
                          }
                          """
                                .replace(
                                        "INVERSE",
                                        inverseProperties.stream()
                                                .map(uri -> "<" + uri + ">")
                                                .collect(Collectors.joining(" ")));
        var query =
                """
                PREFIX  rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
                PREFIX  sh:   <http://www.w3.org/ns/shacl#>

                SELECT DISTINCT ?propertyShape
                WHERE {
                    {
                        ?propertyShape  sh:path <PROPERTY_URI>.
                    }
                    UNION
                    {
                        ?propertyShape  sh:path ?list.
                        ?list (rdf:rest*/rdf:first) <PROPERTY_URI>.
                    }
                    INVERSE_BRANCH
                }
                """
                        .replace("INVERSE_BRANCH", inverseBranch)
                        .replace("PROPERTY_URI", propertyUri);
        try (var qexec = QueryExecutionFactory.create(query, shaclModel)) {
            var results = qexec.execSelect();
            var propertyShapes = new ArrayList<PropertyShape>();
            results.forEachRemaining(
                    querySolution -> {
                        var propertyShapesModel = ModelFactory.createDefaultModel();
                        propertyShapesModel.setNsPrefixes(shaclModel);
                        copySHACLShapeToNewModel(
                                shaclModel,
                                propertyShapesModel,
                                querySolution.get("?propertyShape"));
                        var propertyShape =
                                PropertyShape.builder()
                                        .id(querySolution.get("?propertyShape").toString())
                                        .triples(
                                                modelToTtlString(
                                                        propertyShapesModel, propertyUri, false))
                                        .order(getPropertyShapeOrder(propertyShapesModel))
                                        .build();
                        propertyShapes.add(propertyShape);
                    });
            return propertyShapes;
        }
    }

    /**
     * Returns the order of a property shape. In this context we assume that maximum one order is
     * defined.
     *
     * @param propertyShapeModel the model containing the property shape
     * @return the order of the property shape, or 0 if it has none or the order is not a valid
     *     number
     */
    private double getPropertyShapeOrder(Model propertyShapeModel) {
        var order =
                propertyShapeModel
                        .listObjectsOfProperty(ResourceFactory.createProperty(SHACL.order.getURI()))
                        .toList();
        if (order.isEmpty() || !order.get(0).isLiteral()) {
            return 0;
        }
        var literal = order.get(0).asLiteral();
        if (literal.getDatatype().isValid(literal.getLexicalForm())
                && literal.getValue() instanceof Number number) {
            return number.doubleValue();
        }
        return 0;
    }

    /**
     * Returns a string representation a propertyShape and its constraints.
     *
     * @param propertyShape the property shape, named or a blank node
     * @return a string representation of the property shape and its constraints
     */
    public PropertyShape getPropertyShape(Resource propertyShape) {
        var model = ModelFactory.createDefaultModel();
        copySHACLShapeToNewModel(shaclModel, model, propertyShape);
        model.setNsPrefixes(shaclModel);
        return PropertyShape.builder()
                .id(propertyShape.toString())
                .triples(modelToTtlString(model, propertyShape.toString(), false))
                .order(getPropertyShapeOrder(model))
                .build();
    }

    /**
     * Returns a string representation of the SHACL shapes referencing a given association.
     *
     * @param classUri the uri of the association
     * @return a List of {@link PropertyShape} objects containing the string representation of the
     *     SHACL shapes referencing the association
     */
    public List<NodeShape> getNodeShapesOfClass(String classUri) {
        var query =
                """
                PREFIX  rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
                PREFIX  sh:   <http://www.w3.org/ns/shacl#>

                SELECT DISTINCT ?nodeShape
                WHERE {
                    ?nodeShape  rdf:type  sh:NodeShape;
                                sh:targetClass <CLASS_URI>.
                }
                """
                        .replace("CLASS_URI", classUri);
        try (var qexec = QueryExecutionFactory.create(query, shaclModel)) {
            var results = qexec.execSelect();
            var nodeShapes = new ArrayList<NodeShape>();
            results.forEachRemaining(
                    querySolution -> {
                        var nodeShapeModel = ModelFactory.createDefaultModel();
                        nodeShapeModel.setNsPrefixes(shaclModel);
                        copySHACLShapeToNewModel(
                                shaclModel, nodeShapeModel, querySolution.get("?nodeShape"));
                        var nodeShape =
                                NodeShape.builder()
                                        .id(querySolution.get("?nodeShape").toString())
                                        .triples(modelToTtlString(nodeShapeModel, classUri, false))
                                        .build();
                        nodeShapes.add(nodeShape);
                    });
            return nodeShapes;
        }
    }

    /**
     * formats the model to a string representation
     *
     * @param model the model to convert
     * @param referencedRessource the uri of the ressource the SHACL shapes are referencing
     * @param includePrefixes if true, the prefixes will be included in the string representation
     * @return the string representation of the model
     */
    private String modelToTtlString(
            Model model, String referencedRessource, boolean includePrefixes) {
        if (model.isEmpty()) {
            return "No property shapes found "
                    + (referencedRessource != null ? "for <" + referencedRessource + ">" : "")
                    + "!";
        }
        var outputStream = new ByteArrayOutputStream();
        model.write(outputStream, "TURTLE");
        if (includePrefixes) {
            return outputStream.toString(StandardCharsets.UTF_8);
        }
        String regex = "(?m)^PREFIX.*\\n";
        return outputStream.toString(StandardCharsets.UTF_8).replaceAll(regex, "").trim();
    }

    /** Copies a shape with what it holds inline and the SPARQL constraints it names. */
    private static void copySHACLShapeToNewModel(
            Model originalModel, Model newModel, RDFNode subject) {
        GraphUtils.copyWithBlankNodes(
                originalModel, newModel, subject.asResource(), Set.of(SHACLM.sparql));
    }
}
