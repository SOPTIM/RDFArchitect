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

package org.rdfarchitect.services.update.classes.enumentries;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.ReadWrite;
import org.rdfarchitect.api.dto.enumentries.EnumEntryDTO;
import org.rdfarchitect.api.dto.enumentries.EnumEntryMapper;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.models.cim.queries.update.CIMUpdates;
import org.rdfarchitect.services.ChangeDescriptions;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UpdateEnumEntriesService implements ReplaceOrCreateEnumEntryUseCase {

    private final DatabasePort databasePort;
    private final EnumEntryMapper mapper;

    @Override
    public UUID replaceOrCreateEnumEntry(
            GraphIdentifier graphIdentifier, UUID classUUID, EnumEntryDTO enumEntryDTO) {
        if (enumEntryDTO.getLabel() == null || enumEntryDTO.getLabel().trim().isEmpty()) {
            throw new IllegalArgumentException("New enum entry label cannot be null or empty");
        }
        var isNew = enumEntryDTO.getUuid() == null;
        if (isNew) {
            enumEntryDTO.setUuid(UUID.randomUUID());
        }
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.WRITE)) {
            CIMUpdates.replaceEnumEntry(
                    transaction.graph(graphIdentifier.schemaName()).getRdfGraph(),
                    databasePort.getPrefixMapping(graphIdentifier.workspaceName()),
                    classUUID,
                    mapper.toCIMObject(enumEntryDTO));
            transaction.commit(
                    ChangeDescriptions.actionOn(
                            isNew ? "Created" : "Replaced",
                            "enum entry",
                            ChangeDescriptions.name(enumEntryDTO.getLabel())));
        }
        return enumEntryDTO.getUuid();
    }
}
