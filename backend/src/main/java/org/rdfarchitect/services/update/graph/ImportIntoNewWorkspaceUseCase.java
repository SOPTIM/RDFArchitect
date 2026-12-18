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

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface ImportIntoNewWorkspaceUseCase {

    /**
     * Starts importing graph files into a new workspace and returns immediately. The job creates
     * the workspace when it stores the first schema, and deletes it again if the import is
     * cancelled, fails or imports no schema, before the job reports its end. A workspace that
     * already existed when the job started is never deleted.
     *
     * @param workspaceName the name of the new workspace, which must not exist yet
     * @param files the graph files to import
     * @return the id of the started job, followed like the job of any other import
     */
    UUID startImportIntoNewWorkspace(String workspaceName, List<MultipartFile> files);
}
