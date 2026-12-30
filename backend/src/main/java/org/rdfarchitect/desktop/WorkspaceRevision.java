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

package org.rdfarchitect.desktop;

import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.desktop.InvalidDesktopRequestException;

import java.util.UUID;

/**
 * Where a workspace stands, as far as a workspace file is concerned. Two equal revisions write the
 * same file. Holds whether editing is disabled and the linked Git commit, because the file records
 * them and the history does not.
 *
 * @param gitCommitId the commit the workspace is linked to, or {@code null} if there is none
 */
public record WorkspaceRevision(UUID changeId, String gitCommitId, boolean readOnly) {

    private static final String READ_ONLY = ":read-only";
    private static final String EDITABLE = ":editable";
    private static final String COMMIT_SEPARATOR = "@";

    /** Returns where the workspace stands now, or {@code null} while another thread writes it. */
    public static WorkspaceRevision current(DatabasePort databasePort, String workspaceName) {
        var changeId = databasePort.currentChangeId(workspaceName);
        if (changeId == null) {
            return null;
        }
        var gitLink = databasePort.getGitLink(workspaceName);
        return new WorkspaceRevision(
                changeId,
                gitLink == null ? null : gitLink.commitId(),
                databasePort.isReadOnly(workspaceName));
    }

    /**
     * Reads a revision back from its {@link #version()}.
     *
     * @throws InvalidDesktopRequestException if the text is no version
     */
    public static WorkspaceRevision ofVersion(String version) {
        try {
            if (version.endsWith(READ_ONLY)) {
                return ofVersion(version, READ_ONLY, true);
            }
            if (version.endsWith(EDITABLE)) {
                return ofVersion(version, EDITABLE, false);
            }
        } catch (IllegalArgumentException _) {
            // Not a UUID in front of the suffix.
        }
        throw new InvalidDesktopRequestException("Not a workspace version: " + version);
    }

    /** Returns the revision as text, which a window passes back once it has saved the file. */
    public String version() {
        return changeId
                + (gitCommitId == null ? "" : COMMIT_SEPARATOR + gitCommitId)
                + (readOnly ? READ_ONLY : EDITABLE);
    }

    private static WorkspaceRevision ofVersion(String version, String suffix, boolean readOnly) {
        var parts =
                version.substring(0, version.length() - suffix.length()).split(COMMIT_SEPARATOR, 2);
        return new WorkspaceRevision(
                UUID.fromString(parts[0]), parts.length == 2 ? parts[1] : null, readOnly);
    }
}
