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

import org.apache.jena.graph.Graph;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.rdfarchitect.database.inmemory.diagrams.CustomDiagram;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A running transaction on one workspace, and the only way to reach its contents.
 *
 * <p>Transactions belong to the workspace, not to the individual graph, so that a change spanning
 * several graphs — copying a class from one into another, deleting two at once — commits or rolls
 * back as a whole. Because graphs are reachable only through a running transaction, accessing one
 * without a transaction is not something that has to be checked at runtime: it does not compile.
 *
 * <p>Must be used in try-with-resources. Nesting is allowed and joins the running transaction; only
 * the outermost block takes and releases the workspace lock and writes a changelog entry.
 */
public interface WorkspaceTransaction extends AutoCloseable {

    /**
     * Returns the graph identified by {@code schemaName} for the duration of this transaction.
     *
     * @param schemaName the schema name
     * @return the graph's contents
     */
    GraphContext graph(String schemaName);

    /**
     * Returns the URIs of the graphs the workspace currently holds.
     *
     * @return the schema names
     */
    List<String> schemaNames();

    /**
     * Returns the custom diagrams defined on the workspace itself, as opposed to those defined on
     * one of its graphs.
     *
     * @return the workspace's custom diagrams by id
     */
    Map<UUID, CustomDiagram> diagrams();

    /**
     * Returns the constraints files of the workspace. Changes to the map in a write transaction are
     * recorded; putting a file equal to the one it replaces records nothing.
     *
     * @return the constraints files by id
     */
    Map<UUID, ConstraintsFile> constraintsFiles();

    /**
     * Returns the graph the text of a constraints file parses to. It is parsed once per revision
     * and shared between transactions, so it must not be changed.
     *
     * @param file a constraints file of the workspace
     * @return the graph with the prefixes the text declares, {@code null} if the text does not
     *     parse
     */
    Graph constraintsGraph(ConstraintsFile file);

    /**
     * Returns the graph of a constraints file if its text has been parsed already, without parsing
     * it. Like {@link #constraintsGraph}, the graph is shared and must not be changed.
     *
     * @param file a constraints file of the workspace
     * @return the graph, {@code null} if the text has not been parsed yet or does not parse
     */
    Graph parsedConstraintsGraph(ConstraintsFile file);

    /**
     * Keeps a graph that {@link ConstraintsFile#parseGraph} returned outside a transaction, so that
     * later transactions find it parsed. Does nothing if the workspace no longer holds the file's
     * revision or already has a graph for it.
     *
     * @param file a constraints file of the workspace
     * @param graph the graph its text parses to, which must not be changed afterwards
     */
    void keepConstraintsGraph(ConstraintsFile file, Graph graph);

    /**
     * Returns the layout of the workspace's own diagrams.
     *
     * @return the workspace diagram layout
     */
    DiagramLayout layout();

    /**
     * Returns the colours the graphs of the workspace are drawn in.
     *
     * @return the schema colours of the workspace
     */
    WorkspaceColors workspaceColors();

    /**
     * Returns the id of the workspace's cross-profile diagram. It identifies the workspace's merged
     * view for as long as the session lasts and is not something a change can alter.
     *
     * @return the diagram id
     */
    UUID crossProfileDiagramId();

    /** Sets the cross-profile diagram id as a workspace file states it, outside the history. */
    void setCrossProfileDiagramId(UUID crossProfileDiagramId);

    /**
     * Returns the namespace prefixes shared by all graphs of the workspace.
     *
     * @return the prefix mapping
     */
    PrefixMapping prefixes();

    /**
     * Creates or replaces the graph registered under {@code schemaName}.
     *
     * @param schemaName the schema name
     * @param graph the graph's initial contents
     */
    void createGraph(String schemaName, Graph graph);

    /**
     * Removes the graph identified by {@code schemaName}. Does nothing if it does not exist.
     *
     * @param schemaName the schema name
     */
    void deleteGraph(String schemaName);

    /**
     * Registers the graph known as {@code oldSchemaName} under {@code newSchemaName} and rewrites
     * every reference to it in the workspace. The graph keeps its contents and its history.
     *
     * @param oldSchemaName the schema name to rename
     * @param newSchemaName the schema name to rename to
     */
    void renameGraph(String oldSchemaName, String newSchemaName);

    /**
     * Replaces the namespace prefixes shared by all graphs of the workspace.
     *
     * @param prefixMapping the prefixes to set
     */
    void setPrefixes(PrefixMapping prefixMapping);

    /**
     * Returns the mode this transaction was opened in.
     *
     * @return the transaction mode
     */
    ReadWrite mode();

    /**
     * Commits the changes of this transaction. Every commit names what it did, so that the change
     * can be recognised in the changelog. Only the outermost commit records an entry; an inner
     * commit contributes its message to that entry, which keeps one user action one undo step.
     *
     * @param message what the change did
     */
    void commit(String message);

    /**
     * Commits without adding a step to the history, for a change the user did not make and cannot
     * mean to undo. Only valid on the outermost transaction.
     */
    void commitWithoutHistory();

    /**
     * Rolls back the whole transaction, including the levels that enclose this one. Any further
     * write fails, so that a caller that catches the failure cannot commit the remains.
     */
    void abort();

    /**
     * Leaves this transaction level, rolling back if the outermost level is left with uncommitted
     * changes.
     */
    @Override
    void close();
}
