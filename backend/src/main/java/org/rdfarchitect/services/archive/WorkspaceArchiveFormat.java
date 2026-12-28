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

package org.rdfarchitect.services.archive;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.UUID;
import java.util.regex.Pattern;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class WorkspaceArchiveFormat {

    public static final String FORMAT_VERSION = "1.2";

    // Not .zip: the schema import unpacks every zip and would take layout.ttl for a schema.
    public static final String FILE_EXTENSION = ".rdfa";

    public static final String MANIFEST = "manifest.json";
    public static final String SCHEMA = "schema.ttl";

    /** The custom SHACL of a schema up to format 1.1, empty since format 1.2. */
    public static final String SHACL = "shacl.ttl";

    public static final String LAYOUT = "layout.ttl";
    public static final String DIAGRAMS = "diagrams.json";
    public static final String COLORS = "colors.json";
    public static final String NAMESPACES = "namespaces.json";
    public static final String CONSTRAINTS_FILES = "shacl/";
    public static final String CONSTRAINTS_FILES_INDEX = CONSTRAINTS_FILES + "index.json";

    // A schema name is a valid file name, so it names the folder of its schema as it is. The
    // folders get a directory of their own to never clash with the files at the top level.
    private static final String SCHEMAS_DIRECTORY = "schemas/";

    private static final Pattern UNSAFE_FILE_NAME_CHARACTERS =
            Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");

    public static String schemaEntry(String schemaName, String file) {
        return SCHEMAS_DIRECTORY + schemaName + "/" + file;
    }

    public static String constraintsFileEntry(UUID id) {
        return CONSTRAINTS_FILES + id + ".ttl";
    }

    public static String fileNameFor(String workspaceName) {
        var safeName = UNSAFE_FILE_NAME_CHARACTERS.matcher(workspaceName).replaceAll("_").strip();
        return (safeName.isEmpty() ? "workspace" : safeName) + FILE_EXTENSION;
    }
}
