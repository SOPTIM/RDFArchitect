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

package org.rdfarchitect.services.desktop;

/** Reads a workspace file registered to be opened. */
public interface GetOpenRequestFileUseCase {

    /**
     * Reads the file of an open request.
     *
     * @param requestId the open request, see {@link RequestOpenFileUseCase}
     * @return the file
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if there is no such
     *     request or the file cannot be read
     */
    OpenRequestFile getOpenRequestFile(String requestId);
}
