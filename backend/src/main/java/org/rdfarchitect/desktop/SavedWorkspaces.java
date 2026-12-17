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

import org.rdfarchitect.context.SessionContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which version of each workspace was last saved to a file, so the desktop app can warn
 * before work is lost. Undoing back to the saved version makes a workspace saved again; one that is
 * being written to counts as unsaved, and one with neither a schema nor a constraints file never
 * counts as unsaved.
 */
@Component
@Profile("desktop")
public class SavedWorkspaces {

    private record Key(String sessionId, String workspaceName) {}

    private final DatabasePort databasePort;
    private final Map<Key, WorkspaceRevision> savedRevisions = new ConcurrentHashMap<>();

    public SavedWorkspaces(DatabasePort databasePort) {
        this.databasePort = databasePort;
    }

    /** Records that the workspace of the current session was saved at the given revision. */
    public void markSaved(String workspaceName, WorkspaceRevision revision) {
        Objects.requireNonNull(revision, "revision");
        savedRevisions.put(key(workspaceName), revision);
    }

    /**
     * Records that the workspace as it stands now matches a file.
     *
     * @return {@code false} if the workspace is being written to and nothing was recorded
     */
    public boolean markSavedNow(String workspaceName) {
        var revision = WorkspaceRevision.current(databasePort, workspaceName);
        if (revision == null) {
            return false;
        }
        markSaved(workspaceName, revision);
        return true;
    }

    /** Returns the workspaces of the current session that hold changes no file has. */
    public List<String> unsavedWorkspaces() {
        return databasePort.listDatasets().stream().filter(this::isUnsaved).sorted().toList();
    }

    private boolean isUnsaved(String workspaceName) {
        try {
            var revision = WorkspaceRevision.current(databasePort, workspaceName);
            if (revision == null) {
                return true;
            }
            if (revision.equals(savedRevisions.get(key(workspaceName)))) {
                return false;
            }
            return !databasePort.isWorkspaceEmpty(workspaceName);
        } catch (ResourceNotFoundException _) {
            // Deleted since it was listed.
            return false;
        }
    }

    private static Key key(String workspaceName) {
        return new Key(SessionContext.getSessionId(), workspaceName);
    }
}
