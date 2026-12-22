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

import org.rdfarchitect.database.ConstraintsFile;

import java.util.Map;

/** Thrown when files of an upload would get names other constraints files hold. */
@Getter
public class ConstraintsFileNamesTakenException extends ResourceConflictException {

    /** The files that hold the names, by the file name of the upload. */
    private final transient Map<String, ConstraintsFile> holders;

    public ConstraintsFileNamesTakenException(Map<String, ConstraintsFile> holders) {
        super("Names that are taken: " + holders.keySet());
        this.holders = holders;
    }
}
