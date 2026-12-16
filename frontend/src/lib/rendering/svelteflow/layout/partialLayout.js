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

/**
 * Partial layout: places single classes into an existing layout and routes single edges, while
 * every other class keeps its position.
 *
 * New classes are placed in groups of classes that are connected among each other:
 * 1. ELK lays out only the new classes and their neighborhood. Each group takes over the offset this
 *    layout gives it to its placed neighbors, see {@link proposePositions}.
 * 2. The search in freeSpotSearch.js moves each group as a block to the best free spot near that
 *    proposed position.
 *
 * The edges of the placed classes and the further edges asked for are then routed by edgeRouter.js.
 */

import { EDGE_INTERACTION_CONFIG } from "../interaction/edgeInteractionConfig.js";
import {
    createSelfLoopPoints,
    isDockingPoint,
} from "../interaction/edgePointOperations.js";
import { compareEdges, prepareRouting, routePrepared } from "./edgeRouter.js";
import { layoutDiagram } from "./elkLayout.js";
import { placeGroups } from "./freeSpotSearch.js";
import { LAYOUT_SPACING, PARTIAL_LAYOUT_CONFIG } from "./layoutConfig.js";
import { boundingBox, centerOf, exitPoint, rectOf } from "./layoutGeometry.js";

const { neighborhoodHops, maxNeighborhoodSize } =
    PARTIAL_LAYOUT_CONFIG.placement;

/**
 * Places the given classes into the layout and routes the given edges together with the edges of
 * the placed classes. A self-association that is routed gets its default loop. Every other class
 * keeps its position. The result is the same for the same diagram, whatever order its nodes and edges
 * come in. If routing fails or takes too long after classes were placed, the placement is kept and
 * the edges are drawn straight, so the work is not lost.
 *
 * @param {object} input what to lay out
 * @param {Array} input.classNodes the class nodes of the diagram
 * @param {Array} input.edges the edges of the diagram
 * @param {Set<string>} [input.classIds] the ids of the classes to place; they have to be measured
 * @param {Set<string>} [input.edgeIds] the ids of further edges to route
 * @param {number} [input.routingTimeoutMs] how long routing the edges may take before it is given
 *     up with a {@link RoutingTimeoutError}
 * @returns {Promise<{positions: Map<string, {x: number, y: number}>, routes: Map<string, Array<{x: number, y: number, role: string}>>, routingFailed: boolean}>}
 *     the new positions of the placed classes, the points of the routed edges, and whether the
 *     edges are straight because routing failed
 * @throws {Error} if a class to place is not measured yet
 * @throws {RoutingTimeoutError} if routing the edges takes longer than `routingTimeoutMs`
 */
export async function computePartialLayout({
    classNodes,
    edges,
    classIds = new Set(),
    edgeIds = new Set(),
    routingTimeoutMs = PARTIAL_LAYOUT_CONFIG.routing.workerTimeoutMs,
}) {
    const positions =
        classIds.size > 0
            ? await placeClasses(classNodes, edges, classIds)
            : new Map();
    const placedNodes = classNodes.map(node =>
        positions.has(node.id)
            ? { ...node, position: positions.get(node.id) }
            : node,
    );
    const edgesToRoute = new Set(edgeIds);
    edges
        .filter(edge => classIds.has(edge.source) || classIds.has(edge.target))
        .forEach(edge => edgesToRoute.add(edge.id));
    let routes;
    let routingFailed = false;
    try {
        routes = await routeEdgesInBackground(
            placedNodes,
            edges,
            edgesToRoute,
            routingTimeoutMs,
        );
    } catch (error) {
        if (positions.size === 0) {
            throw error;
        }
        console.warn("Routing failed, the edges stay straight:", error);
        routes = straightRoutes(placedNodes, edges, edgesToRoute);
        routingFailed = true;
    }
    const nodesById = new Map(placedNodes.map(node => [node.id, node]));
    for (const edge of edges) {
        const node = nodesById.get(edge.source);
        if (edgesToRoute.has(edge.id) && edge.source === edge.target && node) {
            routes.set(edge.id, defaultSelfLoop(rectOf(node)));
        }
    }
    return { positions, routes, routingFailed };
}

function straightRoutes(classNodes, edges, edgeIds) {
    const rects = new Map(classNodes.map(node => [node.id, rectOf(node)]));
    const routes = new Map();
    for (const edge of edges) {
        const source = rects.get(edge.source);
        const target = rects.get(edge.target);
        if (!edgeIds.has(edge.id) || !source || !target || source === target) {
            continue;
        }
        const start = centerOf(source);
        const end = centerOf(target);
        const from = exitPoint(source, start, end);
        const to = exitPoint(target, end, start);
        routes.set(edge.id, [
            { x: from.x, y: from.y, role: "source" },
            { x: to.x, y: to.y, role: "target" },
        ]);
    }
    return routes;
}

function defaultSelfLoop(rect) {
    return createSelfLoopPoints(
        rect,
        EDGE_INTERACTION_CONFIG.selfLoopHeightPx,
    ).map(point => ({
        x: point.x,
        y: point.y,
        role: isDockingPoint(point) ? point.side : "bend",
    }));
}

/**
 * Runs the edge router in a web worker of its own, see edgeRouter.worker.js, so that routing many
 * long edges in a large diagram does not freeze the page. Routes on the main thread where there are
 * no web workers, e.g. in tests. Fails if the worker fails or takes longer than `timeoutMs`.
 */
async function routeEdgesInBackground(classNodes, edges, edgeIds, timeoutMs) {
    const prepared = prepareRouting(classNodes, edges, edgeIds);
    if (prepared.edgesToRoute.length === 0) {
        return new Map();
    }
    if (typeof Worker === "undefined") {
        return routePrepared(prepared);
    }
    const worker = new Worker(
        new URL("./edgeRouter.worker.js", import.meta.url),
        {
            type: "module",
        },
    );
    try {
        return await new Promise((resolve, reject) => {
            const timeout = setTimeout(
                () => reject(new RoutingTimeoutError()),
                timeoutMs,
            );
            worker.onmessage = ({ data }) => {
                clearTimeout(timeout);
                if (data.error) {
                    reject(new Error(data.error));
                } else {
                    resolve(new Map(data.routes));
                }
            };
            worker.onerror = event => {
                clearTimeout(timeout);
                reject(new Error(event.message));
            };
            worker.postMessage(prepared);
        });
    } finally {
        worker.terminate();
    }
}

/** Places the given classes next to the classes they are connected with, see {@link computePartialLayout}. */
async function placeClasses(classNodes, edges, classIds) {
    const diagram = prepareDiagram(classNodes, edges, classIds);
    if (diagram.targets.some(({ id }) => !diagram.rects.get(id).width)) {
        throw new Error("Classes can only be placed once they are measured.");
    }
    return placeGroups(diagram, await proposePositions(diagram));
}

/** Collects what the placement needs, sorted, so that the result never depends on the input order. */
function prepareDiagram(classNodes, edges, classIds) {
    const nodes = [...classNodes].sort((a, b) =>
        a.id < b.id ? -1 : a.id > b.id ? 1 : 0,
    );
    const nodeIds = new Set(nodes.map(node => node.id));
    const ownEdges = edges
        .filter(
            edge =>
                edge.source !== edge.target &&
                nodeIds.has(edge.source) &&
                nodeIds.has(edge.target),
        )
        .sort(compareEdges);
    const fixedIds = new Set(
        nodes.map(node => node.id).filter(id => !classIds.has(id)),
    );
    const targets = nodes.filter(node => classIds.has(node.id));
    const neighbors = new Map(nodes.map(node => [node.id, []]));
    for (const edge of ownEdges) {
        neighbors.get(edge.source).push(edge.target);
        neighbors.get(edge.target).push(edge.source);
    }
    neighbors.forEach(list => list.sort());
    const diagram = {
        nodes,
        edges: ownEdges,
        rects: new Map(nodes.map(node => [node.id, rectOf(node)])),
        fixedIds,
        targets,
        neighbors,
        groups: connectedGroups(targets, neighbors),
    };
    diagram.typeUsers = typeUsersOf(diagram);
    return diagram;
}

/**
 * For each new class without an edge to a placed class: the placed classes it is connected to by an
 * attribute type, in either direction, e.g. the classes using an enumeration as attribute type. An
 * attribute names its type by label only, so only labels that are unique in the diagram count.
 */
function typeUsersOf({ nodes, targets, neighbors, fixedIds }) {
    const labelCounts = new Map();
    nodes.forEach(({ data }) =>
        labelCounts.set(data?.label, (labelCounts.get(data?.label) ?? 0) + 1),
    );
    const isUnique = label => labelCounts.get(label) === 1;
    const typesOf = node =>
        (node.data?.attributes ?? []).map(attribute => attribute.type);
    const typeUsers = new Map();
    for (const target of targets) {
        if (neighbors.get(target.id).some(id => fixedIds.has(id))) {
            continue;
        }
        const label = target.data?.label;
        const ownTypes = new Set(typesOf(target).filter(isUnique));
        const users = nodes
            .filter(
                node =>
                    fixedIds.has(node.id) &&
                    ((isUnique(label) && typesOf(node).includes(label)) ||
                        ownTypes.has(node.data?.label)),
            )
            .map(node => node.id);
        if (users.length > 0) {
            typeUsers.set(target.id, users);
        }
    }
    return typeUsers;
}

/** The new classes split into groups of classes that are connected among each other. */
function connectedGroups(targets, neighbors) {
    const targetIds = new Set(targets.map(node => node.id));
    const seen = new Set();
    const groups = [];
    for (const { id: start } of targets) {
        if (seen.has(start)) {
            continue;
        }
        seen.add(start);
        const group = [start];
        for (let i = 0; i < group.length; i++) {
            for (const next of neighbors.get(group[i])) {
                if (targetIds.has(next) && !seen.has(next)) {
                    seen.add(next);
                    group.push(next);
                }
            }
        }
        groups.push(group.sort());
    }
    return groups;
}

/** The placed classes connected to a group by an edge. */
function placedNeighborsOf(group, diagram) {
    return [
        ...new Set(
            group.flatMap(id =>
                diagram.neighbors
                    .get(id)
                    .filter(next => diagram.fixedIds.has(next)),
            ),
        ),
    ].sort();
}

/**
 * Proposes a position for every new class. A group connected to placed classes by edges keeps the
 * offset the ELK layout of the neighborhood gives it to these classes, see
 * {@link adviseFromNeighborhood}. Any other group goes right of a placed neighbor, of a class
 * connected to it by an attribute type, or else of the whole diagram, arranged as ELK laid it out.
 */
async function proposePositions(diagram) {
    const needsElk = diagram.groups.some(
        group =>
            group.length > 1 || placedNeighborsOf(group, diagram).length > 0,
    );
    const advice = needsElk ? await adviseFromNeighborhood(diagram) : new Map();
    const bounds = boundingBox(
        [...diagram.fixedIds].map(id => diagram.rects.get(id)),
    );
    const proposals = new Map();
    for (const group of diagram.groups) {
        const neighbors = placedNeighborsOf(group, diagram);
        const anchors = neighbors.filter(id => advice.has(id));
        if (anchors.length > 0) {
            const shift = axis =>
                median(
                    anchors.map(
                        id =>
                            diagram.rects.get(id)[axis] - advice.get(id)[axis],
                    ),
                );
            const dx = shift("x");
            const dy = shift("y");
            group.forEach(id =>
                proposals.set(id, {
                    x: advice.get(id).x + dx,
                    y: advice.get(id).y + dy,
                }),
            );
            continue;
        }
        const anchor =
            neighbors[0] ??
            group.flatMap(id => diagram.typeUsers.get(id) ?? []).sort()[0];
        const rightOf = anchor ? diagram.rects.get(anchor) : bounds;
        const x = rightOf
            ? rightOf.x + rightOf.width + LAYOUT_SPACING.betweenLayers
            : 0;
        const y = rightOf?.y ?? 0;
        const laidOut = group.map(id => ({
            ...diagram.rects.get(id),
            ...(advice.get(id) ?? { x: 0, y: 0 }),
        }));
        const origin = boundingBox(laidOut);
        laidOut.forEach(rect =>
            proposals.set(rect.id, {
                x: x + rect.x - origin.x,
                y: y + rect.y - origin.y,
            }),
        );
    }
    return proposals;
}

/**
 * Lays out the new classes together with the classes up to `neighborhoodHops` edges away from them,
 * closest first and at most `maxNeighborhoodSize`, with the ELK configuration of the full layout.
 * Laying out only the neighborhood keeps this fast also in diagrams with hundreds of classes, where a
 * full layout takes minutes.
 */
async function adviseFromNeighborhood(diagram) {
    const ids = new Set(diagram.targets.map(node => node.id));
    let frontier = [...ids];
    for (
        let hop = 0;
        hop < neighborhoodHops && ids.size < maxNeighborhoodSize;
        hop++
    ) {
        frontier = [
            ...new Set(frontier.flatMap(id => diagram.neighbors.get(id))),
        ]
            .filter(id => !ids.has(id))
            .sort()
            .slice(0, maxNeighborhoodSize - ids.size);
        frontier.forEach(id => ids.add(id));
    }
    const { nodes } = await layoutDiagram(
        diagram.nodes
            .filter(node => ids.has(node.id))
            .map(node => {
                const { width, height } = diagram.rects.get(node.id);
                return { ...node, measured: { width, height } };
            }),
        diagram.edges.filter(
            edge => ids.has(edge.source) && ids.has(edge.target),
        ),
    );
    return new Map(nodes.map(node => [node.id, node.position]));
}

function median(values) {
    const sorted = [...values].sort((a, b) => a - b);
    const middle = Math.floor(sorted.length / 2);
    return sorted.length % 2
        ? sorted[middle]
        : (sorted[middle - 1] + sorted[middle]) / 2;
}

/** Thrown when routing the edges takes longer than it may, see {@link computePartialLayout}. */
export class RoutingTimeoutError extends Error {
    constructor() {
        super("Routing the edges took too long.");
        this.name = "RoutingTimeoutError";
    }
}
