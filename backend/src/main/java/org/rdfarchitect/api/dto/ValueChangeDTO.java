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

package org.rdfarchitect.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ValueChangeDTO {

    /** What the value is called — the prefix, the schema the colour belongs to. */
    private String key;

    /** What it was, or {@code null} if the change brought it into existence. */
    private String before;

    /** What it became, or {@code null} if the change removed it. */
    private String after;

    /** The versions of the constraints file the value stands for, {@code null} for other values. */
    private FileChangeDTO file;
}
