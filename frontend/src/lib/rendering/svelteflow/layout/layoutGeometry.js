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
 * Rectangle and segment geometry shared by the partial layout and the edge router. Rectangles have
 * the shape of `Rect` from edgeUtils.ts, `{x, y, width, height}` with `x`/`y` in the top left corner,
 * in flow units.
 */

import {
    getBendPoints,
    getEdgePoints,
    getSourceDockingPoint,
    getTargetDockingPoint,
} from "../interaction/edgePointOperations.js";

/** Cell size of the grid index, about the size of a class. */
const INDEX_CELL_SIZE = 400;
const CELL_SLACK = 1;

/**
 * Returns the rectangle a class node takes up. A node that is not measured yet has no size.
 *
 * @param {object} node a SvelteFlow class node
 * @returns {{id: string, x: number, y: number, width: number, height: number}} the rectangle
 */
export function rectOf(node) {
    return {
        id: node.id,
        x: node.position.x,
        y: node.position.y,
        width: node.measured?.width ?? node.width ?? 0,
        height: node.measured?.height ?? node.height ?? 0,
    };
}

/**
 * Returns the center of a rectangle.
 *
 * @param {{x: number, y: number, width: number, height: number}} rect the rectangle
 * @returns {{x: number, y: number}} its center
 */
export function centerOf(rect) {
    return { x: rect.x + rect.width / 2, y: rect.y + rect.height / 2 };
}

/**
 * Returns a rectangle grown by the given distance on every side.
 *
 * @param {{x: number, y: number, width: number, height: number}} rect the rectangle
 * @param {number} by the distance
 * @returns {{x: number, y: number, width: number, height: number}} the grown rectangle
 */
export function inflate(rect, by) {
    return {
        ...rect,
        x: rect.x - by,
        y: rect.y - by,
        width: rect.width + 2 * by,
        height: rect.height + 2 * by,
    };
}

/**
 * Returns whether two rectangles come closer to each other than the given gap.
 *
 * @param {{x: number, y: number, width: number, height: number}} a one rectangle
 * @param {{x: number, y: number, width: number, height: number}} b the other rectangle
 * @param {number} gap the free space both have to keep
 * @returns {boolean} whether they overlap
 */
export function rectsOverlap(a, b, gap) {
    return (
        a.x < b.x + b.width + gap &&
        b.x < a.x + a.width + gap &&
        a.y < b.y + b.height + gap &&
        b.y < a.y + a.height + gap
    );
}

/**
 * Returns the smallest rectangle around all given rectangles.
 *
 * @param {Array<{x: number, y: number, width: number, height: number}>} rects the rectangles
 * @returns {{x: number, y: number, width: number, height: number}|null} the rectangle, or null if
 *     there is none
 */
export function boundingBox(rects) {
    if (rects.length === 0) {
        return null;
    }
    let left = Infinity;
    let top = Infinity;
    let right = -Infinity;
    let bottom = -Infinity;
    for (const rect of rects) {
        left = Math.min(left, rect.x);
        top = Math.min(top, rect.y);
        right = Math.max(right, rect.x + rect.width);
        bottom = Math.max(bottom, rect.y + rect.height);
    }
    return { x: left, y: top, width: right - left, height: bottom - top };
}

/**
 * Returns the rectangle a segment spans.
 *
 * @param {{x: number, y: number}} from one end
 * @param {{x: number, y: number}} to the other end
 * @returns {{x: number, y: number, width: number, height: number}} the rectangle
 */
export function segmentBox(from, to) {
    return {
        x: Math.min(from.x, to.x),
        y: Math.min(from.y, to.y),
        width: Math.abs(to.x - from.x),
        height: Math.abs(to.y - from.y),
    };
}

/**
 * Returns whether a point lies strictly inside a rectangle.
 *
 * @param {{x: number, y: number}} point the point
 * @param {{x: number, y: number, width: number, height: number}} rect the rectangle
 * @returns {boolean} whether it lies inside
 */
export function isInside(point, rect) {
    return (
        point.x > rect.x &&
        point.x < rect.x + rect.width &&
        point.y > rect.y &&
        point.y < rect.y + rect.height
    );
}

/**
 * Returns whether a segment runs through the inside of a rectangle. Touching its border does not
 * count (Liang-Barsky clipping against the slightly shrunk rectangle).
 *
 * @param {{x: number, y: number}} from one end
 * @param {{x: number, y: number}} to the other end
 * @param {{x: number, y: number, width: number, height: number}} rect the rectangle
 * @returns {boolean} whether the segment enters the rectangle
 */
export function segmentHitsRect(from, to, rect) {
    const epsilon = 0.5;
    const dx = to.x - from.x;
    const dy = to.y - from.y;
    let enter = 0;
    let leave = 1;
    for (const [direction, distance] of [
        [-dx, from.x - (rect.x + epsilon)],
        [dx, rect.x + rect.width - epsilon - from.x],
        [-dy, from.y - (rect.y + epsilon)],
        [dy, rect.y + rect.height - epsilon - from.y],
    ]) {
        if (direction === 0) {
            if (distance < 0) {
                return false;
            }
            continue;
        }
        const t = distance / direction;
        if (direction < 0) {
            enter = Math.max(enter, t);
        } else {
            leave = Math.min(leave, t);
        }
        if (enter > leave) {
            return false;
        }
    }
    return true;
}

/**
 * Returns whether two segments cross each other. Segments that only touch do not count.
 *
 * @param {{x: number, y: number}} a one end of the first segment
 * @param {{x: number, y: number}} b the other end of the first segment
 * @param {{x: number, y: number}} c one end of the second segment
 * @param {{x: number, y: number}} d the other end of the second segment
 * @returns {boolean} whether they cross
 */
export function segmentsCross(a, b, c, d) {
    const side = (p, q, r) =>
        Math.sign((q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x));
    return (
        side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0
    );
}

/**
 * Returns the point where the line from a point inside a rectangle towards another point leaves the
 * rectangle.
 *
 * @param {{x: number, y: number, width: number, height: number}} rect the rectangle
 * @param {{x: number, y: number}} from the point inside
 * @param {{x: number, y: number}} towards the direction to go
 * @returns {{x: number, y: number}} the point on the border, or `from` if there is no direction
 */
export function exitPoint(rect, from, towards) {
    const dx = towards.x - from.x;
    const dy = towards.y - from.y;
    const steps = [
        dx > 0 ? (rect.x + rect.width - from.x) / dx : Infinity,
        dx < 0 ? (rect.x - from.x) / dx : Infinity,
        dy > 0 ? (rect.y + rect.height - from.y) / dy : Infinity,
        dy < 0 ? (rect.y - from.y) / dy : Infinity,
    ];
    const t = Math.min(1, ...steps);
    return { x: from.x + dx * t, y: from.y + dy * t };
}

/**
 * Returns the course of an edge as plain points: its docking points and bend points, and the center
 * of its class wherever a docking point is missing.
 *
 * @param {object} edge a SvelteFlow edge
 * @param {Map<string, {x: number, y: number, width: number, height: number}>} rects the rectangles of
 *     the classes by id
 * @returns {Array<{x: number, y: number}>} the points from the source to the target
 */
export function edgePathOf(edge, rects) {
    const points = getEdgePoints(edge);
    const start =
        getSourceDockingPoint(points) ?? centerOf(rects.get(edge.source));
    const end =
        getTargetDockingPoint(points) ?? centerOf(rects.get(edge.target));
    return [start, ...getBendPoints(points), end].map(({ x, y }) => ({ x, y }));
}

/**
 * Creates a grid that finds the items near a rectangle without looking at all of them.
 *
 * @param {Array<{x: number, y: number, width: number, height: number}>} [rects] rectangles to start
 *     with, each its own item
 * @returns {{add: Function, near: Function}} `add(box, item)` and `near(box, margin)`, which
 *     returns the items whose box comes within the margin of the given box
 */
export function createGridIndex(rects = []) {
    const cells = createCells();
    const index = {
        add(box, item) {
            cells.add(cellKeysOf(box, 0), item);
        },
        near(box, margin) {
            return cells.itemsIn(cellKeysOf(box, margin));
        },
    };
    rects.forEach(rect => index.add(rect, rect));
    return index;
}

function createCells() {
    const cells = new Map();
    return {
        add(keys, item) {
            for (const key of keys) {
                if (!cells.has(key)) {
                    cells.set(key, []);
                }
                cells.get(key).push(item);
            }
        },
        itemsIn(keys) {
            const found = new Set();
            for (const key of keys) {
                cells.get(key)?.forEach(item => found.add(item));
            }
            return [...found];
        },
    };
}

/** The keys of the grid cells that a box, grown by the margin, overlaps. */
function cellKeysOf(box, margin) {
    const keys = [];
    const firstColumn = Math.floor((box.x - margin) / INDEX_CELL_SIZE);
    const lastColumn = Math.floor(
        (box.x + box.width + margin) / INDEX_CELL_SIZE,
    );
    const firstRow = Math.floor((box.y - margin) / INDEX_CELL_SIZE);
    const lastRow = Math.floor((box.y + box.height + margin) / INDEX_CELL_SIZE);
    for (let column = firstColumn; column <= lastColumn; column++) {
        for (let row = firstRow; row <= lastRow; row++) {
            keys.push(`${column},${row}`);
        }
    }
    return keys;
}

function clamp(value, min, max) {
    return Math.min(max, Math.max(min, value));
}

/**
 * The keys of the grid cells a segment runs through. Unlike the cells of its box, these are only
 * the cells along the line, which matters for long diagonal segments. A pixel of slack keeps cells
 * the segment only touches, so two segments that cross always share a cell.
 */
function cellKeysAlong(from, to) {
    if (from.x === to.x) {
        return cellKeysOf(segmentBox(from, to), CELL_SLACK);
    }
    const [left, right] = from.x < to.x ? [from, to] : [to, from];
    const slope = (right.y - left.y) / (right.x - left.x);
    const keys = [];
    const firstColumn = Math.floor((left.x - CELL_SLACK) / INDEX_CELL_SIZE);
    const lastColumn = Math.floor((right.x + CELL_SLACK) / INDEX_CELL_SIZE);
    for (let column = firstColumn; column <= lastColumn; column++) {
        const startX = clamp(column * INDEX_CELL_SIZE, left.x, right.x);
        const endX = clamp((column + 1) * INDEX_CELL_SIZE, left.x, right.x);
        const startY = left.y + slope * (startX - left.x);
        const endY = left.y + slope * (endX - left.x);
        const firstRow = Math.floor(
            (Math.min(startY, endY) - CELL_SLACK) / INDEX_CELL_SIZE,
        );
        const lastRow = Math.floor(
            (Math.max(startY, endY) + CELL_SLACK) / INDEX_CELL_SIZE,
        );
        for (let row = firstRow; row <= lastRow; row++) {
            keys.push(`${column},${row}`);
        }
    }
    return keys;
}

/**
 * Creates a grid index of the segments of edge courses, to count quickly what a line or a rectangle
 * would run into.
 *
 * @param {Array<Array<{x: number, y: number}>>} [paths] edge courses to start with
 * @returns {{addPath: Function, crossings: Function, under: Function}} `addPath(path)`,
 *     `crossings(from, to)`, the number of segments the line crosses, and `under(rect)`, the
 *     number of segments that run through the rectangle
 */
export function createSegmentIndex(paths = []) {
    const cells = createCells();
    const segmentIndex = {
        addPath(path) {
            for (let i = 0; i + 1 < path.length; i++) {
                cells.add(cellKeysAlong(path[i], path[i + 1]), [
                    path[i],
                    path[i + 1],
                ]);
            }
        },
        crossings(from, to) {
            return cells
                .itemsIn(cellKeysAlong(from, to))
                .filter(([a, b]) => segmentsCross(from, to, a, b)).length;
        },
        under(rect) {
            return cells
                .itemsIn(cellKeysOf(rect, 0))
                .filter(([a, b]) => segmentHitsRect(a, b, rect)).length;
        },
    };
    paths.forEach(path => segmentIndex.addPath(path));
    return segmentIndex;
}
