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

import {
    updateClassPositions,
    updateDatasetClassPositions,
    updateDatasetDiagramLayout,
    updateDatasetEdgeLayouts,
    updateDiagramLayout,
    updateEdgeLayouts,
} from "$lib/api/generated/index.ts";
import { versionControlStore } from "$lib/stores/versionControlStore.ts";

import { EDGE_INTERACTION_CONFIG } from "./edgeInteractionConfig.js";
import {
    dissolveCollinearBendPoints,
    getSourceDockingPoint,
    getTargetDockingPoint,
    isSelfLoop,
} from "./edgePointOperations.js";

/**
 * Whether a point of an edge is being dragged right now. Set by the component that drags the
 * points, the drag is saved once the point is dropped.
 */
export const edgePointDrag = { active: false };

/**
 * The layout of an edge as the backend stores it: the full, ordered list of its edge points from
 * the source to the target, each docking point with the side of the class it is pinned to.
 */
export function toEdgeLayoutDTO(edge) {
    const points = edge.data?.edgePoints ?? [];
    const sourceDockingPoint = getSourceDockingPoint(points);
    const targetDockingPoint = getTargetDockingPoint(points);
    return {
        kind: edge.type,
        sourceObject: edge.data?.sourceObject,
        targetObject: edge.data?.targetObject,
        sourceClass: edge.source,
        targetClass: edge.target,
        points: points.map(point => ({
            id: point.id,
            x: point.x,
            y: point.y,
            side: sideOf(point, sourceDockingPoint, targetDockingPoint),
        })),
    };
}

function sideOf(point, sourceDockingPoint, targetDockingPoint) {
    if (point === sourceDockingPoint) {
        return "source";
    }
    if (point === targetDockingPoint) {
        return "target";
    }
    return null;
}

function requestEdgeLayouts(target, edgeLayouts, keepalive) {
    if (target.schemaName) {
        return updateEdgeLayouts({
            path: {
                workspaceName: target.workspaceName,
                schemaName: target.schemaName,
                diagramUUID: target.diagramUUID,
            },
            body: edgeLayouts,
            keepalive,
        });
    }
    return updateDatasetEdgeLayouts({
        path: {
            workspaceName: target.workspaceName,
            diagramUUID: target.diagramUUID,
        },
        body: edgeLayouts,
        keepalive,
    });
}

function requestClassPositions(target, classes, keepalive) {
    if (target.schemaName) {
        return updateClassPositions({
            path: {
                workspaceName: target.workspaceName,
                schemaName: target.schemaName,
                diagramUUID: target.diagramUUID,
            },
            body: classes,
            keepalive,
        });
    }
    return updateDatasetClassPositions({
        path: {
            workspaceName: target.workspaceName,
            diagramUUID: target.diagramUUID,
        },
        body: classes,
        keepalive,
    });
}

function requestDiagramLayout(target, diagramLayout, keepalive) {
    if (target.schemaName) {
        return updateDiagramLayout({
            path: {
                workspaceName: target.workspaceName,
                schemaName: target.schemaName,
                diagramUUID: target.diagramUUID,
            },
            body: diagramLayout,
            keepalive,
        });
    }
    return updateDatasetDiagramLayout({
        path: {
            workspaceName: target.workspaceName,
            diagramUUID: target.diagramUUID,
        },
        body: diagramLayout,
        keepalive,
    });
}

function withoutDuplicateLabels(labels) {
    const seen = new Set();
    return labels.filter(label => {
        const key = `${label.identifiedObjectUUID}:${label.kind}`;
        if (seen.has(key)) {
            return false;
        }
        seen.add(key);
        return true;
    });
}

/**
 * Saves the points of the edges of the shown diagram. An edge is saved as soon as it can no longer
 * be edited, i.e. when it is deselected, when another diagram is loaded and when the page is left,
 * and before a move through the history, see {@link EdgeLayoutPersistence#saveNow}.
 * While classes are dragged, the docking points of their edges move along; those edges are saved
 * together with the classes once the drag ends. Neither a class drag nor a point drag is saved
 * before the drop.
 *
 * Before an edge is saved, its unnecessary bend points are dissolved, in the shown edge as well, so
 * a bend point that was created but never moved off the line is not stored. An edge that ends up
 * with the points it was saved with is not sent at all.
 *
 * Changes are detected by the identity of the points array of an edge, which every edit replaces.
 * The requests of an edge are sent one after another, so an older request never overwrites a newer
 * one. A new point is stored under the UUID the frontend created it with.
 *
 * Manually placed labels sit relative to the point where their edge meets the class, so they move
 * along when the edge points of their edge change. They are saved together with their edge in one
 * request.
 */
export class EdgeLayoutPersistence {
    #getEdges;
    #setEdges;
    #getTarget;
    #isReadOnly;
    #getLabelsOf;

    #target = null;
    #savedPoints = new Map();
    #persistedPoints = new Map();
    #unsavedEdges = new Map();
    #pendingRequests = new Map();
    #requestsInFlight = new Set();
    #nodeDragActive = false;
    #disposed = false;

    /**
     * @param {object} options
     * @param {() => Array} options.getEdges the edges currently shown
     * @param {(edges: Array) => void} options.setEdges replaces the edges shown
     * @param {() => {workspaceName: string, schemaName: string, diagramUUID: string}} options.getTarget
     *     the diagram currently shown, without schemaName for a diagram across the whole dataset
     * @param {() => boolean} options.isReadOnly whether the workspace may not be changed
     * @param {(edges: Array) => Array} [options.getLabelsOf] the positions of the manually placed
     *     labels of the given shown edges, saved together with them
     */
    constructor({
        getEdges,
        setEdges,
        getTarget,
        isReadOnly,
        getLabelsOf = () => [],
    }) {
        this.#getEdges = getEdges;
        this.#setEdges = setEdges;
        this.#getTarget = getTarget;
        this.#isReadOnly = isReadOnly;
        this.#getLabelsOf = getLabelsOf;
    }

    /**
     * Starts tracking the edges of a newly loaded diagram. Unsaved edges of the diagram shown
     * before are saved first.
     */
    load(edges) {
        if (this.#target !== null) {
            this.saveAll();
        }
        this.#target = this.#getTarget();
        this.#savedPoints = new Map(
            edges.map(edge => [edge.id, edge.data?.edgePoints]),
        );
        this.#persistedPoints = new Map(
            edges.map(edge => [edge.id, toEdgeLayoutDTO(edge).points]),
        );
    }

    /** Records the changed edges and saves those that can no longer be edited. */
    track(edges) {
        this.#recordChanges(edges);
        if (this.#nodeDragActive) {
            return;
        }
        const selectedEdgeIds = new Set(
            edges.filter(edge => edge.selected).map(edge => edge.id),
        );
        this.#saveUnsavedEdges(
            [...this.#unsavedEdges.keys()].filter(
                edgeId => !selectedEdgeIds.has(edgeId),
            ),
        );
    }

    /**
     * Takes the points of the given edges as saved without sending them, for points the diagram
     * moved on its own, e.g. docking points kept on the border of a resized class. Saving them would
     * clear the redo stack of the backend, e.g. right after an undo. They are sent with the next
     * change of their edge. An edge whose points were changed before, by the user, keeps that change
     * to be saved as usual, even if it was not recorded yet because a drag held it back.
     *
     * @param {Array} previousEdges the edges before the diagram moved their points
     * @param {Array} edges the edges with the moved points
     */
    acceptWithoutSaving(previousEdges, edges) {
        const previousPoints = new Map(
            previousEdges.map(edge => [edge.id, edge.data?.edgePoints]),
        );
        for (const edge of edges) {
            if (
                this.#savedPoints.has(edge.id) &&
                !this.#unsavedEdges.has(edge.id) &&
                this.#savedPoints.get(edge.id) === previousPoints.get(edge.id)
            ) {
                this.#savedPoints.set(edge.id, edge.data?.edgePoints);
            }
        }
    }

    /**
     * Saves points the editor gave edges on its own right away, e.g. the default loop of a new
     * self-association. They are sent as an automatic layout, which the backend stores without a step
     * in the history of the workspace, so they can neither be undone nor take the redo step of an
     * undo away. An edge whose points were changed before, by the user, keeps that change to be
     * saved as usual.
     *
     * @param {Array} previousEdges the edges before the editor gave them points
     * @param {Array} edges the edges with the new points
     */
    saveAutomatically(previousEdges, edges) {
        const previousPoints = new Map(
            previousEdges.map(edge => [edge.id, edge.data?.edgePoints]),
        );
        const changedEdges = edges.filter(
            edge =>
                this.#savedPoints.has(edge.id) &&
                !this.#unsavedEdges.has(edge.id) &&
                this.#savedPoints.get(edge.id) ===
                    previousPoints.get(edge.id) &&
                edge.data?.edgePoints !== previousPoints.get(edge.id),
        );
        if (changedEdges.length === 0) {
            return;
        }
        for (const edge of changedEdges) {
            this.#savedPoints.set(edge.id, edge.data?.edgePoints);
            this.#persistedPoints.set(edge.id, toEdgeLayoutDTO(edge).points);
        }
        if (this.#isReadOnly() || !this.#target?.diagramUUID) {
            return;
        }
        const target = this.#target;
        this.#enqueue(
            changedEdges.map(edge => edge.id),
            () =>
                requestDiagramLayout(target, {
                    edges: changedEdges.map(toEdgeLayoutDTO),
                    automatic: true,
                }),
        );
    }

    /** Holds the edges back until the dragged classes are saved with {@link saveDiagramLayout}. */
    beginNodeDrag() {
        this.#nodeDragActive = true;
    }

    /**
     * Saves classes, labels and edges of the shown diagram in one request. Classes that moved
     * without any edge or label are saved on their own.
     *
     * @param {object} layout
     * @param {Array} [layout.classes] the positions of the classes to save
     * @param {Array} [layout.labels] the positions of the labels to save
     * @param {"changed" | "all" | Set<string>} [layout.edgesToSave] which edges to save: the
     *     unsaved ones, all edges, e.g. after the diagram was laid out anew, or only the unsaved
     *     ones with the given ids, while the others wait for their own save. With `"all"`, the
     *     backend drops the points of the edges hidden by a filter, which do not fit the new layout
     * @param {boolean} [layout.automatic] whether the editor made the layout without the user, e.g.
     *     placed classes just added to the diagram. It then becomes part of the latest step in the
     *     history instead of a step of its own
     * @param {{name: string, classes?: Array<string>} | null} [layout.action] the layout action the
     *     user started, e.g. `REROUTE_EDGE`, and the classes it was started on, which name the step
     *     in the history, see `DiagramLayoutDTO.action` in the backend
     * @param {boolean} [layout.keepalive] whether the request has to outlive the page; it is then
     *     sent without waiting for earlier requests of the same edges
     * @returns {Promise<boolean>} whether the layout is saved, also if there was nothing to save;
     *     resolved once the request is answered
     */
    saveDiagramLayout({
        classes = [],
        labels = [],
        edgesToSave = "changed",
        automatic = false,
        action = null,
        keepalive = false,
    }) {
        const allEdges = edgesToSave === "all";
        this.#nodeDragActive = false;
        const edges = this.#getEdges();
        let changedEdges;
        if (allEdges) {
            changedEdges = edges;
            for (const edge of edges) {
                this.#savedPoints.set(edge.id, edge.data?.edgePoints);
                this.#persistedPoints.set(
                    edge.id,
                    toEdgeLayoutDTO(edge).points,
                );
                this.#unsavedEdges.delete(edge.id);
            }
        } else {
            this.#recordChanges(edges);
            changedEdges = this.#changedEdges(
                this.#takeUnsavedEdges(
                    [...this.#unsavedEdges]
                        .filter(
                            ([edgeId, unsaved]) =>
                                unsaved.target === this.#target &&
                                (edgesToSave === "changed" ||
                                    edgesToSave.has(edgeId)),
                        )
                        .map(([edgeId]) => edgeId),
                ).map(unsaved => unsaved.edge),
            );
            labels = withoutDuplicateLabels([
                ...labels,
                ...this.#getLabelsOf(changedEdges),
            ]);
        }
        if (
            this.#isReadOnly() ||
            !this.#target?.diagramUUID ||
            classes.length + labels.length + changedEdges.length === 0
        ) {
            return Promise.resolve(true);
        }
        const target = this.#target;
        if (
            !allEdges &&
            !automatic &&
            !action &&
            labels.length + changedEdges.length === 0
        ) {
            return this.#enqueue(
                [],
                () => requestClassPositions(target, classes, keepalive),
                { waitForEarlier: !keepalive },
            );
        }
        return this.#enqueue(
            changedEdges.map(edge => edge.id),
            () =>
                requestDiagramLayout(
                    target,
                    {
                        classes,
                        labels,
                        edges: changedEdges.map(toEdgeLayoutDTO),
                        allEdges,
                        automatic,
                        ...(action && {
                            action: action.name,
                            actionClasses: action.classes ?? null,
                        }),
                    },
                    keepalive,
                ),
            { waitForEarlier: !keepalive },
        );
    }

    /**
     * Saves all unsaved edges right away.
     *
     * @param {object} [options]
     * @param {boolean} [options.keepalive] whether the requests have to outlive the page; they
     *     are then sent without waiting for earlier requests of the same edges
     */
    saveAll({ keepalive = false } = {}) {
        this.#recordChanges(this.#getEdges());
        this.#saveUnsavedEdges([...this.#unsavedEdges.keys()], keepalive);
    }

    /** Whether classes or edge points are being dragged right now, so their place is not final. */
    get isDragging() {
        return this.#nodeDragActive || edgePointDrag.active;
    }

    /**
     * Saves all unsaved edges right away, the selected ones included, e.g. before an undo, which has
     * to find the change the user just made in the history.
     *
     * @returns {Promise<void>} resolved once every request sent so far is answered
     */
    async saveNow() {
        this.saveAll();
        await Promise.all(this.#requestsInFlight);
    }

    /** Saves all unsaved edges and stops touching the shown edges. */
    dispose() {
        this.saveAll();
        this.#disposed = true;
    }

    #recordChanges(edges) {
        if (this.#nodeDragActive || edgePointDrag.active) {
            return;
        }
        const readOnly = this.#isReadOnly();
        for (const edge of edges) {
            const points = edge.data?.edgePoints;
            if (
                !this.#savedPoints.has(edge.id) ||
                this.#savedPoints.get(edge.id) === points
            ) {
                continue;
            }
            this.#savedPoints.set(edge.id, points);
            if (!readOnly) {
                this.#unsavedEdges.set(edge.id, { target: this.#target, edge });
            }
        }
    }

    #takeUnsavedEdges(edgeIds) {
        const taken = [];
        for (const edgeId of edgeIds) {
            taken.push(this.#unsavedEdges.get(edgeId));
            this.#unsavedEdges.delete(edgeId);
        }
        return taken;
    }

    #saveUnsavedEdges(edgeIds, keepalive = false) {
        const edgesByTarget = new Map();
        for (const { target, edge } of this.#takeUnsavedEdges(edgeIds)) {
            if (!target?.diagramUUID) {
                continue;
            }
            if (!edgesByTarget.has(target)) {
                edgesByTarget.set(target, []);
            }
            edgesByTarget.get(target).push(edge);
        }
        for (const [target, unsavedEdges] of edgesByTarget) {
            const edges = this.#changedEdges(unsavedEdges);
            if (edges.length === 0) {
                continue;
            }
            const labels =
                target === this.#target ? this.#getLabelsOf(edges) : [];
            const send = () => {
                const edgeLayouts = edges.map(toEdgeLayoutDTO);
                return labels.length > 0
                    ? requestDiagramLayout(
                          target,
                          { labels, edges: edgeLayouts },
                          keepalive,
                      )
                    : requestEdgeLayouts(target, edgeLayouts, keepalive);
            };
            if (keepalive) {
                send();
            } else {
                this.#enqueue(
                    edges.map(edge => edge.id),
                    send,
                );
            }
        }
    }

    /**
     * The given edges without their unnecessary bend points, leaving out those that end up with
     * the points they were saved with. The remaining ones count as saved from here on.
     */
    #changedEdges(edges) {
        const changedEdges = [];
        for (const unsavedEdge of edges) {
            const edge = this.#withoutUnnecessaryBendPoints(unsavedEdge);
            const points = toEdgeLayoutDTO(edge).points;
            if (this.#samePoints(points, this.#persistedPoints.get(edge.id))) {
                continue;
            }
            this.#persistedPoints.set(edge.id, points);
            changedEdges.push(edge);
        }
        return changedEdges;
    }

    #samePoints(points, persistedPoints) {
        if (!persistedPoints || points.length !== persistedPoints.length) {
            return false;
        }
        return points.every((point, index) => {
            const persisted = persistedPoints[index];
            return (
                point.id === persisted.id &&
                point.x === persisted.x &&
                point.y === persisted.y &&
                point.side === persisted.side
            );
        });
    }

    /**
     * The edge without its unnecessary bend points. If the edge is still shown with the points it
     * is saved with, the shown edge loses them too.
     */
    #withoutUnnecessaryBendPoints(edge) {
        const points = edge.data?.edgePoints ?? [];
        const dissolved = dissolveCollinearBendPoints(
            points,
            EDGE_INTERACTION_CONFIG.collinearBendPointTolerancePx,
            isSelfLoop(edge),
        );
        if (dissolved === points) {
            return edge;
        }
        if (this.#savedPoints.get(edge.id) === points) {
            this.#savedPoints.set(edge.id, dissolved);
        }
        if (!this.#disposed) {
            this.#replaceShownPoints(edge.id, points, dissolved);
        }
        return { ...edge, data: { ...edge.data, edgePoints: dissolved } };
    }

    #replaceShownPoints(edgeId, points, nextPoints) {
        let changed = false;
        const edges = this.#getEdges().map(edge => {
            if (edge.id !== edgeId || edge.data?.edgePoints !== points) {
                return edge;
            }
            changed = true;
            return { ...edge, data: { ...edge.data, edgePoints: nextPoints } };
        });
        if (changed) {
            this.#setEdges(edges);
        }
    }

    /**
     * Sends a request once the earlier requests of the given edges are answered. If the request
     * fails, its edges no longer count as saved, so their next save sends them in any case.
     */
    /** Sends a request after the earlier ones of the same edges; resolves to whether it succeeded. */
    #enqueue(edgeIds, send, { waitForEarlier = true } = {}) {
        const earlierRequests = edgeIds
            .map(edgeId => this.#pendingRequests.get(edgeId))
            .filter(Boolean);
        const sent = waitForEarlier
            ? Promise.all(earlierRequests).then(send)
            : send();
        const request = sent
            .then(versionControlStore.refreshAfterSave)
            .then(({ error }) => {
                if (error) {
                    throw error;
                }
                return true;
            })
            .catch(error => {
                for (const edgeId of edgeIds) {
                    this.#persistedPoints.delete(edgeId);
                }
                console.error("Saving the edge layout failed:", error);
                return false;
            })
            .finally(() => {
                this.#requestsInFlight.delete(request);
                for (const edgeId of edgeIds) {
                    if (this.#pendingRequests.get(edgeId) === request) {
                        this.#pendingRequests.delete(edgeId);
                    }
                }
            });
        this.#requestsInFlight.add(request);
        for (const edgeId of edgeIds) {
            this.#pendingRequests.set(edgeId, request);
        }
        return request;
    }
}
