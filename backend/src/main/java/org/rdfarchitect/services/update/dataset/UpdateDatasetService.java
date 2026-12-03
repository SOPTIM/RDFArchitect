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

package org.rdfarchitect.services.update.dataset;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.impl.PrefixMappingImpl;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.models.cim.data.dto.CIMPrefixPair;
import org.rdfarchitect.rdf.RDFUtils;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UpdateDatasetService
        implements CreateDatasetUseCase,
                DeleteDatasetUseCase,
                RenameDatasetUseCase,
                ReplaceNamespacesUseCase {

    private final DatabasePort databasePort;

    @Override
    public void createDataset(String workspaceName) {
        databasePort.createDataset(workspaceName);
    }

    @Override
    public void deleteDataset(String workspaceName) {
        databasePort.deleteDataset(workspaceName);
    }

    @Override
    public void renameDataset(String oldWorkspaceName, String newWorkspaceName) {
        databasePort.renameDataset(oldWorkspaceName, newWorkspaceName);
    }

    @Override
    public void replaceNamespaces(String workspaceName, List<CIMPrefixPair> namespaces) {
        var prefixMapping = new PrefixMappingImpl();
        for (var namespace : namespaces) {
            var prefix = RDFUtils.withoutColon(namespace.getPrefix());
            if (namespace.getUri() == null || namespace.getUri().isBlank()) {
                throw new IllegalArgumentException("Missing namespace URI for prefix: " + prefix);
            }
            if (prefixMapping.getNsPrefixURI(prefix) != null) {
                throw new IllegalArgumentException(
                        "Duplicate namespace prefix detected: " + prefix);
            }
            prefixMapping.setNsPrefix(prefix, namespace.getUri());
        }
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            transaction.setPrefixes(prefixMapping);
            transaction.commit("Changed the namespace prefixes");
        }
    }
}
