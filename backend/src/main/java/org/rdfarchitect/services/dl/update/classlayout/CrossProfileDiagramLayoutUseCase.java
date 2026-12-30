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

package org.rdfarchitect.services.dl.update.classlayout;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface CrossProfileDiagramLayoutUseCase {

    /**
     * Moves the layout of a class whose IRI has changed to its new identity in the diagrams of the
     * workspace, together with the edges and labels of the class, so they keep their course. A
     * diagram that still shows a class with the old IRI, e.g. from another schema, keeps the layout
     * for it.
     *
     * @param workspaceName the literal name of the dataset
     * @param oldMergedUuid the UUID derived from the old class IRI
     * @param newMergedUuid the UUID derived from the new class IRI
     * @param newClassUri the full IRI of the renamed class
     * @param renamedProperties the UUIDs derived from the old IRIs of the properties of the class
     *     that changed with it, mapped to the UUIDs derived from their new IRIs
     * @param diagramsShowingOldClass the diagrams that still show a class with the old IRI
     */
    void migrateLayoutToNewClassUri(
            String workspaceName,
            UUID oldMergedUuid,
            UUID newMergedUuid,
            String newClassUri,
            Map<UUID, UUID> renamedProperties,
            Set<UUID> diagramsShowingOldClass);
}
