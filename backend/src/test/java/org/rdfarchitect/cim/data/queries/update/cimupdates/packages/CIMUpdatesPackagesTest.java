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

package org.rdfarchitect.cim.data.queries.update.cimupdates.packages;

import static org.apache.jena.graph.GraphUtil.listObjects;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.cim.data.queries.update.cimupdates.CIMUpdatesTestBase;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;

public class CIMUpdatesPackagesTest extends CIMUpdatesTestBase {

    private static final String PACKAGE_FILE_PATH = "packages/package.ttl";
    private static final String PACKAGE_AND_CLASS_FILE_PATH = "packages/package_and_class.ttl";
    private static final String EXTERNAL_PACKAGE_AND_CLASS_FILE_PATH =
            "packages/external_package_and_class.ttl";

    private static CIMPackage packageRequired;

    /** New package but with all optionals, meaning comment */
    private static CIMPackage packageOptional;

    @BeforeAll
    static void setUpPackageEnvironment() {
        CIMPackage basePackage =
                CIMPackage.builder()
                        .uuid(MY_UUID)
                        .uri(new URI(PACKAGE_URI))
                        .label(new RDFSLabel(PACKAGE_LABEL, "en"))
                        .build();
        packageRequired = basePackage.toBuilder().build();
        packageOptional =
                basePackage.toBuilder()
                        .comment(new RDFSComment(COMMENT, new URI(COMMENT_FORMAT)))
                        .build();
    }

    @Nested
    class replacePackage {

        @Test
        void replacePackage_unchangedCommentOnRename_keepsDatatypes() {
            addGraphFromFile(PACKAGE_FILE_PATH);
            var predicate = RDFS.comment.asNode();
            var xml = NodeFactory.createLiteralDT(COMMENT, RDF.dtXMLLiteral);
            var further = NodeFactory.createLiteralString("Description");
            addTriple(NodeFactory.createURI(PACKAGE_URI), predicate, xml);
            addTriple(NodeFactory.createURI(PACKAGE_URI), predicate, further);
            var renamed = packageOptional.toBuilder().uri(new URI(OTHER_PACKAGE_URI)).build();

            executeWriteTransaction(
                    graph ->
                            CIMUpdates.replacePackage(
                                    graph, databasePort.getPrefixMapping(DATASET_NAME), renamed));

            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var graph = transaction.graph(GRAPH_URI).getRdfGraph();
                assertThat(
                                listObjects(
                                                graph,
                                                NodeFactory.createURI(OTHER_PACKAGE_URI),
                                                predicate)
                                        .toList())
                        .containsExactlyInAnyOrder(xml, further);
            }
        }

        @Test
        @DisplayName("Replaces package with new package and updates belongsToCategory information")
        void replacePackage_packageAndClassExists_replacesPackage() {
            // Arrange
            addGraphFromFile(PACKAGE_AND_CLASS_FILE_PATH);
            var otherPackage =
                    packageRequired.toBuilder()
                            .uri(new URI(OTHER_PACKAGE_URI))
                            .label(new RDFSLabel(OTHER_PACKAGE_LABEL, "en"))
                            .build();

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.replacePackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    otherPackage));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(PACKAGE_LABEL, "en")))
                        .isFalse();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_CLASS_URI),
                                                CIMS.belongsToCategory.asNode(),
                                                NodeFactory.createURI(PACKAGE_URI)))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_PACKAGE_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(OTHER_PACKAGE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        OTHER_PACKAGE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_CLASS_URI),
                                                CIMS.belongsToCategory.asNode(),
                                                NodeFactory.createURI(OTHER_PACKAGE_URI)))
                        .isTrue();
            }
        }

        @Test
        void replacePackage_externalPackageWithNewIri_createsPackageAndMovesClasses() {
            // given
            addGraphFromFile(EXTERNAL_PACKAGE_AND_CLASS_FILE_PATH);
            var renamedPackage =
                    packageRequired.toBuilder()
                            .uri(new URI(OTHER_PACKAGE_URI))
                            .label(new RDFSLabel(OTHER_PACKAGE_LABEL, "en"))
                            .build();

            // when
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.replacePackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    renamedPackage));

            // then
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var graph = transaction.graph(GRAPH_URI).getRdfGraph();
                assertThat(graph.contains(NodeFactory.createURI(PACKAGE_URI), Node.ANY, Node.ANY))
                        .isFalse();
                assertThat(
                                graph.contains(
                                        NodeFactory.createURI(OTHER_PACKAGE_URI),
                                        RDF.type.asNode(),
                                        CIMS.classCategory.asNode()))
                        .isTrue();
                assertThat(
                                graph.contains(
                                        NodeFactory.createURI(OTHER_PACKAGE_URI),
                                        RDFA.uuid.asNode(),
                                        NodeFactory.createLiteralString(MY_UUID.toString())))
                        .isTrue();
                assertThat(
                                graph.contains(
                                        NodeFactory.createURI(EXISTING_CLASS_URI),
                                        CIMS.belongsToCategory.asNode(),
                                        NodeFactory.createURI(OTHER_PACKAGE_URI)))
                        .isTrue();
            }
        }
    }

    @Nested
    class insertPackage {

        @Test
        @DisplayName("Inserts package without comment into empty graph")
        void insertPackage_emptyGraph_addsPackageRequired() {
            // Arrange

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertPackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    packageRequired));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(PACKAGE_LABEL, "en")))
                        .isTrue();
            }
        }

        @Test
        @DisplayName("Inserts package with comment into empty graph")
        void insertPackage_emptyGraph_addsPackageOptional() {
            // Arrange

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertPackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    packageOptional));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(PACKAGE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Throws exception if necessary arguments for the new enum entry have not been provided")
        void insertPackage_invalidNewPackage_throwsException() {
            // Arrange
            CIMPackage newPackage =
                    CIMPackage.builder().label(new RDFSLabel("invalid", "en")).build();

            // Act + Assert
            assertThrows(
                    Exception.class,
                    () ->
                            executeWriteTransaction(
                                    graph ->
                                            CIMUpdates.insertPackage(
                                                    graph,
                                                    databasePort.getPrefixMapping(DATASET_NAME),
                                                    newPackage)));
        }

        @Test
        @DisplayName("Rejects package if a class with the same IRI exists")
        void insertPackage_classWithSameIriExists_throwsException() {
            // Arrange
            addGraphFromFile(PACKAGE_AND_CLASS_FILE_PATH);
            var packageWithClassIri =
                    packageRequired.toBuilder()
                            .uri(new URI(EXISTING_CLASS_URI))
                            .label(new RDFSLabel(EXISTING_CLASS_LABEL, "en"))
                            .build();

            // Act + Assert
            assertThatThrownBy(
                            () ->
                                    executeWriteTransaction(
                                            graph ->
                                                    CIMUpdates.insertPackage(
                                                            graph,
                                                            databasePort.getPrefixMapping(
                                                                    DATASET_NAME),
                                                            packageWithClassIri)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("class with the same IRI");

            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_CLASS_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isFalse();
            }
        }

        @Test
        @DisplayName("Insert does nothing if same package without comment exists")
        void insertPackage_packageAlreadyExistsWithoutComment_doesNothing() {
            // Arrange
            addGraphFromFile(PACKAGE_FILE_PATH);

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertPackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    packageRequired));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(PACKAGE_LABEL, "en")))
                        .isTrue();
            }
        }

        @Test
        @DisplayName("Adds comment to package if package already exists but without comment")
        void insertPackage_packageAlreadyExistsWithoutCommentAddWithComment_addsComment() {
            // Arrange
            addGraphFromFile(PACKAGE_FILE_PATH);

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertPackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    packageOptional));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDF.type.asNode(),
                                                CIMS.classCategory.asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(PACKAGE_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
            }
        }
    }

    @Nested
    class deletePackage {

        @Test
        @DisplayName("Deletes package from graph")
        void deletePackage_packageExists_deletesPackage() {
            // Arrange
            addGraphFromFile(PACKAGE_FILE_PATH);

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.deletePackage(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    packageRequired.getUuid()));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(PACKAGE_URI),
                                                RDF.type.asNode(),
                                                Node.ANY))
                        .isFalse();
            }
        }
    }
}
