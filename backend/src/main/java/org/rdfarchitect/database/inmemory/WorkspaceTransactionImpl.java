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
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.PrefixMapping;
import org.rdfarchitect.database.ConstraintsFile;
import org.rdfarchitect.database.GraphContext;
import org.rdfarchitect.database.WorkspaceTransaction;
import org.rdfarchitect.database.inmemory.diagrams.ClassInDiagram;
import org.rdfarchitect.database.inmemory.diagrams.CustomDiagram;
import org.rdfarchitect.database.inmemory.diagrams.CustomDiagramCollection;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.exception.database.ResourceNotFoundException;
import org.rdfarchitect.rdf.graph.wrapper.DiagramLayoutDelta;
import org.rdfarchitect.rdf.graph.wrapper.WorkspaceTransactionContext;
import org.rdfarchitect.services.diagrams.CrossProfileUtils;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A running transaction on a workspace, and the only place where the graphs of one are created,
 * renamed and deleted: those changes reach the graph collection, the prefixes and the schema
 * colours together, which is something only a transaction can promise.
 *
 * <p>Handed out by {@link Workspace#begin(ReadWrite)}, which has already taken the lock and told
 * the context that a transaction is running. This is the handle to it and gives both back on {@link
 * #close()}.
 */
final class WorkspaceTransactionImpl implements WorkspaceTransaction {

    private final Workspace workspace;

    private final WorkspaceTransactionContext txnContext;
    private final TransactionCoordinator coordinator;
    private final GraphCollection graphs;
    private final CustomDiagramCollection customDiagrams;
    private final DiagramLayoutDelta diagramLayout;
    private final WorkspaceColorInfo workspaceColorInfo;
    private final WorkspacePrefixes prefixes;
    private final ConstraintsFileCollection constraintsFiles;

    private boolean closed;

    WorkspaceTransactionImpl(Workspace workspace) {
        this.workspace = workspace;
        this.txnContext = workspace.getTxnContext();
        this.coordinator = workspace.getCoordinator();
        this.graphs = workspace.getGraphs();
        this.customDiagrams = workspace.getCustomDiagrams();
        this.diagramLayout = workspace.getDiagramLayout();
        this.workspaceColorInfo = workspace.getWorkspaceColorInfo();
        this.prefixes = workspace.getPrefixes();
        this.constraintsFiles = workspace.getConstraintsFiles();
    }

    @Override
    public GraphContext graph(String schemaName) {
        return workspace.getGraphWithContext(schemaName);
    }

    @Override
    public List<String> schemaNames() {
        return graphs.uris();
    }

    @Override
    public Map<UUID, CustomDiagram> diagrams() {
        return customDiagrams.get();
    }

    @Override
    public Map<UUID, ConstraintsFile> constraintsFiles() {
        return constraintsFiles.get();
    }

    @Override
    public Graph constraintsGraph(ConstraintsFile file) {
        return constraintsFiles.graph(file);
    }

    @Override
    public Graph parsedConstraintsGraph(ConstraintsFile file) {
        return constraintsFiles.parsedGraph(file);
    }

    @Override
    public void keepConstraintsGraph(ConstraintsFile file, Graph graph) {
        constraintsFiles.keepGraph(file, graph);
    }

    @Override
    public DiagramLayoutDelta layout() {
        return diagramLayout;
    }

    @Override
    public WorkspaceColorInfo workspaceColors() {
        return workspaceColorInfo;
    }

    @Override
    public UUID crossProfileDiagramId() {
        return workspace.getCrossProfileDiagramUUID();
    }

    @Override
    public void setCrossProfileDiagramId(UUID crossProfileDiagramId) {
        workspace.setCrossProfileDiagramUUID(crossProfileDiagramId);
    }

    @Override
    public PrefixMapping prefixes() {
        return prefixes.readOnlyView();
    }

    @Override
    public void createGraph(String schemaName, Graph newGraph) {
        graphs.put(schemaName, new GraphWithContext(newGraph, txnContext));
        prefixes.addAll(newGraph.getPrefixMapping());
        workspaceColorInfo.setColor(schemaName, CrossProfileUtils.generateRandomDarkColor());
    }

    @Override
    public void deleteGraph(String schemaName) {
        graphs.remove(schemaName);
        workspaceColorInfo.removeColor(schemaName);
    }

    @Override
    public void renameGraph(String oldSchemaName, String newSchemaName) {
        if (oldSchemaName.equals(newSchemaName)) {
            return;
        }
        if (!graphs.contains(oldSchemaName)) {
            throw new ResourceNotFoundException("Schema " + oldSchemaName + " does not exist.");
        }
        if (graphs.contains(newSchemaName)) {
            throw new ResourceConflictException(
                    "A schema named " + newSchemaName + " already exists.");
        }
        graphs.rename(oldSchemaName, newSchemaName);
        renameGraphInDiagrams(oldSchemaName, newSchemaName);
        workspaceColorInfo.renameGraph(oldSchemaName, newSchemaName);
    }

    @Override
    public void setPrefixes(PrefixMapping prefixMapping) {
        prefixes.setAll(prefixMapping);
    }

    @Override
    public ReadWrite mode() {
        return txnContext.transactionMode();
    }

    @Override
    public void commit(String message) {
        coordinator.commit(message);
    }

    @Override
    public void commitWithoutHistory() {
        coordinator.commitWithoutHistory();
    }

    @Override
    public void abort() {
        coordinator.abort();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        end();
    }

    private void renameGraphInDiagrams(String oldSchemaName, String newSchemaName) {
        var renamed = Map.of(oldSchemaName, newSchemaName);
        rewriteSchemaNames(customDiagrams.get().values(), renamed);
        for (var graph : graphs.view().values()) {
            rewriteSchemaNames(graph.getCustomDiagrams().values(), renamed);
        }
    }

    /**
     * Points the classes of the diagrams at the names their graphs have now.
     *
     * <p>Every reference is looked up once, so that two graphs which swapped their names are not
     * rewritten back and forth.
     *
     * @param diagrams the diagrams to rewrite
     * @param renamed the name each renamed graph has now, by the name it had
     */
    static void rewriteSchemaNames(
            Collection<CustomDiagram> diagrams, Map<String, String> renamed) {
        for (var diagram : diagrams) {
            var classes = diagram.getClasses();
            if (classes.stream().noneMatch(entry -> renamed.containsKey(entry.getSchemaName()))) {
                continue;
            }
            diagram.setClasses(
                    classes.stream()
                            .map(
                                    entry ->
                                            renamed.containsKey(entry.getSchemaName())
                                                    ? new ClassInDiagram(
                                                            entry.getUuid(),
                                                            renamed.get(entry.getSchemaName()))
                                                    : entry)
                            .toList());
        }
    }

    private void end() {
        var mode = txnContext.transactionMode();
        try {
            if (txnContext.isOutermost() && mode == ReadWrite.WRITE && !txnContext.isAborted()) {
                coordinator.finishOutermostWrite();
            }
        } finally {
            if (txnContext.end()) {
                workspace.lockFor(mode).unlock();
            }
        }
    }
}
