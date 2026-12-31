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

package org.rdfarchitect.services.update.classes;

import lombok.experimental.UtilityClass;

import org.apache.jena.graph.Graph;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.services.diagrams.CrossProfileUtils;
import org.rdfarchitect.services.dl.update.edgelayout.EdgeLayoutSync;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

/**
 * Finds the associations of a class whose range a change moved to another class, and lets their
 * edges be routed anew in every diagram, so they do not keep the course to the old class.
 */
@UtilityClass
public class RetargetedAssociations {

    /**
     * Returns the ranges of the properties of a class, by the UUIDs of the properties.
     *
     * @param graph the schema
     * @param classUri the IRI of the class
     * @return the IRI of the range of each property that has one, by the UUID of the property
     */
    public Map<String, String> rangesOf(Graph graph, String classUri) {
        var model = ModelFactory.createModelForGraph(graph);
        var ranges = new HashMap<String, String>();
        model.listSubjectsWithProperty(RDFS.domain, model.getResource(classUri))
                .forEachRemaining(
                        property -> {
                            var uuid = property.getProperty(RDFA.uuid);
                            var range = property.getPropertyResourceValue(RDFS.range);
                            if (uuid != null && range != null && range.isURIResource()) {
                                ranges.put(uuid.getString(), range.getURI());
                            }
                        });
        return ranges;
    }

    /**
     * Lets the edges of the associations whose range changed be routed anew, in the diagrams of the
     * schema and in the workspace diagrams. A self-association of a renamed class still has the
     * same range, only under its new IRI, so its edge keeps its course.
     *
     * @param transaction the transaction of the change
     * @param schemaName the name of the changed schema
     * @param rangesBefore the ranges of the properties of the class before the change, see {@link
     *     #rangesOf}
     * @param oldClassUri the IRI of the class before the change
     * @param classUri the IRI of the class after the change
     */
    public void forgetCourseOfRetargeted(
            WorkspaceTransaction transaction,
            String schemaName,
            Map<String, String> rangesBefore,
            String oldClassUri,
            String classUri) {
        var graph = transaction.graph(schemaName).getRdfGraph();
        var model = ModelFactory.createModelForGraph(graph);
        var ends = new HashSet<UUID>();
        var mergedEnds = new HashSet<UUID>();
        rangesOf(graph, classUri)
                .forEach(
                        (uuid, range) -> {
                            var before = rangesBefore.get(uuid);
                            var expected = oldClassUri.equals(before) ? classUri : before;
                            if (expected == null || expected.equals(range)) {
                                return;
                            }
                            ends.add(UUID.fromString(uuid));
                            model.listSubjectsWithProperty(RDFA.uuid, uuid)
                                    .forEachRemaining(
                                            property -> {
                                                if (property.isURIResource()) {
                                                    mergedEnds.add(
                                                            CrossProfileUtils.mergedUuid(
                                                                    property.getURI()));
                                                }
                                            });
                        });
        EdgeLayoutSync.forgetCourseOfAssociations(
                transaction.graph(schemaName).getDiagramLayout().getDiagramLayoutModel(), ends);
        EdgeLayoutSync.forgetCourseOfAssociations(
                transaction.layout().getDiagramLayoutModel(), mergedEnds);
    }
}
