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

package org.rdfarchitect.database;

import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.rdfarchitect.models.changelog.HistoryPosition;
import org.rdfarchitect.models.changelog.RevertScope;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;
import org.rdfarchitect.models.changelog.WorkspaceHistoryStep;
import org.rdfarchitect.models.git.GitLink;

import java.util.List;
import java.util.UUID;

public interface DatabasePort {

    /**
     * Begins a transaction on a workspace. Graphs, custom diagrams and layout are reachable only
     * through the returned transaction, so that a change spanning several graphs commits or rolls
     * back as a whole.
     *
     * @param workspaceName literal workspace name
     * @param mode the transaction mode
     * @return the running transaction, to be used in try-with-resources
     */
    WorkspaceTransaction beginTransaction(String workspaceName, ReadWrite mode);

    /**
     * Returns whether the workspace has a change that can be undone.
     *
     * @param workspaceName literal workspace name
     * @return {@code true} if there is something to undo
     */
    boolean canUndo(String workspaceName);

    /**
     * Returns the change the next undo would take back, or {@code null} if there is none.
     *
     * @param workspaceName the workspace to inspect
     * @return the change an undo would take back
     */
    WorkspaceChangeLogEntry undoPreview(String workspaceName);

    /**
     * Returns whether the workspace has an undone change that can be reapplied.
     *
     * @param workspaceName literal workspace name
     * @return {@code true} if there is something to redo
     */
    boolean canRedo(String workspaceName);

    /**
     * Rolls back the most recent change anywhere in the workspace.
     *
     * @param workspaceName literal workspace name
     * @return the change that was undone
     */
    WorkspaceHistoryStep undo(String workspaceName);

    /**
     * Rolls back the most recent change, provided it is still the given one. The caller read it
     * from the undo preview, and another change may have landed since.
     *
     * @param workspaceName literal workspace name
     * @param changeId the change the undo preview showed
     * @return the change that was undone
     * @throws org.rdfarchitect.exception.graph.UndoTargetChangedException if the most recent change
     *     is a different one; nothing is undone then
     */
    WorkspaceHistoryStep undoIfLatest(String workspaceName, UUID changeId);

    /**
     * Reapplies the most recently undone change of the workspace.
     *
     * @param workspaceName literal workspace name
     * @return the change that was redone
     */
    WorkspaceHistoryStep redo(String workspaceName);

    /**
     * Puts the workspace back the way the given version left it. The whole workspace is moved by
     * stepping through the history; a restore held to certain graphs is recorded as a new change.
     *
     * @param workspaceName literal workspace name
     * @param versionId the change to restore to
     * @param scope how much of the workspace to put back
     * @param expectedPosition where the workspace stood in its history when the restore was
     *     confirmed, or {@code null} to restore without checking
     * @return what was restored, or a step without a change if the scope covered nothing
     * @throws org.rdfarchitect.exception.graph.RestoreTargetChangedException if the workspace
     *     stands on a different change by now
     */
    WorkspaceHistoryStep restoreToVersion(
            String workspaceName,
            UUID versionId,
            RevertScope scope,
            HistoryPosition expectedPosition);

    /**
     * Returns the recorded changes of the workspace, newest first.
     *
     * @param workspaceName literal workspace name
     * @return the change history
     */
    List<WorkspaceChangeLogEntry> listChanges(String workspaceName);

    /**
     * Returns an id the workspace keeps for as long as it exists: through every change, undo and
     * rename. A workspace deleted and created anew under the same name gets another one.
     *
     * @param workspaceName literal workspace name
     * @return the id of the workspace
     */
    UUID workspaceId(String workspaceName);

    /**
     * Returns the change the workspace currently stands on. An undo moves it back to the change
     * before, so a workspace stepped back to where it stood earlier reports the same id again.
     *
     * @param workspaceName literal workspace name
     * @return the id of the current change, or {@code null} while another thread is writing to the
     *     workspace
     */
    UUID currentChangeId(String workspaceName);

    /**
     * Returns whether the workspace holds neither a schema nor a constraints file. Does not wait
     * for a thread that is writing to the workspace; while one is, the answer is {@code false},
     * because the write may add either.
     *
     * @param workspaceName literal workspace name
     * @return whether the workspace is empty
     */
    boolean isWorkspaceEmpty(String workspaceName);

    /**
     * Loads the namespace prefix mapping for the dataset.
     *
     * @param workspaceName literal dataset name
     * @return prefix mapping associated with the dataset
     */
    PrefixMapping getPrefixMapping(String workspaceName);

    /**
     * Lists all schema names belonging to the dataset.
     *
     * @param workspaceName literal dataset name
     * @return schema names within the dataset
     */
    List<String> listSchemaNames(String workspaceName);

    /**
     * Persists pending changes of the graph to the backing database.
     *
     * @param databaseConnection resolved database connection
     * @param graphIdentifier identifies dataset and schema name
     */
    void persist(DatabaseConnection databaseConnection, GraphIdentifier graphIdentifier);

    /**
     * Lists all available dataset names.
     *
     * @return dataset names managed by the persistence layer
     */
    List<String> listDatasets();

    /**
     * Creates an empty dataset without any graphs.
     *
     * @param workspaceName the literal dataset name to create
     * @throws org.rdfarchitect.exception.database.ResourceConflictException if a dataset with that
     *     name already exists
     */
    void createDataset(String workspaceName);

    /**
     * Creates the workspace unless it already exists. For uploads that address a workspace by name
     * and are expected to bring it into existence; everything else must create it explicitly.
     *
     * @param workspaceName the literal workspace name
     */
    void createWorkspaceIfAbsent(String workspaceName);

    /**
     * Removes the dataset identified by {@code workspaceName} and clears all graphs that belong to
     * it.
     *
     * @param workspaceName the literal dataset name to delete
     */
    void deleteDataset(String workspaceName);

    /**
     * Renames a dataset, keeping all of its graphs, diagrams and namespaces.
     *
     * @param oldWorkspaceName the current literal dataset name
     * @param newWorkspaceName the literal dataset name to rename to
     */
    void renameDataset(String oldWorkspaceName, String newWorkspaceName);

    /**
     * Synchronizes dataset metadata and graph structure from the backing database.
     *
     * @param databaseConnection resolved database connection
     */
    void fetchFromDatabase(DatabaseConnection databaseConnection);

    /**
     * Loads a snapshot represented by {@code base64Token} into the resolved connection.
     *
     * @param databaseConnection resolved database connection
     * @param base64Token base64 encoded snapshot payload
     */
    void fetchSnapshot(DatabaseConnection databaseConnection, String base64Token);

    /**
     * Indicates whether the dataset is currently read-only.
     *
     * @param workspaceName literal dataset name
     * @return {@code true} if editing is disabled, otherwise {@code false}
     */
    boolean isReadOnly(String workspaceName);

    /**
     * Enables editing operations on the dataset.
     *
     * @param workspaceName literal dataset name
     */
    void enableEditing(String workspaceName);

    /**
     * Disables editing operations on the dataset, turning it read-only again.
     *
     * @param workspaceName literal dataset name
     */
    void disableEditing(String workspaceName);

    /**
     * Returns where the workspace was imported from in Git.
     *
     * @param workspaceName literal workspace name
     * @return the Git link, or {@code null} if the workspace did not come from Git
     */
    GitLink getGitLink(String workspaceName);

    /**
     * Sets where the workspace was imported from in Git. The link survives a rename.
     *
     * @param workspaceName literal workspace name
     * @param gitLink the Git link, or {@code null} to remove it
     */
    void setGitLink(String workspaceName, GitLink gitLink);
}
