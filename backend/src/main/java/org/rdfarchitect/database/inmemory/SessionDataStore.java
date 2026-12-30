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

import org.apache.jena.graph.Graph;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.sparql.graph.PrefixMappingReadOnly;
import org.rdfarchitect.database.DatabaseConnection;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.SchemaIri;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.exception.database.DataAccessException;
import org.rdfarchitect.models.changelog.HistoryPosition;
import org.rdfarchitect.models.changelog.RevertScope;
import org.rdfarchitect.models.changelog.WorkspaceChangeLogEntry;
import org.rdfarchitect.models.changelog.WorkspaceHistoryStep;
import org.rdfarchitect.models.git.GitLink;

import java.util.List;
import java.util.UUID;

public interface SessionDataStore {

    /**
     * Wraps {@code graph} in a {@link Dataset} so it can be queried with SPARQL. A graph with a
     * name becomes the named graph {@link SchemaIri#of(String)} gives for that name, which is where
     * {@code CIMBaseQueryBuilder} and {@code CIMBaseUpdateBuilder} look for it; a graph without a
     * name becomes the default graph.
     *
     * @param graph the graph to wrap
     * @param schemaName the graph name, or null for an unnamed graph
     * @return the dataset holding {@code graph}
     */
    static Dataset wrapGraphInDataset(Graph graph, String schemaName) {
        if (schemaName == null) {
            return DatasetFactory.wrap(ModelFactory.createModelForGraph(graph));
        }
        return DatasetFactory.createGeneral()
                .addNamedModel(SchemaIri.of(schemaName), ModelFactory.createModelForGraph(graph));
    }

    /**
     * Creates an empty Dataset without any graphs. If the dataset already exists, nothing happens.
     *
     * @param workspaceName The name of the Dataset to be created.
     */
    void createDataset(String workspaceName);

    /**
     * Creates the dataset unless the session already holds one under that name.
     *
     * @param workspaceName The name of the Dataset to be created.
     * @return whether this call was the one that created it
     */
    boolean createDatasetIfAbsent(String workspaceName);

    /**
     * Deletes a complete Dataset with all containing graphs. Waits for ongoing transactions on
     * individual graphs before deleting.
     *
     * @param workspaceName The name of the Dataset to be deleted.
     */
    void deleteDataset(String workspaceName);

    /**
     * Renames a Dataset, keeping all of its graphs, diagrams and namespaces.
     *
     * @param oldWorkspaceName The current name of the Dataset.
     * @param newWorkspaceName The name to rename the Dataset to.
     * @throws DataAccessException if the Dataset does not exist or the new name is already taken.
     */
    void renameDataset(String oldWorkspaceName, String newWorkspaceName);

    /**
     * Lists the names of all workspaces of this session.
     *
     * @return the workspace names
     */
    List<String> listDatasets();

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
     * Rolls the workspace back to the given version.
     *
     * @param workspaceName literal workspace name
     * @param versionId the change to restore to
     * @param scope how much of the workspace to put back
     * @param expectedPosition where the workspace stood in its history when the restore was
     *     confirmed, or {@code null} to restore without checking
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
     * Checks whether a Graph exists in a specified dataset.
     *
     * @param graphIdentifier The identifier of the graph, which includes the dataset name and the
     *     schema name.
     * @return True if the graph exists, otherwise False.
     */
    boolean containsGraph(GraphIdentifier graphIdentifier);

    /**
     * List all graphs contained in a specified Dataset
     *
     * @param workspaceName The name of the dataset.
     * @return A list of SchemaNames
     * @throws DataAccessException if the dataset does not exist.
     */
    List<String> listSchemaNames(String workspaceName);

    /**
     * Lists the prefixes belonging to a specified dataset.
     *
     * @param workspaceName The name of the dataset.
     * @return {@link PrefixMappingReadOnly}
     * @throws DataAccessException if the dataset does not exist.
     */
    PrefixMappingReadOnly getPrefixMapping(String workspaceName);

    /**
     * Writes a specified graph to a database.
     *
     * @param databaseConnection The connection to the persistent Database.
     * @param graphIdentifier The identifier of the graph, which includes the dataset name and the
     *     schema name.
     * @throws DataAccessException if the dataset or graph does not exist.
     */
    void writeToDatabase(DatabaseConnection databaseConnection, GraphIdentifier graphIdentifier);

    /**
     * Drops the contents of this {@link SessionDataStoreImpl} and releases all its resources, then
     * fetches the state of an external database and writes it to this {@link SessionDataStoreImpl}.
     *
     * @param databaseConnection The connection to the external Database.
     */
    void fetchFromDatabase(DatabaseConnection databaseConnection);

    /**
     * Fetches the snapshot identified by the provided Base64 token and inserts it into the
     * currently displayed data.
     *
     * @param databaseConnection The connection to the external Database.
     * @param base64Token The Base64 token under which the snapshot has been persisted in the
     *     database
     */
    void fetchSnapshot(DatabaseConnection databaseConnection, String base64Token);

    /**
     * Checks if a dataset is currently set to read-only.
     *
     * @param workspaceName The name of the dataset.
     * @return true if the dataset is set to read-only, otherwise false
     * @throws DataAccessException if the dataset or graph does not exist.
     */
    boolean isReadOnly(String workspaceName);

    /**
     * Enables editing for a read-only dataset
     *
     * @param workspaceName The name of the dataset.
     * @throws DataAccessException if the dataset does not exist.
     */
    void enableEditing(String workspaceName);

    /**
     * Disables editing for a dataset, making it read-only again.
     *
     * @param workspaceName The name of the dataset.
     * @throws DataAccessException if the dataset does not exist.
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
