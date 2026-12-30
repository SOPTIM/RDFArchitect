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

package org.rdfarchitect.database.inmemory;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.rdfarchitect.database.DatabaseConnection;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.models.changelog.HistoryPosition;
import org.rdfarchitect.models.changelog.RevertScope;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;
import org.rdfarchitect.models.changelog.WorkspaceHistoryStep;
import org.rdfarchitect.models.git.GitLink;

import java.util.List;
import java.util.UUID;

@RequiredArgsConstructor
public class InMemoryDatabaseAdapter implements DatabasePort {

    private final InMemoryDatabase database;

    @Override
    public WorkspaceTransaction beginTransaction(String workspaceName, ReadWrite mode) {
        return database.beginTransaction(workspaceName, mode);
    }

    @Override
    public boolean canUndo(String workspaceName) {
        return database.canUndo(workspaceName);
    }

    @Override
    public WorkspaceChangeLogEntry undoPreview(String workspaceName) {
        return database.undoPreview(workspaceName);
    }

    @Override
    public boolean canRedo(String workspaceName) {
        return database.canRedo(workspaceName);
    }

    @Override
    public WorkspaceHistoryStep undo(String workspaceName) {
        return database.undo(workspaceName);
    }

    @Override
    public WorkspaceHistoryStep undoIfLatest(String workspaceName, UUID changeId) {
        return database.undoIfLatest(workspaceName, changeId);
    }

    @Override
    public WorkspaceHistoryStep redo(String workspaceName) {
        return database.redo(workspaceName);
    }

    @Override
    public WorkspaceHistoryStep restoreToVersion(
            String workspaceName,
            UUID versionId,
            RevertScope scope,
            HistoryPosition expectedPosition) {
        return database.restoreToVersion(workspaceName, versionId, scope, expectedPosition);
    }

    @Override
    public List<WorkspaceChangeLogEntry> listChanges(String workspaceName) {
        return database.listChanges(workspaceName);
    }

    @Override
    public UUID workspaceId(String workspaceName) {
        return database.workspaceId(workspaceName);
    }

    @Override
    public UUID currentChangeId(String workspaceName) {
        return database.currentChangeId(workspaceName);
    }

    @Override
    public boolean isWorkspaceEmpty(String workspaceName) {
        return database.isWorkspaceEmpty(workspaceName);
    }

    @Override
    public PrefixMapping getPrefixMapping(String workspaceName) {
        return database.getPrefixMapping(workspaceName);
    }

    @Override
    public List<String> listSchemaNames(String workspaceName) {
        return database.listSchemaNames(workspaceName);
    }

    @Override
    public void persist(DatabaseConnection databaseConnection, GraphIdentifier graphIdentifier) {
        database.writeToDatabase(databaseConnection, graphIdentifier);
    }

    @Override
    public List<String> listDatasets() {
        return database.listDatasets();
    }

    @Override
    public void createDataset(String workspaceName) {
        database.createDataset(workspaceName);
    }

    @Override
    public void createWorkspaceIfAbsent(String workspaceName) {
        database.createWorkspaceIfAbsent(workspaceName);
    }

    @Override
    public void deleteDataset(String workspaceName) {
        database.deleteDataset(workspaceName);
    }

    @Override
    public void renameDataset(String oldWorkspaceName, String newWorkspaceName) {
        database.renameDataset(oldWorkspaceName, newWorkspaceName);
    }

    @Override
    public void fetchFromDatabase(DatabaseConnection databaseConnection) {
        database.fetchFromDatabase(databaseConnection);
    }

    @Override
    public void fetchSnapshot(DatabaseConnection databaseConnection, String base64Token) {
        database.fetchSnapshot(databaseConnection, base64Token);
    }

    @Override
    public boolean isReadOnly(String workspaceName) {
        return database.isReadOnly(workspaceName);
    }

    @Override
    public void enableEditing(String workspaceName) {
        database.enableEditing(workspaceName);
    }

    @Override
    public void disableEditing(String workspaceName) {
        database.disableEditing(workspaceName);
    }

    @Override
    public GitLink getGitLink(String workspaceName) {
        return database.getGitLink(workspaceName);
    }

    @Override
    public void setGitLink(String workspaceName, GitLink gitLink) {
        database.setGitLink(workspaceName, gitLink);
    }
}
