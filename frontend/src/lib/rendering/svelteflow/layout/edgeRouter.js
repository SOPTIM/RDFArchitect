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
 * Routes edges between classes that keep their positions. A route is the cheapest path over the
 * corners of the classes near the straight line between its two classes (A* on a visibility graph).
 * Every bend and every crossing with another edge costs extra, so routes stay short, straight and
 * apart from the other edges.
 */

import { distanceToSegment } from "../components/edge/edgeUtils.ts";
import { LAYOUT_SPACING, PARTIAL_LAYOUT_CONFIG } from "./layoutConfig.js";
import {
    boundingBox,
    centerOf,
    createGridIndex,
    createSegmentIndex,
    edgePathOf,
    exitPoint,
    inflate,
    isInside,
    rectOf,
    segmentBox,
    segmentHitsRect,
} from "./layoutGeometry.js";

const MAX_PARALLEL_SHIFTS = 4;

const {
    classMargin,
    narrowClassMargin,
    bendPenalty,
    crossingPenalty,
    corridorMargins,
} = PARTIAL_LAYOUT_CONFIG.routing;

/**
 * Routes the given edges around all classes, from the border of the source class to the border of
 * the target class. Each route avoids the classes and, where it can, crossings with the other edges,
 * including the edges routed before it. Self-associations are left out.
 *
 * @param {Array} classNodes the class nodes of the diagram, with their current positions
 * @param {Array} edges the edges of the diagram
 * @param {Set<string>} edgeIds the ids of the edges to route
 * @returns {Map<string, Array<{x: number, y: number, role: "source"|"bend"|"target"}>>} the
 *     points of each routed edge, from source to target
 */
export function routeEdges(classNodes, edges, edgeIds) {
    return routePrepared(prepareRouting(classNodes, edges, edgeIds));
}

/**
 * Collects what the router needs as plain data, which can also be sent to a web worker. The edges
 * to route are ordered by {@link compareEdges}, so that the result does not depend on the order of
 * the input.
 *
 * @param {Array} classNodes the class nodes of the diagram
 * @param {Array} edges the edges of the diagram
 * @param {Set<string>} edgeIds the ids of the edges to route
 * @returns {{classes: Array, fixedPaths: Array, edgesToRoute: Array}} the class rectangles, the
 *     courses of the edges that stay as they are with their classes, and the edges to route
 */
export function prepareRouting(classNodes, edges, edgeIds) {
    const rects = new Map(classNodes.map(node => [node.id, rectOf(node)]));
    const connectsTwoClasses = edge =>
        edge.source !== edge.target &&
        rects.has(edge.source) &&
        rects.has(edge.target);
    return {
        classes: [...rects.values()],
        fixedPaths: edges
            .filter(edge => !edgeIds.has(edge.id) && connectsTwoClasses(edge))
            .map(edge => ({
                source: edge.source,
                target: edge.target,
                points: edgePathOf(edge, rects),
            })),
        edgesToRoute: edges
            .filter(edge => edgeIds.has(edge.id) && connectsTwoClasses(edge))
            .sort(compareEdges)
            .map(({ id, source, target }) => ({ id, source, target })),
    };
}

/**
 * Routes the edges of data collected by {@link prepareRouting}, one after another. An edge between
 * two classes that are already connected by another edge runs beside it, like ELK places parallel
 * edges, see {@link besideParallelEdges}.
 *
 * @param {{classes: Array, fixedPaths: Array, edgesToRoute: Array}} prepared the collected data
 * @returns {Map<string, Array<{x: number, y: number, role: "source"|"bend"|"target"}>>} the
 *     points of each routed edge, from source to target
 */
export function routePrepared({ classes, fixedPaths, edgesToRoute }) {
    const rects = new Map(classes.map(rect => [rect.id, rect]));
    const classIndex = createGridIndex(classes);
    const segments = createSegmentIndex(fixedPaths.map(path => path.points));
    const pathsBetween = new Map();
    const addPathBetween = (edge, points) => {
        const key = pairKeyOf(edge);
        pathsBetween.set(key, [...(pathsBetween.get(key) ?? []), points]);
    };
    fixedPaths.forEach(path => addPathBetween(path, path.points));
    const routes = new Map();
    for (const edge of edgesToRoute) {
        const source = rects.get(edge.source);
        const target = rects.get(edge.target);
        const points = besideParallelEdges(
            routeInCorridor(source, target, classes, classIndex, segments),
            source,
            target,
            pathsBetween.get(pairKeyOf(edge)) ?? [],
            classIndex,
        );
        segments.addPath(points);
        addPathBetween(edge, points);
        routes.set(edge.id, withRoles(points));
    }
    return routes;
}

function pairKeyOf({ source, target }) {
    return source < target ? `${source}|${target}` : `${target}|${source}`;
}

/**
 * Moves a route beside the courses of the other edges between the same two classes, so every edge
 * stays visible: like ELK, the edges get docking points next to each other and run in parallel,
 * `LAYOUT_SPACING.edgeToEdge` apart. Tries ever larger shifts to both sides and keeps the route
 * as it is if every shift would leave a class or run through one.
 */
function besideParallelEdges(points, source, target, parallels, classIndex) {
    if (parallels.length === 0) {
        return points;
    }
    const spacing = LAYOUT_SPACING.edgeToEdge;
    for (let step = 0; step <= MAX_PARALLEL_SHIFTS; step++) {
        for (const side of step === 0 ? [0] : [1, -1]) {
            const candidate =
                step === 0
                    ? points
                    : shiftedRoute(
                          points,
                          side * step * spacing,
                          source,
                          target,
                      );
            if (
                candidate &&
                !parallels.some(path =>
                    runsAlong(candidate, path, spacing / 2),
                ) &&
                (step === 0 ||
                    !runsThroughClass(candidate, source, target, classIndex))
            ) {
                return candidate;
            }
        }
    }
    return points;
}

/**
 * The route moved sideways by `distance`, from center to center, cut at the borders of its
 * classes again; null if a moved end leaves its class.
 */
function shiftedRoute(points, distance, source, target) {
    const course = [centerOf(source), ...points.slice(1, -1), centerOf(target)];
    const normals = course.slice(1).map((to, i) => {
        const dx = to.x - course[i].x;
        const dy = to.y - course[i].y;
        const length = Math.hypot(dx, dy) || 1;
        return { x: -dy / length, y: dx / length };
    });
    const shifted = course.map((point, i) => {
        const before = normals[i - 1] ?? normals[i];
        const after = normals[i] ?? normals[i - 1];
        const scale =
            distance /
            Math.max(1 + before.x * after.x + before.y * after.y, 0.1);
        return {
            x: point.x + (before.x + after.x) * scale,
            y: point.y + (before.y + after.y) * scale,
        };
    });
    const start = shifted[0];
    const end = shifted.at(-1);
    if (!isInside(start, source) || !isInside(end, target)) {
        return null;
    }
    return [
        exitPoint(source, start, shifted[1]),
        ...shifted.slice(1, -1),
        exitPoint(target, end, shifted.at(-2)),
    ];
}

/** Whether every segment of a route runs within `distance` of another course. */
function runsAlong(points, course, distance) {
    return points.slice(1).every((to, i) => {
        const middle = {
            x: (points[i].x + to.x) / 2,
            y: (points[i].y + to.y) / 2,
        };
        return course
            .slice(1)
            .some(
                (end, j) =>
                    distanceToSegment(middle, course[j], end) < distance,
            );
    });
}

/**
 * Orders edges by the objects they connect rather than by their id, which changes whenever the
 * diagram is loaded again, so that the same diagram is always laid out the same way.
 *
 * @param {object} a an edge
 * @param {object} b another edge
 * @returns {number} the order of the two edges
 */
export function compareEdges(a, b) {
    const keyA = stableKeyOf(a);
    const keyB = stableKeyOf(b);
    return keyA < keyB ? -1 : keyA > keyB ? 1 : 0;
}

function stableKeyOf(edge) {
    return `${edge.type}:${edge.data?.sourceObject ?? edge.source}>${edge.data?.targetObject ?? edge.target}`;
}

/**
 * Tries ever wider corridors until a route runs through no class, see `corridorMargins`, and then
 * once more with `narrowClassMargin` before it falls back to a route through a class.
 */
function routeInCorridor(source, target, classes, classIndex, segments) {
    const span = boundingBox([source, target]);
    let fallback = null;
    for (const margin of corridorMargins) {
        const obstacles = (
            margin === Infinity ? classes : classIndex.near(span, margin)
        ).filter(rect => rect.id !== source.id && rect.id !== target.id);
        const points = routeAround(
            source,
            target,
            obstacles,
            segments,
            margin,
            classMargin,
        );
        if (points && !runsThroughClass(points, source, target, classIndex)) {
            return points;
        }
        fallback = points ?? fallback;
    }
    const narrow = routeAround(
        source,
        target,
        classes.filter(rect => rect.id !== source.id && rect.id !== target.id),
        segments,
        Infinity,
        narrowClassMargin,
    );
    if (narrow && !runsThroughClass(narrow, source, target, classIndex)) {
        return narrow;
    }
    return fallback ?? straightLine(source, target);
}

/**
 * The cheapest path from the center of the source to the center of the target over the corners of
 * the obstacles within `band` of the straight line between them, each grown by `clearance`, cut at
 * the borders of source and target.
 */
function routeAround(source, target, obstacles, segments, band, clearance) {
    const start = centerOf(source);
    const end = centerOf(target);
    const blockers = obstacles.map(rect => inflate(rect, clearance));
    const blockerIndex = createGridIndex(blockers);
    const isBlocked = point =>
        blockerIndex
            .near({ ...point, width: 0, height: 0 }, 0)
            .some(blocker => isInside(point, blocker));
    const corners = blockers
        .filter(blocker => distanceToLine(blocker, start, end) <= band)
        .flatMap(blocker => cornersOf(inflate(blocker, 1)))
        .filter(
            point =>
                !isBlocked(point) &&
                !isInside(point, source) &&
                !isInside(point, target),
        );
    const vertices = [start, end, ...corners];
    const isVisible = (i, j) => {
        const from = vertices[i];
        const to = vertices[j];
        const blocked = blockerIndex
            .near(segmentBox(from, to), 0)
            .some(blocker => segmentHitsRect(from, to, blocker));
        return (
            !blocked &&
            (i === 0 || j === 0 || !segmentHitsRect(from, to, source)) &&
            (i === 1 || j === 1 || !segmentHitsRect(from, to, target))
        );
    };
    const path = aStar(
        vertices,
        isVisible,
        (i, j) =>
            crossingPenalty * segments.crossings(vertices[i], vertices[j]),
    );
    if (!path) {
        return null;
    }
    const bends = path.slice(1, -1).map(index => vertices[index]);
    return [
        exitPoint(source, start, bends[0] ?? end),
        ...bends,
        exitPoint(target, end, bends.at(-1) ?? start),
    ];
}

/** How far a rectangle is from the straight line between two points, at least roughly. */
function distanceToLine(rect, from, to) {
    const radius = Math.hypot(rect.width, rect.height) / 2;
    return Math.max(0, distanceToSegment(centerOf(rect), from, to) - radius);
}

function cornersOf(rect) {
    const right = rect.x + rect.width;
    const bottom = rect.y + rect.height;
    return [
        { x: rect.x, y: rect.y },
        { x: right, y: rect.y },
        { x: rect.x, y: bottom },
        { x: right, y: bottom },
    ];
}

/**
 * A* from vertex 0 to vertex 1 with the straight distance as estimate. A step costs its length plus
 * the bend penalty, unless it ends at the target, plus `extraCost`. Visibility and the extra cost are
 * only checked for steps that could make a vertex cheaper.
 */
function aStar(vertices, isVisible, extraCost) {
    const distance = (i, j) =>
        Math.hypot(
            vertices[j].x - vertices[i].x,
            vertices[j].y - vertices[i].y,
        );
    const cost = new Array(vertices.length).fill(Infinity);
    const previous = new Array(vertices.length).fill(-1);
    const done = new Array(vertices.length).fill(false);
    const open = createHeap();
    cost[0] = 0;
    open.push(0, distance(0, 1));
    while (open.size() > 0) {
        const current = open.pop();
        if (current === 1) {
            const path = [];
            for (let vertex = 1; vertex !== -1; vertex = previous[vertex]) {
                path.unshift(vertex);
            }
            return path;
        }
        if (done[current]) {
            continue;
        }
        done[current] = true;
        for (let next = 1; next < vertices.length; next++) {
            if (done[next] || next === current) {
                continue;
            }
            const baseCost =
                cost[current] +
                distance(current, next) +
                (next === 1 ? 0 : bendPenalty);
            if (baseCost >= cost[next]) {
                continue;
            }
            const nextCost = baseCost + extraCost(current, next);
            if (nextCost < cost[next] && isVisible(current, next)) {
                cost[next] = nextCost;
                previous[next] = current;
                open.push(next, nextCost + distance(next, 1));
            }
        }
    }
    return null;
}

/** A binary min-heap of vertex indices by priority. */
function createHeap() {
    const items = [];
    const swap = (a, b) => ([items[a], items[b]] = [items[b], items[a]]);
    const priority = i => items[i].priority;
    return {
        size: () => items.length,
        push(vertex, itemPriority) {
            items.push({ vertex, priority: itemPriority });
            for (
                let i = items.length - 1, parent = (i - 1) >> 1;
                i > 0 && priority(parent) > priority(i);
                i = parent, parent = (i - 1) >> 1
            ) {
                swap(i, parent);
            }
        },
        pop() {
            const top = items[0].vertex;
            const last = items.pop();
            if (items.length > 0) {
                items[0] = last;
                for (let i = 0; ;) {
                    let smallest = i;
                    for (const child of [2 * i + 1, 2 * i + 2]) {
                        if (
                            child < items.length &&
                            priority(child) < priority(smallest)
                        ) {
                            smallest = child;
                        }
                    }
                    if (smallest === i) {
                        break;
                    }
                    swap(i, smallest);
                    i = smallest;
                }
            }
            return top;
        },
    };
}

function runsThroughClass(points, source, target, classIndex) {
    return points.slice(1).some((to, i) => {
        const from = points[i];
        return classIndex
            .near(segmentBox(from, to), 0)
            .some(
                rect =>
                    rect.id !== source.id &&
                    rect.id !== target.id &&
                    segmentHitsRect(from, to, rect),
            );
    });
}

function straightLine(source, target) {
    const start = centerOf(source);
    const end = centerOf(target);
    return [exitPoint(source, start, end), exitPoint(target, end, start)];
}

function withRoles(points) {
    return points.map((point, i) => ({
        x: point.x,
        y: point.y,
        role: i === 0 ? "source" : i === points.length - 1 ? "target" : "bend",
    }));
}
