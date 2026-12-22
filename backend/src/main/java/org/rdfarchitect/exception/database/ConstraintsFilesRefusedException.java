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

package org.rdfarchitect.exception.database;

import lombok.Getter;

import org.rdfarchitect.api.dto.shacl.RefusedUploadDTO;
import org.springframework.http.HttpStatus;

import java.util.List;

/** Thrown when files of an upload cannot be imported as constraints files. */
@Getter
public class ConstraintsFilesRefusedException extends DatabaseException {

    /** Every file that cannot be imported. */
    private final transient List<RefusedUploadDTO> refused;

    public ConstraintsFilesRefusedException(List<RefusedUploadDTO> refused) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "Files that cannot be imported: " + refused);
        this.refused = List.copyOf(refused);
    }
}
