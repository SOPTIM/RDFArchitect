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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.cim.data.dto.CIMPrefixPair;
import org.rdfarchitect.services.update.dataset.UpdateDatasetService;

import java.util.List;

class UpdateDatasetServiceTest {

    private UpdateDatasetService service;
    private DatabasePort databasePort;

    private WorkspaceTransaction transaction;

    @BeforeEach
    void setUp() {
        databasePort = mock(DatabasePort.class);
        transaction = mock(WorkspaceTransaction.class);
        when(databasePort.beginTransaction(anyString(), any(ReadWrite.class)))
                .thenReturn(transaction);
        service = new UpdateDatasetService(databasePort);
    }

    @Test
    void createDataset_validWorkspaceName_callsCreateOnDatabasePort() {
        service.createDataset("test-dataset");

        verify(databasePort).createDataset("test-dataset");
    }

    @Test
    void deleteDataset_validWorkspaceName_callsDeleteOnDatabasePort() {
        service.deleteDataset("test-dataset");

        verify(databasePort).deleteDataset("test-dataset");
    }

    @Test
    void replaceNamespaces_validNamespaces_callsSetPrefixMapping() {
        var namespaces =
                List.of(
                        mockCIMPrefixPair("ex:", "http://example.org/"),
                        mockCIMPrefixPair("foaf:", "http://xmlns.com/foaf/0.1/"));

        service.replaceNamespaces("test-dataset", namespaces);

        verify(transaction).setPrefixes(any());
        verify(transaction).commit(anyString());
    }

    @Test
    void replaceNamespaces_duplicatePrefix_throwsException() {
        var namespaces =
                List.of(
                        mockCIMPrefixPair("ex:", "http://example.org/"),
                        mockCIMPrefixPair("ex:", "http://example.com/"));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.replaceNamespaces("test-dataset", namespaces));
    }

    @Test
    void replaceNamespaces_missingUri_throwsException() {
        var namespaces = List.of(new CIMPrefixPair("ex", null));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.replaceNamespaces("test-dataset", namespaces));
        verify(transaction, never()).setPrefixes(any());
    }

    @Test
    void replaceNamespaces_prefixWithColon_storesPrefixWithoutColon() {
        var namespaces = List.of(new CIMPrefixPair("ex:", "http://example.org/"));
        var captor = ArgumentCaptor.forClass(PrefixMapping.class);

        service.replaceNamespaces("test-dataset", namespaces);

        verify(transaction).setPrefixes(captor.capture());
        assertEquals("http://example.org/", captor.getValue().getNsPrefixURI("ex"));
    }

    private CIMPrefixPair mockCIMPrefixPair(String prefix, String uri) {
        var pair = mock(CIMPrefixPair.class);
        when(pair.getPrefix()).thenReturn(prefix);
        when(pair.getUri()).thenReturn(uri);
        return pair;
    }
}
