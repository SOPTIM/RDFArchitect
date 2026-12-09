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

package org.rdfarchitect.services.update;

import static org.assertj.core.api.AssertionsForClassTypes.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphContext;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.rdf.graph.DeltaCompressible;
import org.rdfarchitect.rdf.graph.wrapper.RDFGraphDelta;
import org.rdfarchitect.services.dl.update.packagelayout.UpdatePackageLayoutService;
import org.rdfarchitect.services.update.packages.UpdatePackageService;

import java.util.UUID;

class UpdatePackageServiceTest {

    private UpdatePackageService service;
    private RDFGraphDelta mockGraph;
    private GraphContext mockGraphWithContext;
    private final PackageMapper mapper = Mappers.getMapper(PackageMapper.class);

    private DatabasePort databasePort;
    private WorkspaceTransaction transaction;

    @BeforeEach
    void setUp() {
        databasePort = mock(DatabasePort.class);
        transaction = mock(WorkspaceTransaction.class);
        var mockUpdatePackageLayoutService = mock(UpdatePackageLayoutService.class);
        service =
                new UpdatePackageService(
                        databasePort,
                        mapper,
                        mockUpdatePackageLayoutService,
                        mockUpdatePackageLayoutService,
                        mockUpdatePackageLayoutService);
        mockGraph = mock(RDFGraphDelta.class);
        mockGraphWithContext = mock(GraphContext.class);
        stubTransaction(mockGraphWithContext);
        when(mockGraphWithContext.getRdfGraph()).thenReturn(mockGraph);
        when(databasePort.getPrefixMapping(anyString())).thenReturn(mock(PrefixMapping.class));
        var dummyDelta = mock(DeltaCompressible.class);
        when(mockGraph.getLastDelta()).thenReturn(dummyDelta);
    }

    @Test
    void addPackage_packageWithoutComment_addsPackage() {
        var dto = PackageDTO.builder().prefix("http://example.com#").label("TestPackage").build();

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            ArgumentCaptor<CIMPackage> captor = ArgumentCaptor.forClass(CIMPackage.class);
            mockedStatic
                    .when(() -> CIMUpdates.insertPackage(eq(mockGraph), any(), captor.capture()))
                    .thenAnswer(_ -> null);

            service.addPackage(new GraphIdentifier("default", "test"), dto);

            verify(transaction).commit(anyString());
            verify(transaction).close();

            CIMPackage captured = captor.getValue();
            assertThat(captured.getUri()).isEqualTo(new URI("http://example.com#TestPackage"));
            assertThat(captured.getLabel()).isEqualTo(new RDFSLabel("TestPackage", "en"));
            assertThat(captured.getComment()).isNull();
            assertThat(captured.getBelongsToCategory()).isNull();
        }
    }

    @Test
    void addPackage_packageWithComment_addsPackage() {
        var dto =
                PackageDTO.builder()
                        .prefix("http://example.com#")
                        .label("TestPackage")
                        .comment("This is a test package")
                        .build();

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            ArgumentCaptor<CIMPackage> captor = ArgumentCaptor.forClass(CIMPackage.class);
            mockedStatic
                    .when(() -> CIMUpdates.insertPackage(eq(mockGraph), any(), captor.capture()))
                    .thenAnswer(_ -> null);

            service.addPackage(new GraphIdentifier("default", "test"), dto);

            verify(transaction).commit(anyString());
            verify(transaction).close();

            CIMPackage captured = captor.getValue();
            assertThat(captured.getUri()).isEqualTo(new URI("http://example.com#TestPackage"));
            assertThat(captured.getLabel()).isEqualTo(new RDFSLabel("TestPackage", "en"));
            assertThat(captured.getBelongsToCategory()).isNull();
            assertThat(captured.getUuid()).isNotNull();
            assertThat(captured.getComment())
                    .isEqualTo(
                            new RDFSComment(
                                    "This is a test package",
                                    new URI("http://www.w3.org/2001/XMLSchema#string")));
        }
    }

    @Test
    void addPackage_exceptionDuringTransaction_closesGraph() {
        var dto = PackageDTO.builder().prefix("http://example.com#").label("TestPackage").build();

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            mockedStatic
                    .when(() -> CIMUpdates.insertPackage(any(), any(), any()))
                    .thenThrow(new RuntimeException("Simulated failure"));

            try {
                service.addPackage(new GraphIdentifier("default", "test"), dto);
            } catch (Exception _) {
                // expected
            }

            verify(transaction).close();
        }
    }

    @Test
    void addPackage_classWithSameIriExists_throwsConflict() {
        var dto = PackageDTO.builder().prefix("http://example.com#").label("ExistingClass").build();
        when(mockGraph.contains(
                        NodeFactory.createURI("http://example.com#ExistingClass"),
                        RDF.type.asNode(),
                        RDFS.Class.asNode()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.addPackage(new GraphIdentifier("default", "test"), dto))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining("class with the same IRI");

        verify(transaction, never()).commit(anyString());
        verify(transaction).close();
    }

    @Test
    void addPackage_iriOfExternalPackage_keepsUuidOfExternalPackage() {
        // given
        var externalUuid = UUID.randomUUID();
        var graph = graphWithReferencedIri(externalUuid, CIMS.belongsToCategory);
        var dto = PackageDTO.builder().prefix("http://example.com#").label("Package_Core").build();

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            ArgumentCaptor<CIMPackage> captor = ArgumentCaptor.forClass(CIMPackage.class);
            mockedStatic
                    .when(() -> CIMUpdates.insertPackage(eq(graph), any(), captor.capture()))
                    .thenAnswer(_ -> null);

            // when
            var uuid = service.addPackage(new GraphIdentifier("default", "test"), dto);

            // then
            assertThat(uuid).isEqualTo(externalUuid);
            assertThat(captor.getValue().getUuid()).isEqualTo(externalUuid);
        }
    }

    @Test
    void addPackage_iriOfExternalSuperclass_getsNewUuid() {
        // given
        var externalUuid = UUID.randomUUID();
        var graph = graphWithReferencedIri(externalUuid, RDFS.subClassOf);
        var dto = PackageDTO.builder().prefix("http://example.com#").label("Package_Core").build();

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            // when
            var uuid = service.addPackage(new GraphIdentifier("default", "test"), dto);

            // then
            assertThat(uuid).isNotEqualTo(externalUuid);
        }
    }

    /**
     * A graph in which a class references http://example.com#Package_Core, which only has a uuid.
     */
    private Graph graphWithReferencedIri(UUID uuid, Property reference) {
        var graph = GraphFactory.createDefaultGraph();
        var model = ModelFactory.createModelForGraph(graph);
        var referenced =
                model.createResource("http://example.com#Package_Core")
                        .addProperty(RDFA.uuid, uuid.toString());
        model.createResource("http://example.com#Terminal")
                .addProperty(RDF.type, RDFS.Class)
                .addProperty(reference, referenced);
        when(mockGraphWithContext.getRdfGraph()).thenReturn(graph);
        return graph;
    }

    @Test
    void replacePackage_validPackage_replacesPackage() {
        var dto =
                PackageDTO.builder()
                        .prefix("http://other.org#")
                        .label("otherPackage")
                        .uuid(UUID.randomUUID())
                        .build();

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            ArgumentCaptor<CIMPackage> captor = ArgumentCaptor.forClass(CIMPackage.class);
            mockedStatic
                    .when(() -> CIMUpdates.replacePackage(eq(mockGraph), any(), captor.capture()))
                    .thenAnswer(_ -> null);

            service.replacePackage(new GraphIdentifier("default", "test"), dto);

            verify(transaction).commit(anyString());
            verify(transaction).close();

            CIMPackage captured = captor.getValue();
            assertThat(captured.getUri()).isEqualTo(new URI("http://other.org#otherPackage"));
            assertThat(captured.getLabel()).isEqualTo(new RDFSLabel("otherPackage", "en"));
            assertThat(captured.getUuid()).isEqualTo(dto.getUuid());
        }
    }

    @Test
    void deletePackage_validUuid_deletesPackageAndRecordsChange() {
        var graphIdentifier = new GraphIdentifier("default", "test");
        UUID packageUuid = UUID.randomUUID();
        var graph = graphWithPackage(packageUuid, "Assets");

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            service.deletePackage(graphIdentifier, packageUuid);

            mockedStatic.verify(() -> CIMUpdates.deletePackage(eq(graph), any(), eq(packageUuid)));
        }

        // The label has to be read before the package is gone, or the history cannot name it.
        verify(transaction).commit("Deleted package \"Assets\"");
        verify(transaction).close();
    }

    /** A graph holding one package, so that its label can be read the way the service reads it. */
    private Graph graphWithPackage(UUID packageUuid, String label) {
        var graph = GraphFactory.createDefaultGraph();
        var model = ModelFactory.createModelForGraph(graph);
        var resource = model.createResource("http://example.com#" + label);
        resource.addProperty(RDFA.uuid, packageUuid.toString());
        resource.addProperty(RDFS.label, label);
        when(mockGraphWithContext.getRdfGraph()).thenReturn(graph);
        return graph;
    }

    @Test
    void deletePackage_failureDuringDelete_alwaysEndsGraphTransaction() {
        var graphIdentifier = new GraphIdentifier("default", "test");
        UUID packageUuid = UUID.randomUUID();
        graphWithPackage(packageUuid, "Assets");

        try (MockedStatic<CIMUpdates> mockedStatic = mockStatic(CIMUpdates.class)) {
            mockedStatic
                    .when(() -> CIMUpdates.deletePackage(any(), any(), any(UUID.class)))
                    .thenThrow(new RuntimeException("boom"));

            assertThatThrownBy(() -> service.deletePackage(graphIdentifier, packageUuid))
                    .isInstanceOf(RuntimeException.class);

            verify(transaction).close();
        }
    }

    private void stubTransaction(GraphContext graph) {
        when(transaction.graph(anyString())).thenReturn(graph);
        when(databasePort.beginTransaction(anyString(), any(ReadWrite.class)))
                .thenReturn(transaction);
    }
}
