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

import { isSelfLoop } from "../interaction/edgePointOperations.js";
import { LABEL_NODE_TYPE } from "./labelNodes.js";

/** Edges are drawn below every class. */
export const EDGE_Z_INDEX = -1;

/**
 * Raised edges are drawn above every class, including a selected one, but below the labels. See
 * NodeOrderController for the z indices classes are given.
 */
export const ELEVATED_EDGE_Z_INDEX = 1_500_000;

/**
 * Returns whether a class has a position of its own, as the backend reports with `hasLayout`. A
 * class without one is shown at (0, 0) until it is placed.
 *
 * @param {object} node a class node
 * @returns {boolean} whether the class is laid out
 */
export function hasLayout(node) {
    return node?.data?.hasLayout === true;
}

/**
 * Returns the ids of the classes of the diagram that are not laid out yet.
 *
 * @param {Array} diagramNodes the diagram nodes
 * @returns {Array<string>} the ids of the classes without layout
 */
export function classesWithoutLayout(diagramNodes) {
    return diagramNodes
        .filter(node => node.type !== LABEL_NODE_TYPE && !hasLayout(node))
        .map(node => node.id);
}

/**
 * Returns whether no class of the diagram is laid out yet, so that the whole diagram has to be
 * laid out.
 *
 * @param {Array} diagramNodes the diagram nodes
 * @returns {boolean} whether the diagram has classes and none of them is laid out
 */
export function hasNoLayout(diagramNodes) {
    const classNodes = diagramNodes.filter(
        node => node.type !== LABEL_NODE_TYPE,
    );
    return classNodes.length > 0 && !classNodes.some(hasLayout);
}

/**
 * Prepares the edges from the backend for SvelteFlow: drawn below the classes, with their docking
 * points marked, see {@link normalizeEdgeData}.
 */
export function decorateEdges(edges) {
    return edges.map(decorateEdge);
}

/**
 * Raises the given edges above every class, including selected ones, so their bend
 * points can be grabbed where other edges or classes cover them. Labels stay on top.
 * Returns the given array when no z-index changes.
 *
 * @param edges the diagram edges
 * @param isElevated whether an edge is raised, e.g. while selected or one of its labels is held
 */
export function elevateEdges(edges, isElevated) {
    let changed = false;
    const next = edges.map(edge => {
        const zIndex = isElevated(edge) ? ELEVATED_EDGE_Z_INDEX : EDGE_Z_INDEX;
        if (edge.zIndex === zIndex) {
            return edge;
        }
        changed = true;
        return { ...edge, zIndex };
    });
    return changed ? next : edges;
}

/**
 * Whether the selection raises an edge above the classes: the edited edge, i.e. the only selected
 * one, and every selected self-association. A self-association can lie entirely on its class and
 * could not be grabbed there otherwise, e.g. when the class is selected together with several of
 * its loops. Other edges are not raised when several are selected, which would slow down a box
 * selection over a large diagram.
 *
 * @param edge an edge of the diagram
 * @param editedEdgeId the id of the only selected edge, see {@link onlySelectedEdgeId}
 */
export function isRaisedBySelection(edge, editedEdgeId) {
    return edge.id === editedEdgeId || (!!edge.selected && isSelfLoop(edge));
}

/**
 * The id of the only selected edge, or null when no or several edges are selected.
 *
 * @param edges the diagram edges
 */
export function onlySelectedEdgeId(edges) {
    let selectedId = null;
    for (const edge of edges) {
        if (!edge.selected) {
            continue;
        }
        if (selectedId !== null) {
            return null;
        }
        selectedId = edge.id;
    }
    return selectedId;
}

/**
 * The bounds of a diagram including the edge points of its edges, which may lie outside
 * of the classes.
 *
 * @param nodes the diagram nodes
 * @param edges the diagram edges
 * @param getInternalNode returns the measured SvelteFlow node of an id
 * @returns the bounds, or null for an empty diagram
 */
export function getDiagramBounds(nodes, edges, getInternalNode) {
    let minX = Infinity;
    let minY = Infinity;
    let maxX = -Infinity;
    let maxY = -Infinity;

    for (const node of nodes) {
        const internalNode = getInternalNode(node.id);
        const position =
            internalNode?.internals?.positionAbsolute ?? node.position;
        const width = internalNode?.measured?.width ?? 0;
        const height = internalNode?.measured?.height ?? 0;
        minX = Math.min(minX, position.x);
        minY = Math.min(minY, position.y);
        maxX = Math.max(maxX, position.x + width);
        maxY = Math.max(maxY, position.y + height);
    }

    for (const edge of edges) {
        for (const edgePoint of edge.data?.edgePoints ?? []) {
            minX = Math.min(minX, edgePoint.x);
            minY = Math.min(minY, edgePoint.y);
            maxX = Math.max(maxX, edgePoint.x);
            maxY = Math.max(maxY, edgePoint.y);
        }
    }
    if (
        !Number.isFinite(minX) ||
        !Number.isFinite(minY) ||
        !Number.isFinite(maxX) ||
        !Number.isFinite(maxY)
    ) {
        return null;
    }

    return {
        x: minX,
        y: minY,
        width: maxX - minX,
        height: maxY - minY,
    };
}

function decorateEdge(edge) {
    return {
        ...edge,
        zIndex: EDGE_Z_INDEX,
        data: normalizeEdgeData(edge.data),
    };
}

/**
 * Normalizes edge data coming from the backend. Points arrive as { id, x, y, side } and are
 * brought into the shape used throughout the frontend, see {@link toFrontendEdgePoint}.
 */
function normalizeEdgeData(data) {
    if (!data) {
        return data;
    }
    if (!Array.isArray(data.edgePoints)) {
        return data;
    }
    return {
        ...data,
        edgePoints: data.edgePoints.map(toFrontendEdgePoint),
    };
}

/**
 * Brings a single edge point from the backend into the shape the frontend creates points in:
 * { id, x, y } for a bend point and { id, x, y, isDockingPoint, side } for a docking point, which
 * the backend marks with the side of the class it is pinned to.
 */
function toFrontendEdgePoint(point) {
    const edgePoint = { id: point.id, x: point.x, y: point.y };
    if (!point.side) {
        return edgePoint;
    }
    return { ...edgePoint, isDockingPoint: true, side: point.side };
}
