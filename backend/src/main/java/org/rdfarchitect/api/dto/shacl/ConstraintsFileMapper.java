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

package org.rdfarchitect.api.dto.shacl;

import org.mapstruct.Mapper;
import org.rdfarchitect.database.ConstraintsFile;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ConstraintsFileMapper {

    ConstraintsFileDTO toDTO(ConstraintsFile file);

    List<ConstraintsFileDTO> toDTOList(List<ConstraintsFile> files);

    /** Maps an unknown line or column, {@code -1}, to {@code null}. */
    default ConstraintsFileDTO.ParseErrorDTO toDTO(ConstraintsFile.ParseError error) {
        if (error == null) {
            return null;
        }
        return new ConstraintsFileDTO.ParseErrorDTO(
                error.line() < 0 ? null : error.line(),
                error.column() < 0 ? null : error.column(),
                error.message());
    }
}
