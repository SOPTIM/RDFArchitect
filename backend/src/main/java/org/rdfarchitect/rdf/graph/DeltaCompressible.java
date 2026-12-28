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

package org.rdfarchitect.rdf.graph;

import lombok.Getter;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.GraphMemFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.graph.compose.CompositionBase;
import org.apache.jena.graph.impl.SimpleEventManager;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.util.iterator.ExtendedIterator;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * Graph operation for wrapping a base graph and leaving it unchanged while recording all the
 * attempted updates for later access, until {@link #apply()} writes them into the base graph.
 *
 * <p>The behavior of this class is not well-defined if triples are added to or removed from the
 * base graph, the additions graph, or the deletions graph while this graph is in use.
 */
public class DeltaCompressible extends CompositionBase {

    /** -- GETTER -- Answer the base graph. */
    @Getter private Graph base;

    /** -- GETTER -- Answer the graph of all triples added. */
    @Getter private Graph additions;

    /** -- GETTER -- Answer the graph of all triples removed. */
    @Getter private Graph deletions;

    /**
     * Records prefix changes as a delta over the base graph's prefix mapping, mirroring the way
     * {@link #additions} and {@link #deletions} record triple changes.
     */
    private DeltaPrefixMapping prefixMapping;

    @Getter private UUID versionId = UUID.randomUUID();

    /** The prefixes the base had before this delta was applied, {@code null} if it kept them. */
    private Map<String, String> prefixesBefore;

    /**
     * -- GETTER -- Answer whether this delta was folded from two versions, one of them a change the
     * user did not make.
     */
    @Getter private boolean folded;

    /**
     * Takes over the identity of the version this delta replaces.
     *
     * <p>Only for folding two versions into one: the result is still the version the changelog
     * recorded, with more content in it, so it has to keep answering to the same id.
     *
     * @param replaced the id of the version being folded into this one
     */
    public void adoptVersionId(UUID replaced) {
        this.versionId = replaced;
        this.folded = true;
    }

    public DeltaCompressible(@NotNull Graph base) {
        super();
        this.base = base;
        this.additions = GraphMemFactory.createDefaultGraph();
        this.deletions = GraphMemFactory.createDefaultGraph();
        this.prefixMapping = new DeltaPrefixMapping(base.getPrefixMapping());
    }

    /**
     * Writes what this delta changes into its base.
     *
     * <p>From then on the delta only records how the base got there: it can be {@link #takeBackFrom
     * taken back}, but it must not be read as a graph again.
     */
    public void apply() {
        prefixesBefore = hasPrefixChanges() ? base.getPrefixMapping().getNsPrefixMap() : null;
        replayOnto(base);
    }

    /**
     * Makes the changes of this delta to a graph.
     *
     * @param graph the graph to change
     */
    public void replayOnto(@NotNull Graph graph) {
        deletions.find().forEachRemaining(graph::delete);
        additions.find().forEachRemaining(graph::add);
        var prefixes = graph.getPrefixMapping();
        prefixMapping.getDeletedPrefixes().keySet().forEach(prefixes::removeNsPrefix);
        prefixes.setNsPrefixes(prefixMapping.getAddedPrefixes());
    }

    /**
     * Takes the changes of this delta out of a graph again.
     *
     * <p>That is exact because a delta records only what differs from its base: no addition was
     * there before, and every deletion was.
     *
     * @param graph a graph in the state the base was in right after {@link #apply()}
     */
    public void takeBackFrom(@NotNull Graph graph) {
        additions.find().forEachRemaining(graph::delete);
        deletions.find().forEachRemaining(graph::add);
        if (prefixesBefore != null) {
            graph.getPrefixMapping().clearNsPrefixMap().setNsPrefixes(prefixesBefore);
        }
    }

    /**
     * Forgets what this delta changed. Only for the oldest version kept, which is never taken back.
     */
    public void compress() {
        additions = GraphMemFactory.createDefaultGraph();
        deletions = GraphMemFactory.createDefaultGraph();
        prefixMapping = new DeltaPrefixMapping(base.getPrefixMapping());
        prefixesBefore = null;
    }

    /**
     * Puts this delta on top of a different base while keeping what it changes: the same triples
     * and prefixes are added and removed, measured against the new base.
     *
     * <p>The additions and deletions graphs stay the same objects, so whoever holds on to them —
     * the changelog keeps references for showing what a change did — still sees this delta. They
     * are only written to if the new base differs in a triple this delta touches.
     *
     * <p>The triples are not reconciled: an addition the new base already holds and a deletion it
     * no longer holds drop out, and nothing else is compared. That is only sound when the new base
     * differs from the old one in triples this delta does not touch. Where both write about the
     * same subject, say two positions for one diagram object, the result holds both.
     *
     * @param newBase the graph this delta now applies to
     */
    public void rebaseOnto(@NotNull Graph newBase) {
        var addedPrefixes = prefixMapping.getAddedPrefixes();
        var deletedPrefixes = prefixMapping.getDeletedPrefixes();

        base = newBase;
        additions.find().filterKeep(base::contains).toList().forEach(additions::delete);
        deletions.find().filterDrop(base::contains).toList().forEach(deletions::delete);
        prefixMapping = new DeltaPrefixMapping(base.getPrefixMapping());
        deletedPrefixes.keySet().forEach(prefixMapping::removeNsPrefix);
        prefixMapping.setNsPrefixes(addedPrefixes);
    }

    /** Add the triple to the graph, ie add it to the additions, remove it from the removals. */
    @Override
    public void performAdd(Triple t) {
        if (!base.contains(t)) {
            additions.add(t);
        }
        deletions.delete(t);
    }

    /** Remove the triple, ie, remove it from the adds, add it to the removals. */
    @Override
    public void performDelete(Triple t) {
        additions.delete(t);
        if (base.contains(t)) {
            deletions.add(t);
        }
    }

    /**
     * Find all the base triples matching tm, exclude the ones that are deleted, add the ones that
     * have been added.
     */
    @Override
    protected ExtendedIterator<Triple> graphBaseFind(Triple t) {
        ExtendedIterator<Triple> iterator =
                base.find(t).filterDrop(deletions::contains).andThen(additions.find(t));
        return SimpleEventManager.notifyingRemove(this, iterator);
    }

    /**
     * Returns the delta-aware prefix mapping. Writes are recorded as additions/deletions over the
     * base prefix mapping; reads fold the delta over the base.
     */
    @Override
    public PrefixMapping getPrefixMapping() {
        return prefixMapping;
    }

    /**
     * @return {@code true} if any prefix has been added or removed relative to the base
     */
    public boolean hasPrefixChanges() {
        return prefixMapping.hasChanges();
    }

    @Override
    public void close() {
        super.close();
        if (!base.isClosed()) {
            base.close();
        }
        additions.close();
        deletions.close();
    }

    @Override
    protected int graphBaseSize() {
        return base.size() + additions.size() - deletions.size();
    }
}
