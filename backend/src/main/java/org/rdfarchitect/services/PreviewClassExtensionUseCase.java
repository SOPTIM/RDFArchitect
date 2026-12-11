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

package org.rdfarchitect.services;

import org.rdfarchitect.database.GraphIdentifier;

import java.util.List;

public interface PreviewClassExtensionUseCase {

    /**
     * Lists the superclasses that extending classes with their inheritance would create in another
     * graph. Nothing is changed.
     *
     * @param workspaceName the dataset the classes belong to
     * @param classUUIDs the uuids of the classes to be extended, either the ones they carry in a
     *     graph or the ones of their merged classes
     * @param newGraph the identifier of the graph the classes are to be extended into
     * @return the IRIs of the superclasses, sorted by local name
     */
    List<String> previewExtension(
            String workspaceName, List<String> classUUIDs, GraphIdentifier newGraph);
}
