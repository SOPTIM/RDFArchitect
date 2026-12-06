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

package org.rdfarchitect.api.dto.desktop;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/** What a window of the desktop app needs to know about the session, sent with each heartbeat. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DesktopStatusDTO {

    /** Changes when the backend restarts, which loses the workspaces a window showed. */
    private String instanceId;

    /** The workspaces holding changes that no file has, sorted by name. */
    private List<String> unsavedWorkspaces;

    /** The workspaces whose file the backend writes itself on Save, sorted by name. */
    private List<String> workspacesWithFile;

    /** The id of each workspace by its name; it stays through renames. */
    private Map<String, String> workspaceIds;
}
