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

package org.rdfarchitect.services.workspace;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.ReadWrite;
import org.rdfarchitect.api.dto.workspace.WorkspaceColorDataDTO;
import org.rdfarchitect.database.DatabasePort;
import org.springframework.stereotype.Service;

import java.util.HashMap;

@Service
@RequiredArgsConstructor
public class WorkspaceColorService implements WorkspaceColorUseCase {

    private final DatabasePort databasePort;

    @Override
    public WorkspaceColorDataDTO getWorkspaceColors(String workspaceName) {
        var colorsDTO = new WorkspaceColorDataDTO(new HashMap<>());
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            for (var schemaName : transaction.schemaNames()) {
                colorsDTO
                        .getSchemaColors()
                        .put(schemaName, transaction.workspaceColors().getColor(schemaName));
            }
        }
        return colorsDTO;
    }

    @Override
    public void replaceWorkspaceColors(String workspaceName, WorkspaceColorDataDTO dto) {
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
            for (var schemaName : transaction.schemaNames()) {
                if (dto.getSchemaColors().containsKey(schemaName)) {
                    transaction
                            .workspaceColors()
                            .setColor(schemaName, dto.getSchemaColors().get(schemaName));
                }
            }
            transaction.commit("Changed the schema colours");
        }
    }
}
