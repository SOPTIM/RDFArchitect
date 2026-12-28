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

package org.rdfarchitect.rdf.graph.wrapper;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.GraphEventManager;
import org.apache.jena.graph.GraphUtil;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.TransactionHandler;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.shared.AddDeniedException;
import org.apache.jena.shared.DeleteDeniedException;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.util.iterator.ExtendedIterator;
import org.jetbrains.annotations.NotNull;
import org.rdfarchitect.exception.graph.GraphNotInATransactionException;
import org.rdfarchitect.exception.graph.GraphNotInAWriteTransactionException;
import org.rdfarchitect.exception.graph.GraphVersionControlException;
import org.rdfarchitect.models.changelog.CapturedState;
import org.rdfarchitect.models.changelog.ChangeLogParticipant;
import org.rdfarchitect.rdf.graph.DeltaCompressible;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A {@link Graph} implementation backed by {@link DeltaCompressible} deltas. Has no lock and no
 * transaction of its own: it takes part in the transaction of the workspace that owns it, and every
 * {@link Graph} method checks against the shared {@link WorkspaceTransactionContext} that one is
 * running.
 */
public class RDFGraphDelta
        implements Graph, TransactionParticipant, DeltaSource, ChangeLogParticipant {

    private static final Logger logger = LoggerFactory.getLogger(RDFGraphDelta.class);

    private final WorkspaceTransactionContext txnContext;

    /**
     * What to enrol when this graph is written to. A graph that is the inner store of a larger
     * participant enrols that participant instead of itself, so that a changelog entry names the
     * thing the user changed rather than its implementation.
     */
    private final TransactionParticipant enrolAs;

    /**
     * The version this graph stands on. The other versions are not graphs of their own but the
     * changes that lead from one to the next, so reading does not slow down with the history.
     */
    private final Graph newestVersion;

    private final Deque<DeltaCompressible> pastDeltas;
    private DeltaCompressible currentDelta;
    private final Deque<DeltaCompressible> futureDeltas;

    public RDFGraphDelta(@NotNull Graph base, WorkspaceTransactionContext txnContext) {
        this(base, txnContext, null);
    }

    /**
     * Creates a graph that enrols {@code enrolAs} rather than itself when written to.
     *
     * @param base the initial contents, which this graph takes over and writes to
     * @param txnContext the transaction context of the owning workspace
     * @param enrolAs the participant to enrol on a write, or {@code null} for this graph itself
     */
    public RDFGraphDelta(
            @NotNull Graph base,
            WorkspaceTransactionContext txnContext,
            TransactionParticipant enrolAs) {
        this.txnContext = txnContext;
        this.enrolAs = enrolAs != null ? enrolAs : this;
        newestVersion = base;
        pastDeltas = new ArrayDeque<>();
        pastDeltas.push(new DeltaCompressible(newestVersion));
        currentDelta = new DeltaCompressible(newestVersion);
        futureDeltas = new ArrayDeque<>();
    }

    // -------------------------------------------------------------------------
    // Graph interface — all check transaction state via txnContext
    // -------------------------------------------------------------------------

    @Override
    public void add(Triple t) throws AddDeniedException {
        checkWriteTransaction();
        currentDelta.add(t);
    }

    @Override
    public void delete(Triple t) throws DeleteDeniedException {
        checkWriteTransaction();
        currentDelta.delete(t);
    }

    @Override
    public ExtendedIterator<Triple> find(Triple m) {
        checkTransaction();
        return currentDelta.find(m);
    }

    @Override
    public ExtendedIterator<Triple> find(Node s, Node p, Node o) {
        return find(
                Triple.create(
                        s != null ? s : Node.ANY,
                        p != null ? p : Node.ANY,
                        o != null ? o : Node.ANY));
    }

    @Override
    public boolean contains(Triple t) {
        checkTransaction();
        return currentDelta.contains(t);
    }

    @Override
    public boolean contains(Node s, Node p, Node o) {
        return contains(Triple.create(s, p, o));
    }

    @Override
    public boolean isIsomorphicWith(Graph g) {
        checkTransaction();
        return currentDelta.isIsomorphicWith(g);
    }

    @Override
    public void clear() {
        checkWriteTransaction();
        currentDelta.clear();
    }

    @Override
    public void remove(Node s, Node p, Node o) {
        checkWriteTransaction();
        currentDelta.remove(s, p, o);
    }

    @Override
    public void close() {
        checkWriteTransaction();
        if (!futureDeltas.isEmpty()) {
            futureDeltas.peekFirst().close();
        }
        currentDelta.close();
    }

    @Override
    public boolean isClosed() {
        checkTransaction();
        return currentDelta.isClosed();
    }

    @Override
    public boolean isEmpty() {
        checkTransaction();
        return currentDelta.isEmpty();
    }

    @Override
    public int size() {
        checkTransaction();
        return currentDelta.size();
    }

    @Override
    public TransactionHandler getTransactionHandler() {
        checkTransaction();
        return currentDelta.getTransactionHandler();
    }

    @Override
    public GraphEventManager getEventManager() {
        checkTransaction();
        return currentDelta.getEventManager();
    }

    @Override
    public PrefixMapping getPrefixMapping() {
        checkTransaction();
        if (txnContext.transactionMode() != ReadWrite.READ) {
            // A write through the mapping we hand out never reaches add() or delete(), so it
            // has to be enrolled here. The commit drops enrolments that changed nothing.
            txnContext.enroll(enrolAs);
        }
        return currentDelta.getPrefixMapping();
    }

    // -------------------------------------------------------------------------
    // TransactionParticipant
    // -------------------------------------------------------------------------

    @Override
    public void commit() {
        currentDelta.apply();
        pastDeltas.push(currentDelta);
        currentDelta = new DeltaCompressible(newestVersion);
        logger.debug("Committed transaction.");
    }

    @Override
    public void abort() {
        if (!hasChanges()) {
            logger.debug("Aborting a transaction with no changes.");
            return;
        }
        currentDelta = new DeltaCompressible(newestVersion);
        logger.debug("Aborted transaction.");
    }

    @Override
    public CapturedState capture(int versionsBack) {
        var version = versionAt(versionsBack);
        var triples = version.find().toList();
        var prefixes = Map.copyOf(version.getPrefixMapping().getNsPrefixMap());
        return () -> reinstate(triples, prefixes);
    }

    /** Returns a copy of a committed version of this graph without stepping to it. */
    private Graph versionAt(int versionsBack) {
        var wanted = RetainedVersions.at(pastDeltas, versionsBack);
        var version = GraphFactory.createDefaultGraph();
        GraphUtil.addInto(version, newestVersion);
        version.getPrefixMapping().setNsPrefixes(newestVersion.getPrefixMapping());
        for (var delta : pastDeltas) {
            if (delta == wanted) {
                break;
            }
            delta.takeBackFrom(version);
        }
        return version;
    }

    /**
     * Writes a captured state back as the smallest change that reaches it, so that the commit
     * recording the change shows what really differs rather than the whole graph twice over.
     */
    private void reinstate(List<Triple> triples, Map<String, String> prefixes) {
        var wanted = new HashSet<>(triples);
        var present = currentDelta.find().toList();
        present.stream().filter(triple -> !wanted.contains(triple)).forEach(this::delete);
        present.forEach(wanted::remove);
        wanted.forEach(this::add);
        reinstatePrefixes(prefixes);
    }

    private void reinstatePrefixes(Map<String, String> prefixes) {
        var mapping = currentDelta.getPrefixMapping();
        if (mapping.getNsPrefixMap().equals(prefixes)) {
            return;
        }
        checkWriteTransaction();
        mapping.clearNsPrefixMap();
        mapping.setNsPrefixes(prefixes);
    }

    @Override
    public void undo() {
        if (currentVersion() == 0) {
            throw new GraphVersionControlException("Cannot undo: already at the oldest version.");
        }
        var undone = pastDeltas.pop();
        undone.takeBackFrom(newestVersion);
        futureDeltas.push(undone);
        currentDelta = new DeltaCompressible(newestVersion);
    }

    @Override
    public void redo() {
        if (futureDeltas.isEmpty()) {
            throw new GraphVersionControlException("Cannot redo: already at the newest version.");
        }
        var redone = futureDeltas.pop();
        // A change folded in since the undo may have made some of its changes already.
        redone.rebaseOnto(newestVersion);
        redone.apply();
        pastDeltas.push(redone);
        currentDelta = new DeltaCompressible(newestVersion);
    }

    @Override
    public DeltaCompressible getLastDelta() {
        return pastDeltas.peek();
    }

    @Override
    public UUID versionIdAt(int versionsBack) {
        return RetainedVersions.at(pastDeltas, versionsBack).getVersionId();
    }

    @Override
    public boolean hasChanges() {
        return !currentDelta.getAdditions().isEmpty()
                || !currentDelta.getDeletions().isEmpty()
                || currentDelta.hasPrefixChanges();
    }

    // -------------------------------------------------------------------------
    // Internals
    // -------------------------------------------------------------------------

    private void checkTransaction() {
        if (!txnContext.isInTransaction()) {
            throw new GraphNotInATransactionException();
        }
    }

    private void checkWriteTransaction() {
        checkTransaction();
        if (txnContext.transactionMode() == ReadWrite.READ) {
            throw new GraphNotInAWriteTransactionException();
        }
        txnContext.enroll(enrolAs);
    }

    private int currentVersion() {
        return pastDeltas.size() - 1;
    }

    @Override
    public void discardOldestVersion() {
        if (pastDeltas.size() < 2) {
            return;
        }
        pastDeltas.removeLast();
        pastDeltas.getLast().compress();
    }

    @Override
    public void discardRedoHistory() {
        futureDeltas.clear();
    }

    @Override
    public boolean foldLastVersionIntoPrevious() {
        if (pastDeltas.size() < 2) {
            return true;
        }
        var newest = pastDeltas.pop();
        // The oldest version has nothing before it to step back to, so it needs no record of the
        // change.
        if (pastDeltas.size() > 1) {
            var previous = pastDeltas.pop();
            newest.takeBackFrom(newestVersion);
            previous.takeBackFrom(newestVersion);
            var folded = new DeltaCompressible(newestVersion);
            previous.replayOnto(folded);
            newest.replayOnto(folded);
            folded.adoptVersionId(previous.getVersionId());
            folded.apply();
            pastDeltas.push(folded);
        }
        // A version that was itself folded into, undone and is now waiting to be redone holds a
        // change the user did not make, such as the first layout of a diagram. Redoing it would
        // add that layout to the one just folded. The redo branch cannot be kept then.
        if (futureDeltas.stream().anyMatch(DeltaCompressible::isFolded)) {
            return false;
        }
        // The next version to redo was cut on top of the version just replaced. Each delta only
        // records what it adds and removes, so it can sit on the folded version instead; the
        // ones above it are built on it and follow along. This relies on the folded change and
        // the ones waiting to be redone touching different triples. The layout a diagram gets
        // when it is first opened is written for a diagram that had none, so this holds unless a
        // change laid that diagram out, was undone, and is redone after the opening; the diagram
        // would then end up with two objects for one class.
        if (!futureDeltas.isEmpty()) {
            futureDeltas.peek().rebaseOnto(newestVersion);
        }
        return true;
    }
}
