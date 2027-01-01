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

package org.rdfarchitect.cim.data.queries.update.cimupdates.enumentries;

import static org.apache.jena.graph.GraphUtil.listObjects;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.cim.data.queries.update.cimupdates.CIMUpdatesTestBase;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.CIMEnumEntry;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.RDFType;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.umladapted.data.CIMClassUMLAdapted;

import java.util.List;
import java.util.UUID;

public class CIMUpdatesEnumEntriesTest extends CIMUpdatesTestBase {

    private static final String ENUMENTRIES_FILE_PATH = "enumentries/enumentries.ttl";
    private static final String ENUM_CLASS_FILE_PATH = "enumentries/enum_class.ttl";

    private static CIMEnumEntry enumEntryRequired;

    /** New enum entry but with all optionals, meaning comment and stereotype */
    private static CIMEnumEntry enumEntryOptional;

    @BeforeAll
    static void setUpEnumEntryEnvironment() {
        CIMEnumEntry baseEnumEntry =
                CIMEnumEntry.builder()
                        .uri(new URI(ENUM_ENTRY_URI))
                        .type(new RDFType(new URI(CLASS_URI), new RDFSLabel(CLASS_LABEL)))
                        .label(new RDFSLabel(ENUM_ENTRY_LABEL, "en"))
                        .build();
        enumEntryRequired = baseEnumEntry.toBuilder().build();
        enumEntryOptional =
                baseEnumEntry.toBuilder()
                        .comment(new RDFSComment(COMMENT, new URI(COMMENT_FORMAT)))
                        .stereotype(new CIMSStereotype(CIMStereotypes.enumLiteral.toString()))
                        .build();
    }

    @Nested
    class insertEnumEntry {

        @Test
        @DisplayName("Inserts enum entry without comment and stereotype into empty graph")
        void insertEnumEntry_emptyGraph_addsEnumEntryRequired() {
            // Arrange

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertEnumEntry(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    enumEntryRequired));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDF.type.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ENUM_ENTRY_LABEL, "en")))
                        .isTrue();
            }
        }

        @Test
        @DisplayName("Inserts enum entry with comment and stereotype into empty graph")
        void insertEnumEntry_emptyGraph_addsEnumEntryOptional() {
            // Arrange

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertEnumEntry(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    enumEntryOptional));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDF.type.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ENUM_ENTRY_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.enumLiteral.asNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Throws exception if necessary arguments for the new enum entry have not been provided")
        void insertEnumEntry_invalidNewEnumEntry_throwsException() {
            // Arrange
            CIMEnumEntry newEnumEntry =
                    CIMEnumEntry.builder().label(new RDFSLabel("invalid", "en")).build();

            // Act + Assert
            assertThrows(
                    Exception.class,
                    () ->
                            executeWriteTransaction(
                                    graph ->
                                            CIMUpdates.insertEnumEntry(
                                                    graph,
                                                    databasePort.getPrefixMapping(DATASET_NAME),
                                                    newEnumEntry)));
        }

        @Test
        @DisplayName("Insert does nothing if same enum entry without comment and stereotype exists")
        void insertEnumEntry_enumEntryExistsWithRequired_doesNothing() {
            // Arrange
            addGraphFromFile(ENUMENTRIES_FILE_PATH);

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertEnumEntry(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    enumEntryRequired));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDF.type.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ENUM_ENTRY_LABEL, "en")))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Adds comment and stereotype to enum entry if it exists without comment and stereotype")
        void insertEnumEntry_enumEntryExistsWithRequired_addsOptionals() {
            // Arrange
            addGraphFromFile(ENUMENTRIES_FILE_PATH);

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertEnumEntry(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    enumEntryOptional));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDF.type.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ENUM_ENTRY_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.enumLiteral.asNode()))
                        .isTrue();
            }
        }

        @Test
        @DisplayName(
                "Adds enum entry with comment and correct stereotype if invalid stereotype has been provided")
        void insertEnumEntry_emptyGraphInvalidStereotypeGiven_insertsWithCorrectStereotype() {
            // Arrange
            CIMEnumEntry newEnumEntry =
                    enumEntryOptional.toBuilder().stereotype(new CIMSStereotype("invalid")).build();
            addGraphFromFile(ENUMENTRIES_FILE_PATH);
            addTriple(
                    NodeFactory.createURI(newEnumEntry.getUri().toString()),
                    CIMS.stereotype.asNode(),
                    NodeFactory.createURI("invalid"));

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.insertEnumEntry(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    newEnumEntry));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDF.type.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ENUM_ENTRY_LABEL, "en")))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.comment.asNode(),
                                                new RDFSComment(COMMENT, new URI(COMMENT_FORMAT))
                                                        .asTypedLiteral()
                                                        .asNode()))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                CIMS.stereotype.asNode(),
                                                CIMStereotypes.enumLiteral.asNode()))
                        .isTrue();
            }
        }
    }

    @Nested
    class replaceEnumEntries {

        @Test
        void replaceEnumEntry_unchangedCommentOnRename_keepsDatatypeUntilEdited() {
            var graph = GraphFactory.createDefaultGraph();
            var classUuid = UUID.randomUUID();
            var entry = enumEntryOptional.toBuilder().uuid(MY_UUID).build();
            var xml = NodeFactory.createLiteralDT(COMMENT, RDF.dtXMLLiteral);
            var predicate = RDFS.comment.asNode();
            var enumClass = NodeFactory.createURI(CLASS_URI);
            var old = NodeFactory.createURI(EXISTING_ENUM_ENTRY_URI);
            var renamed = entry.getUri().toNode();
            graph.add(enumClass, RDF.type.asNode(), RDFS.Class.asNode());
            graph.add(enumClass, CIMS.stereotype.asNode(), CIMStereotypes.enumeration.asNode());
            graph.add(
                    enumClass,
                    RDFA.uuid.asNode(),
                    NodeFactory.createLiteralString(classUuid.toString()));
            graph.add(old, RDF.type.asNode(), enumClass);
            graph.add(
                    old,
                    RDFS.label.asNode(),
                    NodeFactory.createLiteralLang(EXISTING_ENUM_ENTRY_LABEL, "en"));
            graph.add(old, CIMS.stereotype.asNode(), CIMStereotypes.enumLiteral.asNode());
            graph.add(old, RDFA.uuid.asNode(), NodeFactory.createLiteralString(MY_UUID.toString()));
            graph.add(old, predicate, xml);

            CIMUpdates.replaceEnumEntry(graph, graph.getPrefixMapping(), classUuid, entry);
            assertThat(listObjects(graph, renamed, predicate).toList()).containsExactly(xml);

            entry.setComment(new RDFSComment("Edited", new URI(COMMENT_FORMAT)));
            CIMUpdates.replaceEnumEntry(graph, graph.getPrefixMapping(), classUuid, entry);
            assertThat(listObjects(graph, renamed, predicate).toList())
                    .containsExactly(NodeFactory.createLiteralString("Edited"));
        }

        @Test
        @DisplayName("Replaces enum entries of a enum class with new enum entries")
        void replaceEnumEntries_enumClassAndEntriesExist_replacesEnumEntries() {
            // Arrange
            addGraphFromFile(ENUM_CLASS_FILE_PATH);

            // Act
            executeWriteTransaction(
                    graph ->
                            CIMUpdates.replaceClass(
                                    graph,
                                    databasePort.getPrefixMapping(DATASET_NAME),
                                    enumClassWith(enumEntryRequired),
                                    false));

            // Assert
            try (var transaction = beginTestTransaction(ReadWrite.READ)) {
                var ctx = transaction.graph(GRAPH_URI);
                // isFalse
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(EXISTING_ENUM_ENTRY_URI),
                                                Node.ANY,
                                                Node.ANY))
                        .isFalse();
                // isTrue
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDF.type.asNode(),
                                                NodeFactory.createURI(CLASS_URI)))
                        .isTrue();
                assertThat(
                                ctx.getRdfGraph()
                                        .contains(
                                                NodeFactory.createURI(ENUM_ENTRY_URI),
                                                RDFS.label.asNode(),
                                                NodeFactory.createLiteralLang(
                                                        ENUM_ENTRY_LABEL, "en")))
                        .isTrue();
            }
        }

        private CIMClassUMLAdapted enumClassWith(CIMEnumEntry enumEntry) {
            var enumClass =
                    new CIMClassUMLAdapted(
                            CIMClass.builder()
                                    .uuid(MY_UUID)
                                    .uri(new URI(CLASS_URI))
                                    .label(new RDFSLabel(CLASS_LABEL, "en"))
                                    .stereotypes(
                                            List.of(
                                                    new CIMSStereotype(
                                                            CIMStereotypes.enumerationString)))
                                    .build());
            enumClass.setEnumEntries(List.of(enumEntry));
            return enumClass;
        }
    }
}
