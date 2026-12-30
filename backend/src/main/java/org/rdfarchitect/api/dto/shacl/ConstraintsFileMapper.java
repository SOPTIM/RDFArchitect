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

    /**
     * Maps a constraints file without its text.
     *
     * @param file the file
     * @return the file as sent to the client
     */
    ConstraintsFileDTO toDTO(ConstraintsFile file);

    /**
     * Maps constraints files without their texts.
     *
     * @param files the files
     * @return the files as sent to the client, in the same order
     */
    List<ConstraintsFileDTO> toDTOList(List<ConstraintsFile> files);

    /**
     * Maps a parse error, with an unknown line or column, {@code -1}, as {@code null}.
     *
     * @param error the parse error, {@code null} if the text parses
     * @return the parse error as sent to the client, {@code null} if there is none
     */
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
