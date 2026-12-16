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

/** CSS class that hides a class or an edge until it is laid out, so it never shows at (0, 0). */
export const PENDING_LAYOUT_CLASS = "pending-layout";

/**
 * Returns whether the editor still has to lay out a class or an edge, as the backend reports with
 * `needsLayout`: a class without a position of its own, which is shown at (0, 0), or a new edge
 * that was never routed.
 *
 * @param {object} element a class node or an edge
 * @returns {boolean} whether the element needs a layout
 */
export function needsLayout(element) {
    return element?.data?.needsLayout === true;
}

/**
 * Hides a class or an edge that needs a layout until it is laid out, see {@link laidOut}.
 *
 * @param {object} element a class node or an edge
 * @returns {object} the element, hidden if it needs a layout
 */
export function hiddenUntilLaidOut(element) {
    return needsLayout(element)
        ? { ...element, class: PENDING_LAYOUT_CLASS }
        : element;
}

/**
 * Returns the edges that are shown: neither the edge nor one of its classes is hidden until it is
 * laid out.
 *
 * @param {Array<object>} nodes the nodes of the diagram
 * @param {Array<object>} edges the edges of the diagram
 * @returns {Array<object>} the shown edges
 */
export function shownEdges(nodes, edges) {
    const hiddenClassIds = new Set(
        nodes
            .filter(node => node.class === PENDING_LAYOUT_CLASS)
            .map(node => node.id),
    );
    return edges.filter(
        edge =>
            edge.class !== PENDING_LAYOUT_CLASS &&
            !hiddenClassIds.has(edge.source) &&
            !hiddenClassIds.has(edge.target),
    );
}

/**
 * Returns a class or an edge as laid out: it no longer needs a layout and is shown.
 *
 * @param {object} element a class node or an edge
 * @returns {object} the laid out element
 */
export function laidOut(element) {
    return shown({ ...element, data: { ...element.data, needsLayout: false } });
}

/**
 * Shows a class or an edge that was hidden until it is laid out, also when it could not be laid
 * out, so it is never lost.
 *
 * @param {object} element a class node or an edge
 * @returns {object} the element without the hiding class
 */
export function shown(element) {
    if (element.class !== PENDING_LAYOUT_CLASS) {
        return element;
    }
    const visible = { ...element };
    delete visible.class;
    return visible;
}

/**
 * Returns the ids of the classes of the diagram that need a layout.
 *
 * @param {Array} diagramNodes the diagram nodes
 * @returns {Array<string>} the ids of the classes that need a layout
 */
export function classesNeedingLayout(diagramNodes) {
    return diagramNodes
        .filter(node => node.type !== LABEL_NODE_TYPE && needsLayout(node))
        .map(node => node.id);
}

/**
 * Returns the ids of the edges of the diagram that need a layout.
 *
 * @param {Array} diagramEdges the diagram edges
 * @returns {Array<string>} the ids of the edges that need a layout
 */
export function edgesNeedingLayout(diagramEdges) {
    return diagramEdges.filter(needsLayout).map(edge => edge.id);
}

/**
 * Returns the edges of the given classes, loops included.
 *
 * @param {Array} diagramEdges the diagram edges
 * @param {Array<string>} classIds the ids of the classes
 * @returns {Array<string>} the ids of the edges that start or end at one of the classes
 */
export function edgesOfClasses(diagramEdges, classIds) {
    const ids = new Set(classIds);
    return diagramEdges
        .filter(edge => ids.has(edge.source) || ids.has(edge.target))
        .map(edge => edge.id);
}

/**
 * Returns the edges to route anew after classes were moved: those between a moved class and one
 * that stayed. Edges between moved classes and loops moved along with them and keep their course.
 *
 * @param {Array} diagramEdges the diagram edges
 * @param {Array<string>} movedClassIds the ids of the moved classes
 * @returns {Set<string>} the ids of the edges to route anew
 */
export function edgesToRerouteAfterMove(diagramEdges, movedClassIds) {
    const moved = new Set(movedClassIds);
    return new Set(
        diagramEdges
            .filter(edge => moved.has(edge.source) !== moved.has(edge.target))
            .map(edge => edge.id),
    );
}

/**
 * Returns whether every class of the diagram needs a layout, so that the whole diagram has to be
 * laid out.
 *
 * @param {Array} diagramNodes the diagram nodes
 * @returns {boolean} whether the diagram has classes and none of them is laid out
 */
export function needsFullLayout(diagramNodes) {
    const classNodes = diagramNodes.filter(
        node => node.type !== LABEL_NODE_TYPE,
    );
    return classNodes.length > 0 && classNodes.every(needsLayout);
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
