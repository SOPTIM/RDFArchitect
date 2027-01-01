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

package org.rdfarchitect.services.update.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.shared.impl.PrefixMappingImpl;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.services.update.graph.ImportGraphsUseCase.UncarriedItem;
import org.rdfarchitect.services.update.graph.ImportProgressListener.PlannedImport;
import org.rdfarchitect.services.update.graph.PrefixResolutionDTO.Action;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

class ImportGraphsServiceTest {

    private static final String CIM16 = "http://iec.ch/TC57/2013/CIM-schema-cim16#";
    private static final String CIM18 = "http://iec.ch/TC57/2023/CIM-schema-cim18#";

    private ImportGraphsUseCase importGraphsUseCase;
    private DatabasePort databasePortMock;

    private WorkspaceTransaction transaction;

    @BeforeEach
    void setUp() {
        databasePortMock = mock(DatabasePort.class);
        transaction = mock(WorkspaceTransaction.class);
        when(databasePortMock.beginTransaction(anyString(), any(ReadWrite.class)))
                .thenReturn(transaction);
        // A workspace always has prefixes, empty ones included; the tests that care say which.
        when(transaction.prefixes()).thenReturn(new PrefixMappingImpl());
        importGraphsUseCase = new ImportGraphsService(databasePortMock);
    }

    @Test
    void importGraphs_sameFileNameTwice_autoGeneratesUniqueSchemaNames() {
        var workspaceName = "ds";

        var file1 =
                new MockMultipartFile(
                        "graph",
                        "graph.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));
        var file2 =
                new MockMultipartFile(
                        "graph",
                        "graph.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:d ex:e ex:f ."
                                .getBytes(StandardCharsets.UTF_8));

        when(databasePortMock.listSchemaNames(workspaceName))
                .thenThrow(new RuntimeException("dataset does not exist"));

        var result =
                importGraphsUseCase.importGraphs(
                        workspaceName, List.of(file1, file2), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("graph", "graph-2");

        var captor = ArgumentCaptor.forClass(String.class);

        verify(transaction, times(2)).createGraph(captor.capture(), any(Graph.class));

        assertThat(captor.getAllValues()).containsExactly("graph", "graph-2");
    }

    @Test
    void importGraphs_fileNameWithDashes_namesTheSchemaAfterTheFileAsItIs() {
        var file =
                new MockMultipartFile(
                        "graph",
                        "my-profile v2.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.importedSchemaNames()).containsExactly("my-profile v2");
    }

    @Test
    void importGraphs_requestedName_isTrimmedAndUsedAsItIs() {
        var file =
                new MockMultipartFile(
                        "graph",
                        "graph.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds",
                        List.of(file),
                        List.of("  Équipement-Core "),
                        GraphImportListener.NOOP);

        assertThat(result.importedSchemaNames()).containsExactly("Équipement-Core");
    }

    @Test
    void importGraphs_requestedNameIsNoValidName_failsTheFile() {
        var file =
                new MockMultipartFile(
                        "graph",
                        "graph.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file), List.of("http://graph#x"), GraphImportListener.NOOP);

        assertThat(result.importedSchemaNames()).isEmpty();
        assertThat(result.failedFileNames()).containsExactly("graph.ttl");
        verify(transaction, never()).createGraph(anyString(), any());
    }

    @Test
    void importGraphs_iriAsComment_failsOnlyThatFile() {
        var schema =
                """
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                <http://example.org/Grid> a rdfs:Class ; rdfs:comment %s .
                """;
        var iriComment =
                new MockMultipartFile(
                        "graph",
                        "iri.ttl",
                        "text/turtle",
                        schema.formatted("<http://example.org/doc>")
                                .getBytes(StandardCharsets.UTF_8));
        var textComment =
                new MockMultipartFile(
                        "graph",
                        "text.ttl",
                        "text/turtle",
                        schema.formatted("'Grid'@en").getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(iriComment, textComment), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).containsExactly("iri.ttl");
        assertThat(result.importedSchemaNames()).containsExactly("text");
    }

    @Test
    void importGraphs_hashInTheFileName_readsTheSyntaxTheExtensionNames() {
        var file =
                new MockMultipartFile(
                        "graph",
                        "EQ#2.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("EQ#2");
    }

    @Test
    void importGraphs_hashInTheNameOfAZipEntry_readsTheSyntaxTheExtensionNames() {
        var zip =
                zipFile(
                        "schemas.zip",
                        Map.of("EQ#2.ttl", "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(zip), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("EQ#2");
    }

    @Test
    void importGraphs_zipEntriesNamedNoValidSchemaName_areImportedUnderAValidName() {
        var content = "@prefix ex: <http://example.com/> . ex:a ex:b ex:c .";
        var entries = new LinkedHashMap<String, String>();
        entries.put("a:b.ttl", content);
        entries.put("what?.ttl", content);
        entries.put("CON.ttl", content);
        var zip = zipFile("schemas.zip", entries);

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(zip), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("a_b", "what_", "CON_");
    }

    @Test
    void importGraphs_fileNamedNoValidSchemaName_isImportedUnderAValidName() {
        var file =
                new MockMultipartFile(
                        "graph",
                        "EQ;v2.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.importedSchemaNames()).containsExactly("EQ_v2");
    }

    @Test
    void importGraphs_workspaceDoesNotExistYet_hasItCreatedBeforeTheFirstGraphIsWritten() {
        var workspaceName = "ds";

        var file =
                new MockMultipartFile(
                        "graph",
                        "graph.ttl",
                        "text/turtle",
                        "@prefix ex: <http://example.com/> . ex:a ex:b ex:c ."
                                .getBytes(StandardCharsets.UTF_8));

        when(databasePortMock.listSchemaNames(workspaceName))
                .thenThrow(new RuntimeException("dataset does not exist"));

        importGraphsUseCase.importGraphs(
                workspaceName, List.of(file), null, GraphImportListener.NOOP);

        var inOrder = inOrder(databasePortMock, transaction);
        inOrder.verify(databasePortMock).createWorkspaceIfAbsent(workspaceName);
        inOrder.verify(transaction).createGraph(anyString(), any(Graph.class));
    }

    @Test
    void importGraphs_nothingCouldBeRead_leavesNoWorkspaceBehind() {
        var workspaceName = "ds";

        var file =
                new MockMultipartFile(
                        "graph",
                        "graph.ttl",
                        "text/turtle",
                        "this is not turtle at all".getBytes(StandardCharsets.UTF_8));

        when(databasePortMock.listSchemaNames(workspaceName))
                .thenThrow(new RuntimeException("dataset does not exist"));

        var result =
                importGraphsUseCase.importGraphs(
                        workspaceName, List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.importedSchemaNames()).isEmpty();
        verify(databasePortMock, never()).createWorkspaceIfAbsent(workspaceName);
    }

    @Test
    void importGraphs_propertiesWithoutCimMetadata_areReportedAsUndisplayable() {
        var workspaceName = "ds";

        // Gadget.color and Gadget.owner are plain rdf:Property declarations without the
        // UML#attribute stereotype or cims:AssociationUsed, so they cannot be displayed.
        // Gadget.size is a conformant attribute and Gadget.parent a conformant association.
        var schema =
                """
                @prefix rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
                @prefix uml:  <http://iec.ch/TC57/NonStandard/UML#> .
                @prefix ex:   <http://example.com/> .

                ex:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .

                ex:Gadget.color a rdf:Property ;
                    rdfs:label  "color"@en ;
                    rdfs:domain ex:Gadget ;
                    rdfs:range  ex:String .

                ex:Gadget.owner a rdf:Property ;
                    rdfs:label  "owner"@en ;
                    rdfs:domain ex:Gadget ;
                    rdfs:range  ex:Owner .

                ex:Gadget.size a rdf:Property ;
                    rdfs:label      "size"@en ;
                    rdfs:domain     ex:Gadget ;
                    cims:stereotype uml:attribute ;
                    rdfs:range      ex:String .

                ex:Gadget.parent a rdf:Property ;
                    rdfs:label           "parent"@en ;
                    rdfs:domain          ex:Gadget ;
                    cims:AssociationUsed "Yes" ;
                    rdfs:range           ex:Gadget .
                """;

        var file =
                new MockMultipartFile(
                        "graph",
                        "schema.ttl",
                        "text/turtle",
                        schema.getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        workspaceName, List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("schema");
        assertThat(result.warnings()).hasSize(1);

        var warning = result.warnings().getFirst();
        assertThat(warning.fileName()).isEqualTo("schema.ttl");
        // Each item carries its own reason: an import has several of them and a caller groups
        // by what they have in common.
        assertThat(warning.items())
                .allSatisfy(item -> assertThat(item.reason()).contains("no CIM stereotype"))
                .extracting(UncarriedItem::resource)
                .containsExactlyInAnyOrder("color", "owner");
    }

    @Test
    void importGraphs_domainIncludes_reportsPropertiesNotShownInEveryClass() {
        var schema =
                """
                @prefix rdf:    <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                @prefix rdfs:   <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix cims:   <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
                @prefix uml:    <http://iec.ch/TC57/NonStandard/UML#> .
                @prefix schema: <https://schema.org/> .
                @prefix ex:     <http://example.com/> .

                ex:A a rdfs:Class .
                ex:B a rdfs:Class .
                ex:one a rdf:Property ; cims:stereotype uml:attribute ; cims:dataType ex:T ;
                    schema:domainIncludes ex:A .
                ex:two a rdf:Property ; cims:stereotype uml:attribute ; cims:dataType ex:T ;
                    schema:domainIncludes ex:A , ex:B .
                ex:none a rdf:Property ; cims:stereotype uml:attribute ; cims:dataType ex:T ;
                    schema:domainIncludes ex:Missing .
                ex:plain a rdf:Property ; rdfs:range ex:A ; schema:domainIncludes ex:A , ex:B .
                """;
        var file =
                new MockMultipartFile(
                        "graph",
                        "schema.ttl",
                        "text/turtle",
                        schema.getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.warnings().getFirst().items())
                .extracting(UncarriedItem::resource)
                .containsExactlyInAnyOrder("two", "none", "plain");
    }

    private MockMultipartFile schemaFile(String fileName, String cimNamespace) {
        var schema =
                """
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix cim:  <%s> .

                cim:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .
                """
                        .formatted(cimNamespace);
        return new MockMultipartFile(
                "files", fileName, "text/turtle", schema.getBytes(StandardCharsets.UTF_8));
    }

    /** A zip archive holding one entry per file name, in the order the map iterates them. */
    private MockMultipartFile zipFile(String fileName, Map<String, String> entries) {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return new MockMultipartFile("files", fileName, "application/zip", bytes.toByteArray());
    }

    private PrefixMapping prefixMapping(String cimNamespace) {
        return new PrefixMappingImpl().setNsPrefix("cim", cimNamespace);
    }

    /** A dataset that binds {@code cim:} to a namespace one of its schemas declares as well. */
    private void workspaceHolding(String workspaceName, String cimNamespace) {
        when(databasePortMock.getPrefixMapping(workspaceName))
                .thenReturn(prefixMapping(cimNamespace));
        when(transaction.prefixes()).thenReturn(prefixMapping(cimNamespace));
        when(databasePortMock.listSchemaNames(workspaceName)).thenReturn(List.of("existing"));
    }

    private PrefixComparison contestedEntryOf(RecordingListener listener) {
        return listener.comparison.stream()
                .filter(PrefixComparison::contested)
                .reduce(
                        (first, second) -> {
                            throw new AssertionError("More than one prefix is contested.");
                        })
                .orElseThrow(() -> new AssertionError("No prefix is contested."));
    }

    /** The prefixes of the graph that was stored last. */
    private Map<String, String> storedPrefixes() {
        var captor = ArgumentCaptor.forClass(Graph.class);
        verify(transaction, atLeastOnce()).createGraph(anyString(), captor.capture());
        return captor.getValue().getPrefixMapping().getNsPrefixMap();
    }

    /**
     * Answers the prefix question with a fixed set of decisions and remembers what it was asked.
     */
    private final class RecordingListener implements GraphImportListener {

        private final List<PrefixResolutionDTO> resolutions;
        private final Map<Integer, String> plannedFileNames = new LinkedHashMap<>();
        private final List<String> failedBeforeAsking = new ArrayList<>();
        private List<PrefixComparison> comparison;
        private int storedGraphsWhenAsked = -1;
        private boolean asked;
        private boolean cancelAfterAnswering;

        private RecordingListener(List<PrefixResolutionDTO> resolutions) {
            this.resolutions = resolutions;
        }

        @Override
        public void planned(List<PlannedImport> plannedImports) {
            plannedImports.forEach(
                    plannedImport ->
                            plannedFileNames.put(plannedImport.index(), plannedImport.fileName()));
        }

        @Override
        public void finished(int index, Outcome outcome, String schemaName) {
            if (outcome == Outcome.FAILED && !asked) {
                failedBeforeAsking.add(plannedFileNames.get(index));
            }
        }

        @Override
        public ResolvedPrefixes awaitResolvedPrefixes(List<PrefixComparison> comparison) {
            this.asked = true;
            this.comparison = comparison;
            this.storedGraphsWhenAsked =
                    mockingDetails(transaction).getInvocations().stream()
                            .filter(
                                    invocation ->
                                            "createGraph".equals(invocation.getMethod().getName()))
                            .toList()
                            .size();
            return ResolvedPrefixes.of(comparison, resolutions);
        }

        @Override
        public boolean isCancelled() {
            return cancelAfterAnswering && asked;
        }
    }

    @Test
    void importGraphs_prefixHeldByAnotherNamespace_isAskedAboutBeforeAnythingIsStored() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        var listener = new RecordingListener(List.of());
        importGraphsUseCase.importGraphs(
                workspaceName, List.of(schemaFile("dl30.ttl", CIM18)), null, listener);

        assertThat(listener.comparison)
                .extracting(PrefixComparison::prefix)
                .containsExactly("cim:", "rdfs:");
        assertThat(contestedEntryOf(listener))
                .satisfies(
                        entry -> {
                            assertThat(entry.prefix()).isEqualTo("cim:");
                            assertThat(entry.workspace().iri()).isEqualTo(CIM16);
                            assertThat(entry.imported().getFirst().iri()).isEqualTo(CIM18);
                        });
        assertThat(listener.storedGraphsWhenAsked).isZero();
    }

    @Test
    void importGraphs_contestedPrefixLeftUndecided_isImportedWithoutIt() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        importGraphsUseCase.importGraphs(
                workspaceName,
                List.of(schemaFile("dl30.ttl", CIM18)),
                null,
                new RecordingListener(List.of()));

        assertThat(storedPrefixes()).doesNotContainKey("cim");
    }

    @Test
    void importGraphs_contestedPrefixRenamed_isImportedUnderTheNewPrefix() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        importGraphsUseCase.importGraphs(
                workspaceName,
                List.of(schemaFile("dl30.ttl", CIM18)),
                null,
                new RecordingListener(
                        List.of(new PrefixResolutionDTO("cim:", CIM18, Action.RENAME, "cim2:"))));

        assertThat(storedPrefixes()).containsEntry("cim2", CIM18).doesNotContainKey("cim");
    }

    @Test
    void importGraphs_contestedPrefixHandedToTheImport_keepsTheImportedBinding() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        importGraphsUseCase.importGraphs(
                workspaceName,
                List.of(schemaFile("dl30.ttl", CIM18)),
                null,
                new RecordingListener(
                        List.of(new PrefixResolutionDTO("cim:", CIM18, Action.KEEP, null))));

        assertThat(storedPrefixes()).containsEntry("cim", CIM18);
    }

    @Test
    void importGraphs_datasetPrefixRenamed_isRewrittenAlongsideTheImportedGraphs() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        importGraphsUseCase.importGraphs(
                workspaceName,
                List.of(schemaFile("dl30.ttl", CIM18)),
                null,
                new RecordingListener(
                        List.of(
                                new PrefixResolutionDTO("cim:", CIM16, Action.RENAME, "cim16:"),
                                new PrefixResolutionDTO("cim:", CIM18, Action.KEEP, null))));

        var captor = ArgumentCaptor.forClass(PrefixMapping.class);
        verify(transaction).setPrefixes(captor.capture());
        assertThat(captor.getValue().getNsPrefixMap()).containsExactly(entry("cim16", CIM16));
        assertThat(storedPrefixes()).containsEntry("cim", CIM18);
    }

    @Test
    void importGraphs_cancelledAfterTheDecision_leavesTheDatasetPrefixesAlone() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        var listener =
                new RecordingListener(
                        List.of(
                                new PrefixResolutionDTO("cim:", CIM16, Action.RENAME, "cim16:"),
                                new PrefixResolutionDTO("cim:", CIM18, Action.KEEP, null)));
        listener.cancelAfterAnswering = true;

        var result =
                importGraphsUseCase.importGraphs(
                        workspaceName, List.of(schemaFile("dl30.ttl", CIM18)), null, listener);

        assertThat(result.importedSchemaNames()).isEmpty();
        verify(transaction, never()).setPrefixes(any());
    }

    @Test
    void importGraphs_datasetPrefixesUntouched_areNotWrittenBack() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        importGraphsUseCase.importGraphs(
                workspaceName,
                List.of(schemaFile("dl30.ttl", CIM18)),
                null,
                new RecordingListener(List.of()));

        verify(transaction, never()).setPrefixes(any());
    }

    @Test
    void importGraphs_filesDisagreeingOnAPrefix_areAskedAboutEvenWithoutAnExistingBinding() {
        var workspaceName = "ds";

        var listener = new RecordingListener(List.of());
        importGraphsUseCase.importGraphs(
                workspaceName,
                List.of(schemaFile("a.ttl", CIM16), schemaFile("b.ttl", CIM18)),
                null,
                listener);

        assertThat(contestedEntryOf(listener))
                .satisfies(
                        entry -> {
                            assertThat(entry.prefix()).isEqualTo("cim:");
                            assertThat(entry.workspace()).isNull();
                            assertThat(entry.imported())
                                    .extracting(PrefixBinding::iri)
                                    .containsExactly(CIM16, CIM18);
                        });
    }

    @Test
    void importGraphs_prefixesAgreeing_areNotAskedAbout() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        var listener = new RecordingListener(List.of());
        importGraphsUseCase.importGraphs(
                workspaceName, List.of(schemaFile("dl24.ttl", CIM16)), null, listener);

        assertThat(listener.comparison).isNull();
        assertThat(storedPrefixes()).containsEntry("cim", CIM16);
    }

    @Test
    void importGraphs_unreadableFile_isReportedBeforeThePrefixQuestionIsAsked() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        var broken =
                new MockMultipartFile(
                        "files",
                        "broken.ttl",
                        "text/turtle",
                        "ex:Gadget a rdfs:Class .".getBytes(StandardCharsets.UTF_8));

        var listener = new RecordingListener(List.of());
        var result =
                importGraphsUseCase.importGraphs(
                        workspaceName,
                        List.of(broken, schemaFile("dl30.ttl", CIM18)),
                        null,
                        listener);

        assertThat(listener.failedBeforeAsking).containsExactly("broken.ttl");
        assertThat(result.failedFileNames()).containsExactly("broken.ttl");
        assertThat(result.importedSchemaNames()).containsExactly("dl30");
    }

    @Test
    void importGraphs_unreadableFile_doesNotBringItsPrefixesIntoTheComparison() {
        var workspaceName = "ds";
        workspaceHolding(workspaceName, CIM16);

        var broken =
                new MockMultipartFile(
                        "files",
                        "broken.ttl",
                        "text/turtle",
                        "@prefix cim: <%s> . cim:Gadget a rdfs:Class ."
                                .formatted(CIM18)
                                .getBytes(StandardCharsets.UTF_8));

        var listener = new RecordingListener(List.of());
        var result =
                importGraphsUseCase.importGraphs(workspaceName, List.of(broken), null, listener);

        assertThat(listener.comparison).isNull();
        assertThat(result.failedFileNames()).containsExactly("broken.ttl");
        assertThat(result.importedSchemaNames()).isEmpty();
    }

    @Test
    void importGraphs_conformantSchema_producesNoWarnings() {
        var workspaceName = "ds";

        var schema =
                """
                @prefix rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#> .
                @prefix uml:  <http://iec.ch/TC57/NonStandard/UML#> .
                @prefix ex:   <http://example.com/> .

                ex:Gadget a rdfs:Class ; rdfs:label "Gadget"@en .

                ex:Gadget.size a rdf:Property ;
                    rdfs:label      "size"@en ;
                    rdfs:domain     ex:Gadget ;
                    cims:stereotype uml:attribute ;
                    rdfs:range      ex:String .

                ex:Gadget.parent a rdf:Property ;
                    rdfs:label           "parent"@en ;
                    rdfs:domain          ex:Gadget ;
                    cims:AssociationUsed "Yes" ;
                    rdfs:range           ex:Gadget .
                """;

        var file =
                new MockMultipartFile(
                        "graph",
                        "schema.ttl",
                        "text/turtle",
                        schema.getBytes(StandardCharsets.UTF_8));

        var result =
                importGraphsUseCase.importGraphs(
                        workspaceName, List.of(file), null, GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("schema");
        assertThat(result.warnings()).isEmpty();
    }

    private static final String SHACL =
            """
            @prefix sh: <http://www.w3.org/ns/shacl#> .
            @prefix cim: <http://iec.ch/TC57/2023/CIM-schema-cim18#> .

            # A comment that stays.
            cim:Gadget.shape a sh:NodeShape ; sh:targetClass cim:Gadget .
            """;

    private static final String SHACL_RDF_XML =
            """
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                     xmlns:sh="http://www.w3.org/ns/shacl#">
              <sh:NodeShape rdf:about="http://example.com/shape"/>
            </rdf:RDF>
            """;

    /** Lets the transaction hold the files and returns them. */
    private Map<UUID, ConstraintsFile> constraintsFiles(ConstraintsFile... existing) {
        var files = new HashMap<UUID, ConstraintsFile>();
        for (var file : existing) {
            files.put(file.getId(), file);
        }
        when(transaction.constraintsFiles()).thenReturn(files);
        return files;
    }

    private static ConstraintsFile fileNamed(Map<UUID, ConstraintsFile> files, String name) {
        return files.values().stream()
                .filter(file -> file.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static MockMultipartFile file(String fileName, String text) {
        return new MockMultipartFile(
                "files", fileName, null, text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void importGraphs_schemasAndShaclInFilesAndZip_storesEachAsWhatItHolds() {
        var files = constraintsFiles();
        var entries = new LinkedHashMap<String, String>();
        entries.put("SHACL/zipped.ttl", SHACL);
        entries.put("RDFS/zipped-schema.ttl", "@prefix ex: <http://ex/> . ex:a ex:b ex:c .");

        var result =
                importGraphsUseCase.importGraphs(
                        "ds",
                        List.of(
                                schemaFile("schema-SHACL.ttl", CIM18),
                                file("rules.ttl", SHACL),
                                zipFile("all.zip", entries)),
                        null,
                        GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("schema-SHACL", "zipped-schema");
        assertThat(result.importedConstraintsFileNames())
                .containsExactly("rules.ttl", "zipped.ttl");
        assertThat(fileNamed(files, "rules.ttl").text()).isEqualTo(SHACL);
        verify(transaction).commit("Imported 2 schemas and 2 constraints files");
    }

    @Test
    void importGraphs_constraintsFileNameTaken_appendsANumber() {
        constraintsFiles(new ConstraintsFile(UUID.randomUUID(), "rules.ttl", ""));

        var result =
                importGraphsUseCase.importGraphs(
                        "ds",
                        List.of(file("rules.ttl", SHACL), file("rules.rdf", SHACL_RDF_XML)),
                        null,
                        GraphImportListener.NOOP);

        assertThat(result.importedConstraintsFileNames())
                .containsExactly("rules-2.ttl", "rules-3.ttl");
    }

    @Test
    void importGraphs_schemaAndShaclInOneFile_storesTheWholeFileAsBoth() {
        var files = constraintsFiles();
        var both = SHACL + "cim:Gadget a <http://www.w3.org/2000/01/rdf-schema#Class> .\n";

        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file("both.ttl", both)), null, GraphImportListener.NOOP);

        assertThat(result.importedSchemaNames()).containsExactly("both");
        assertThat(result.importedConstraintsFileNames()).containsExactly("both.ttl");
        assertThat(fileNamed(files, "both.ttl").text()).isEqualTo(both);
    }

    @Test
    void importGraphs_commentsWithLanguage_keepThemInConstraintsFilesOnly() {
        var files = constraintsFiles();
        var rdfXml =
                SHACL_RDF_XML.replace(
                        "/>",
                        """
                        >
                            <rdfs:comment xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
                                          xml:lang="de">Form</rdfs:comment>
                          </sh:NodeShape>""");
        var both =
                SHACL
                        + "cim:Gadget a <http://www.w3.org/2000/01/rdf-schema#Class> ;\n"
                        + "    <http://www.w3.org/2000/01/rdf-schema#comment> \"Form\"@de .\n";

        importGraphsUseCase.importGraphs(
                "ds",
                List.of(file("rules.rdf", rdfXml), file("both.ttl", both)),
                null,
                GraphImportListener.NOOP);

        assertThat(fileNamed(files, "rules.ttl").text()).contains("\"Form\"@de");
        assertThat(fileNamed(files, "both.ttl").text()).contains("\"Form\"@de");
        var schema = ArgumentCaptor.forClass(Graph.class);
        verify(transaction).createGraph(anyString(), schema.capture());
        assertThat(schema.getValue().find(null, RDFS.comment.asNode(), null).toList())
                .singleElement()
                .satisfies(
                        comment -> assertThat(comment.getObject().getLiteralLanguage()).isEmpty());
    }

    @Test
    void importGraphs_shaclThatDoesNotParse_storesTurtleWithAWarningAndRefusesOthers() {
        var files = constraintsFiles();
        var broken = SHACL + "cim:Gadget.other a undeclared:Shape .\n";

        var result =
                importGraphsUseCase.importGraphs(
                        "ds",
                        List.of(
                                file("broken.ttl", broken),
                                file("broken.rdf", SHACL_RDF_XML.replace("</rdf:RDF>", ""))),
                        null,
                        GraphImportListener.NOOP);

        assertThat(result.importedConstraintsFileNames()).containsExactly("broken.ttl");
        assertThat(fileNamed(files, "broken.ttl").text()).isEqualTo(broken);
        assertThat(result.warnings().getFirst().items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.resource()).isEqualTo("Line 6");
                            assertThat(item.reason()).contains("undeclared");
                        });
        assertThat(result.failedFileNames()).containsExactly("broken.rdf");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cim:Gadget.shape sh:name \"a\"^^", "cim:Gadget.shape sh:path sh:a%"})
    void importGraphs_shaclTurtleEndsInTheMiddleOfATerm_storesItWithAWarning(String end) {
        var files = constraintsFiles();

        var result =
                importGraphsUseCase.importGraphs(
                        "ds",
                        List.of(file("cut.ttl", SHACL + end), schemaFile("schema.ttl", CIM18)),
                        null,
                        GraphImportListener.NOOP);

        assertThat(result.failedFileNames()).isEmpty();
        assertThat(result.importedSchemaNames()).containsExactly("schema");
        assertThat(result.importedConstraintsFileNames()).containsExactly("cut.ttl");
        assertThat(fileNamed(files, "cut.ttl").text()).isEqualTo(SHACL + end);
        assertThat(fileNamed(files, "cut.ttl").getParseError()).isNotNull();
        assertThat(result.warnings())
                .singleElement()
                .satisfies(warning -> assertThat(warning.fileName()).isEqualTo("cut.ttl"));
    }

    @ParameterizedTest
    @CsvSource({
        "latin1.nt, http://www.w3.org/ns/shacl#NodeShape, An N-Triples file has to be UTF-8.",
        "latin1.nt, http://www.w3.org/2000/01/rdf-schema#Class, An N-Triples file has to be UTF-8.",
        "latin1.ttl, http://www.w3.org/ns/shacl#NodeShape, A Turtle file has to be UTF-8.",
        "latin1.ttl, http://www.w3.org/2000/01/rdf-schema#Class, A Turtle file has to be UTF-8."
    })
    void importGraphs_turtleOrNTriplesNotUtf8_failsOnlyThatFile(
            String fileName, String type, String reason) {
        constraintsFiles();
        var latin1 =
                """
                <http://ex/a> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <%s> .
                <http://ex/a> <http://www.w3.org/2000/01/rdf-schema#label> "Ger\u00e4t" .
                """
                        .formatted(type)
                        .getBytes(StandardCharsets.ISO_8859_1);
        var reasons = new HashMap<Integer, String>();
        var listener =
                new GraphImportListener() {
                    @Override
                    public void failed(int index, String reason) {
                        reasons.put(index, reason);
                    }
                };

        var result =
                importGraphsUseCase.importGraphs(
                        "ds",
                        List.of(
                                new MockMultipartFile("files", fileName, null, latin1),
                                schemaFile("schema.ttl", CIM18)),
                        null,
                        listener);

        assertThat(result.failedFileNames()).containsExactly(fileName);
        assertThat(reasons).containsExactly(entry(0, reason));
        assertThat(result.importedSchemaNames()).containsExactly("schema");
        assertThat(result.importedConstraintsFileNames()).isEmpty();
    }

    @Test
    void importGraphs_constraintsFileWithOtherPrefixes_isNotAskedAbout() {
        workspaceHolding("ds", CIM16);
        constraintsFiles();

        var listener = new RecordingListener(List.of());
        var result =
                importGraphsUseCase.importGraphs(
                        "ds", List.of(file("rules.ttl", SHACL)), null, listener);

        assertThat(listener.comparison).isNull();
        assertThat(result.importedConstraintsFileNames()).containsExactly("rules.ttl");
        verify(transaction, never()).createGraph(anyString(), any(Graph.class));
    }
}
