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

package org.rdfarchitect.services.shacl.profiles;

import org.rdfarchitect.api.dto.shacl.ProfileDTO;

import java.util.List;

public interface ListProfilesUseCase {

    /**
     * Lists the profiles that the PROF files of a workspace describe, with the schemas and
     * constraints files that belong to them.
     *
     * @param workspaceName the workspace
     * @return the profiles, ordered by token
     */
    List<ProfileDTO> listProfiles(String workspaceName);
}
