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
 * Finds a free spot for each group of new classes near its proposed position, see partialLayout.js.
 * Candidate spots are the proposed position, spots right next to a placed neighbor and a grid around
 * the proposed position. The free spot with the lowest score wins, see {@link scoreOf}.
 */

import { LAYOUT_SPACING, PARTIAL_LAYOUT_CONFIG } from "./layoutConfig.js";
import {
    boundingBox,
    centerOf,
    createGridIndex,
    createSegmentIndex,
    edgePathOf,
    rectsOverlap,
    segmentBox,
    segmentHitsRect,
} from "./layoutGeometry.js";

const {
    minGap,
    maxProposalGap,
    gridStep,
    nearGridRings,
    maxGridRings,
    minFreeSpots,
    maxFreeSpots,
    scoreWeights,
} = PARTIAL_LAYOUT_CONFIG.placement;

/**
 * Moves every group of new classes as a block to the best free spot near its proposed position. The
 * groups are placed one after another, each one avoiding the ones before it.
 *
 * @param {object} diagram the diagram as collected by partialLayout.js
 * @param {Map<string, {x: number, y: number}>} proposals the proposed position of each new class
 * @returns {Map<string, {x: number, y: number}>} the position of each new class
 */
export function placeGroups(diagram, proposals) {
    const placed = createGridIndex(
        [...diagram.fixedIds].map(id => diagram.rects.get(id)),
    );
    const targetIds = new Set(diagram.targets.map(node => node.id));
    const segments = createSegmentIndex(
        diagram.edges
            .filter(
                edge =>
                    !targetIds.has(edge.source) && !targetIds.has(edge.target),
            )
            .map(edge => edgePathOf(edge, diagram.rects)),
    );
    const positions = new Map();
    for (const group of diagram.groups) {
        const block = closeToNeighbor(
            group.map(id => ({
                ...diagram.rects.get(id),
                ...proposals.get(id),
            })),
            diagram,
        );
        const { dx, dy } = searchSpot(block, diagram, placed, segments);
        for (const member of block) {
            const rect = { ...member, x: member.x + dx, y: member.y + dy };
            positions.set(member.id, { x: rect.x, y: rect.y });
            placed.add(rect, rect);
        }
    }
    return positions;
}

/** Moves the block towards its closest placed neighbor if it lies more than `maxProposalGap` away. */
function closeToNeighbor(block, diagram) {
    const gaps = linksOf(block, diagram).map(({ member, neighbor }) => {
        const rect = diagram.rects.get(neighbor);
        return {
            x: axisGap(member.x, member.width, rect.x, rect.width),
            y: axisGap(member.y, member.height, rect.y, rect.height),
        };
    });
    if (gaps.length === 0) {
        return block;
    }
    const closest = gaps.reduce((a, b) =>
        Math.hypot(b.x, b.y) < Math.hypot(a.x, a.y) ? b : a,
    );
    const pull = gap =>
        Math.sign(gap) * Math.max(0, Math.abs(gap) - maxProposalGap);
    return block.map(member => ({
        ...member,
        x: member.x + pull(closest.x),
        y: member.y + pull(closest.y),
    }));
}

/**
 * The free space between two intervals on one axis: positive if the first one lies before the
 * second one, negative if after it, 0 if they overlap.
 */
function axisGap(start, length, otherStart, otherLength) {
    if (start + length < otherStart) {
        return otherStart - (start + length);
    }
    if (otherStart + otherLength < start) {
        return otherStart + otherLength - start;
    }
    return 0;
}

/**
 * Collects free spots for the block, as offsets from its proposed position, and returns the one with
 * the lowest score. Searches the grid ring by ring, see `nearGridRings` for when the search stops.
 */
function searchSpot(block, diagram, placed, segments) {
    const links = linksOf(block, diagram);
    const besideNeighbors = links.flatMap(({ member, neighbor }) =>
        besideNeighbor(member, diagram.rects.get(neighbor)),
    );
    const nearGridEnd =
        1 + besideNeighbors.length + 4 * nearGridRings * (nearGridRings + 1);
    function* candidates() {
        yield { dx: 0, dy: 0 };
        yield* besideNeighbors;
        yield* gridOffsets(maxGridRings);
    }

    const free = [];
    const seen = new Set();
    let index = 0;
    for (const candidate of candidates()) {
        if (
            free.length >= maxFreeSpots ||
            (index >= nearGridEnd && free.length >= minFreeSpots)
        ) {
            break;
        }
        index++;
        const key = `${Math.round(candidate.dx)},${Math.round(candidate.dy)}`;
        if (!seen.has(key)) {
            seen.add(key);
            if (blockFits(block, candidate, placed)) {
                free.push(candidate);
            }
        }
    }
    if (free.length === 0) {
        return besideDiagram(block, diagram, placed);
    }
    const scores = free.map(candidate =>
        scoreOf(candidate, block, links, diagram, placed, segments),
    );
    return free[scores.indexOf(Math.min(...scores))];
}

function blockFits(block, { dx, dy }, placed) {
    return block.every(member => {
        const moved = { ...member, x: member.x + dx, y: member.y + dy };
        return placed
            .near(moved, minGap)
            .every(other => !rectsOverlap(moved, other, minGap));
    });
}

/** The connections of the block to placed classes, by edges or else by attribute types. */
function linksOf(block, diagram) {
    return block.flatMap(member => {
        const byEdge = diagram.neighbors
            .get(member.id)
            .filter(id => diagram.fixedIds.has(id));
        const linked =
            byEdge.length > 0
                ? byEdge
                : (diagram.typeUsers.get(member.id) ?? []);
        return linked.map(neighbor => ({ member, neighbor }));
    });
}

/** Offsets that put a member left, right, above or below a neighbor, aligned to it. */
function besideNeighbor(member, neighbor) {
    const { betweenLayers, classToClass } = LAYOUT_SPACING;
    const xs = [
        neighbor.x - betweenLayers - member.width,
        neighbor.x + neighbor.width + betweenLayers,
    ];
    const ys = [
        neighbor.y - classToClass - member.height,
        neighbor.y + neighbor.height + classToClass,
    ];
    const alignedYs = [
        neighbor.y,
        neighbor.y + neighbor.height / 2 - member.height / 2,
    ];
    const alignedXs = [
        neighbor.x,
        neighbor.x + neighbor.width / 2 - member.width / 2,
    ];
    const offset = (x, y) => ({ dx: x - member.x, dy: y - member.y });
    return [
        ...xs.flatMap(x => alignedYs.map(y => offset(x, y))),
        ...ys.flatMap(y => alignedXs.map(x => offset(x, y))),
    ];
}

/** The last resort: right of the whole diagram, at the first free height from its top. */
function besideDiagram(block, diagram, placed) {
    const blockBounds = boundingBox(block);
    const bounds =
        boundingBox([...diagram.fixedIds].map(id => diagram.rects.get(id))) ??
        blockBounds;
    const dx =
        bounds.x + bounds.width + LAYOUT_SPACING.betweenLayers - blockBounds.x;
    const top = bounds.y - blockBounds.y;
    for (let ring = 0; ring <= maxGridRings; ring++) {
        const offset = { dx, dy: top + ring * gridStep };
        if (blockFits(block, offset, placed)) {
            return offset;
        }
    }
    return { dx, dy: top };
}

/**
 * Lower is better. Adds up how far the block moves from its proposed position, how long the
 * connections to its placed neighbors become, how many existing edges and classes these connections
 * cross, whether a member ends up on the other side of a neighbor than proposed, and how many
 * existing edges run under the block.
 */
function scoreOf(candidate, block, links, diagram, placed, segments) {
    let score = scoreWeights.distance * Math.hypot(candidate.dx, candidate.dy);
    for (const member of block) {
        score +=
            scoreWeights.edgeUnderClass *
            segments.under({
                ...member,
                x: member.x + candidate.dx,
                y: member.y + candidate.dy,
            });
    }
    for (const { member, neighbor } of links) {
        const neighborRect = diagram.rects.get(neighbor);
        const proposed = centerOf(member);
        const center = {
            x: proposed.x + candidate.dx,
            y: proposed.y + candidate.dy,
        };
        const target = centerOf(neighborRect);
        const classesCrossed = placed
            .near(segmentBox(center, target), 0)
            .filter(
                rect =>
                    rect !== neighborRect &&
                    segmentHitsRect(center, target, rect),
            ).length;
        const changesSide =
            Math.abs(proposed.x - target.x) > LAYOUT_SPACING.betweenLayers &&
            Math.sign(center.x - target.x) !== Math.sign(proposed.x - target.x);
        score +=
            scoreWeights.edgeLength *
            Math.hypot(center.x - target.x, center.y - target.y);
        score += scoreWeights.crossing * segments.crossings(center, target);
        score += scoreWeights.throughClass * classesCrossed;
        score += changesSide ? scoreWeights.sideChange : 0;
    }
    return score;
}

/** Offsets on square grid rings around the origin, ring by ring, closest first within each ring. */
function* gridOffsets(rings) {
    for (let ring = 1; ring <= rings; ring++) {
        const offsets = [];
        for (let i = -ring; i <= ring; i++) {
            offsets.push([i, -ring], [i, ring]);
            if (Math.abs(i) !== ring) {
                offsets.push([-ring, i], [ring, i]);
            }
        }
        offsets.sort((a, b) => Math.hypot(...a) - Math.hypot(...b));
        for (const [x, y] of offsets) {
            yield { dx: x * gridStep, dy: y * gridStep };
        }
    }
}
