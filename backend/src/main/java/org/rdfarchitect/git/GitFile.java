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

package org.rdfarchitect.git;

import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.services.archive.WorkspaceArchiveFormat;

import java.util.Locale;

/**
 * A file read from a Git repository.
 *
 * @param name the file name, without the folder
 * @param content the content of the file
 */
public record GitFile(String name, byte[] content) {
    public static boolean isArchive(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    public static boolean isWorkspace(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(WorkspaceArchiveFormat.FILE_EXTENSION);
    }

    public static boolean isImportable(String name) {
        return isWorkspace(name) || isArchive(name) || RDFFileLanguages.of(name) != null;
    }
}
