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

import { describe, expect, test } from "vitest";

import {
    compareEdges,
    prepareRouting,
    routeEdges,
} from "$lib/rendering/svelteflow/layout/edgeRouter.js";
import {
    createSegmentIndex,
    rectOf,
    segmentHitsRect,
    segmentsCross,
} from "$lib/rendering/svelteflow/layout/layoutGeometry.js";

function classNode(id, x, y, width = 100, height = 50) {
    return { id, position: { x, y }, measured: { width, height } };
}

function association(id, source, target, data = {}) {
    return { id, source, target, type: "association", data };
}

function segmentsOf(points) {
    return points.slice(1).map((point, i) => [points[i], point]);
}

function isOnBorder(point, rect) {
    const insideX = point.x >= rect.x && point.x <= rect.x + rect.width;
    const insideY = point.y >= rect.y && point.y <= rect.y + rect.height;
    const onVertical = point.x === rect.x || point.x === rect.x + rect.width;
    const onHorizontal = point.y === rect.y || point.y === rect.y + rect.height;
    return insideX && insideY && (onVertical || onHorizontal);
}

/** Two classes with a third one in the middle of the straight line between them. */
function blockedDiagram() {
    return [
        classNode("a", 0, 0),
        classNode("blocker", 200, -50, 100, 150),
        classNode("c", 400, 0),
    ];
}

describe("routeEdges", () => {
    test("routeEdges_sourceWalledInWithNarrowGaps_routesThroughAGapWithoutCrossingAClass", () => {
        const walls = [];
        for (const column of [0, 1, 2]) {
            for (const row of [0, 1, 2]) {
                if (column !== 1 || row !== 1) {
                    walls.push(
                        classNode(`w${column}${row}`, column * 110, row * 60),
                    );
                }
            }
        }
        const nodes = [
            classNode("a", 110, 60),
            ...walls,
            classNode("c", 700, 60),
        ];

        const points = routeEdges(
            nodes,
            [association("e", "a", "c")],
            new Set(["e"]),
        ).get("e");

        const wallRects = walls.map(rectOf);
        for (const [from, to] of segmentsOf(points)) {
            expect(
                wallRects.some(rect => segmentHitsRect(from, to, rect)),
            ).toBe(false);
        }
    });

    test("routeEdges_twoEdgesBetweenTheSameClasses_runsThemSideBySide", () => {
        const nodes = [classNode("a", 0, 0), classNode("c", 400, 0)];
        const inheritance = {
            ...association("i", "c", "a"),
            type: "inheritance",
        };

        const routes = routeEdges(
            nodes,
            [association("e", "a", "c"), inheritance],
            new Set(["e", "i"]),
        );

        const first = routes.get("e");
        const second = routes.get("i");
        expect(first).not.toEqual(second);
        expect(isOnBorder(second[0], rectOf(nodes[1]))).toBe(true);
        expect(isOnBorder(second.at(-1), rectOf(nodes[0]))).toBe(true);
        const firstY = first[0].y;
        expect(second.every(point => Math.abs(point.y - firstY) >= 20)).toBe(
            true,
        );
    });

    test("routeEdges_newEdgeBesideAnExistingOne_runsBesideIt", () => {
        const nodes = [classNode("a", 0, 0), classNode("c", 400, 0)];

        const points = routeEdges(
            nodes,
            [association("old", "a", "c"), association("new", "c", "a")],
            new Set(["new"]),
        ).get("new");

        expect(points.every(point => Math.abs(point.y - 25) >= 20)).toBe(true);
    });

    test("routeEdges_freeStraightLine_returnsBorderToBorderLine", () => {
        const nodes = [classNode("a", 0, 0), classNode("c", 400, 0)];

        const routes = routeEdges(
            nodes,
            [association("e", "a", "c")],
            new Set(["e"]),
        );

        expect(routes.get("e")).toEqual([
            { x: 100, y: 25, role: "source" },
            { x: 400, y: 25, role: "target" },
        ]);
    });

    test("routeEdges_classOnStraightLine_routesAroundItFromBorderToBorder", () => {
        const nodes = blockedDiagram();

        const points = routeEdges(
            nodes,
            [association("e", "a", "c")],
            new Set(["e"]),
        ).get("e");

        expect(points.map(point => point.role)).toEqual([
            "source",
            ...points.slice(1, -1).map(() => "bend"),
            "target",
        ]);
        expect(points.length).toBeGreaterThan(2);
        expect(isOnBorder(points[0], rectOf(nodes[0]))).toBe(true);
        expect(isOnBorder(points.at(-1), rectOf(nodes[2]))).toBe(true);
        for (const [from, to] of segmentsOf(points)) {
            expect(segmentHitsRect(from, to, rectOf(nodes[1]))).toBe(false);
        }
    });

    test("routeEdges_otherEdgeAboveTheBlocker_routesBelowItToAvoidTheCrossing", () => {
        const nodes = [
            ...blockedDiagram(),
            classNode("d", 230, -340, 40, 40),
            classNode("f", 600, -120, 40, 40),
        ];
        const above = association("above", "d", "f", {
            edgePoints: [
                { x: 250, y: -300, isDockingPoint: true, side: "source" },
                { x: 250, y: -60 },
                { x: 600, y: -100, isDockingPoint: true, side: "target" },
            ],
        });

        const points = routeEdges(
            nodes,
            [association("e", "a", "c"), above],
            new Set(["e"]),
        ).get("e");

        const bends = points.slice(1, -1);
        expect(bends.length).toBeGreaterThan(0);
        expect(bends.every(point => point.y > 100)).toBe(true);
    });

    test("routeEdges_routeThroughAClassOutsideTheFirstCorridor_routesAroundItToo", () => {
        const wall = classNode("wall", 200, -500, 100, 1100);
        const hidden = classNode("hidden", 150, -570, 200, 60);
        const nodes = [
            classNode("a", 0, 0),
            wall,
            hidden,
            classNode("c", 400, 0),
        ];

        const points = routeEdges(
            nodes,
            [association("e", "a", "c")],
            new Set(["e"]),
        ).get("e");

        for (const [from, to] of segmentsOf(points)) {
            expect(segmentHitsRect(from, to, rectOf(wall))).toBe(false);
            expect(segmentHitsRect(from, to, rectOf(hidden))).toBe(false);
        }
    });

    test("routeEdges_selfAssociation_leavesItOut", () => {
        const routes = routeEdges(
            [classNode("a", 0, 0)],
            [association("e", "a", "a")],
            new Set(["e"]),
        );

        expect(routes.size).toBe(0);
    });

    test("routeEdges_edgeNotAskedFor_leavesItOut", () => {
        const nodes = [classNode("a", 0, 0), classNode("c", 400, 0)];

        const routes = routeEdges(
            nodes,
            [association("e", "a", "c"), association("other", "c", "a")],
            new Set(["e"]),
        );

        expect([...routes.keys()]).toEqual(["e"]);
    });

    test("routeEdges_sameDiagramInOtherOrder_returnsSameRoutes", () => {
        // The two edges compete for the same side of the blocker, so the edge routed first wins.
        const nodes = [
            classNode("a1", 0, -60),
            classNode("a2", 0, 60),
            classNode("blocker", 200, -50, 100, 150),
            classNode("c1", 400, 60),
            classNode("c2", 400, -60),
        ];
        const edges = [
            association("e1", "a1", "c1"),
            association("e2", "a2", "c2"),
        ];
        const ids = new Set(["e1", "e2"]);

        const routes = routeEdges(nodes, edges, ids);
        const reversed = routeEdges(
            [...nodes].reverse(),
            [...edges].reverse(),
            ids,
        );

        expect(reversed).toEqual(routes);
    });
});

describe("prepareRouting", () => {
    test("prepareRouting_edgeWithOnlyBendPoints_completesItsCourseWithClassCenters", () => {
        const nodes = [classNode("a", 0, 0), classNode("c", 400, 0)];
        const edge = association("fixed", "a", "c", {
            edgePoints: [
                { x: 200, y: -100 },
                { x: 300, y: -100 },
            ],
        });

        const { fixedPaths } = prepareRouting(nodes, [edge], new Set());

        expect(fixedPaths).toEqual([
            {
                source: "a",
                target: "c",
                points: [
                    { x: 50, y: 25 },
                    { x: 200, y: -100 },
                    { x: 300, y: -100 },
                    { x: 450, y: 25 },
                ],
            },
        ]);
    });

    test("prepareRouting_reactiveInput_returnsPlainDataAWorkerCanReceive", () => {
        const asState = value => new Proxy(value, {});
        const nodes = [classNode("a", 0, 0), classNode("c", 400, 0)].map(
            asState,
        );
        const edges = [
            association("e", "a", "c", {
                edgePoints: [asState({ x: 250, y: 100 })],
            }),
        ].map(asState);

        const prepared = prepareRouting(nodes, edges, new Set(["e"]));

        expect(() => structuredClone(nodes)).toThrow();
        expect(structuredClone(prepared)).toEqual(prepared);
        expect(prepared.edgesToRoute).toEqual([
            { id: "e", source: "a", target: "c" },
        ]);
    });
});

describe("compareEdges", () => {
    test("compareEdges_sameObjectsWithOtherIds_returnsZero", () => {
        const a = association("id-1", "x", "y", {
            sourceObject: "end-1",
            targetObject: "end-2",
        });
        const b = association("id-2", "x", "y", {
            sourceObject: "end-1",
            targetObject: "end-2",
        });

        expect(compareEdges(a, b)).toBe(0);
    });

    test("compareEdges_otherObjects_ordersByObjectsNotById", () => {
        const first = association("z", "x", "y", { sourceObject: "a" });
        const second = association("a", "x", "y", { sourceObject: "b" });

        expect([second, first].sort(compareEdges)).toEqual([first, second]);
    });
});

describe("createSegmentIndex", () => {
    test("crossings_nearlyVerticalSegmentNextToACellBorder_staysWithinTheSegment", () => {
        const index = createSegmentIndex([
            [
                { x: 0, y: 500 },
                { x: 800, y: 500 },
            ],
        ]);

        expect(
            index.crossings({ x: 400.5, y: 0 }, { x: 400.5 + 1e-9, y: 1000 }),
        ).toBe(1);
    });

    test("crossings_longDiagonalsAndCellBorders_countsLikeCheckingEverySegment", () => {
        let seed = 7;
        const random = () => {
            seed = (seed * 16807) % 2147483647;
            return (seed / 2147483647) * 4000;
        };
        const randomSegment = () => [
            { x: random(), y: random() },
            { x: random(), y: random() },
        ];
        const paths = [
            ...Array.from({ length: 200 }, randomSegment),
            [
                { x: 0, y: 0 },
                { x: 800, y: 800 },
            ],
            [
                { x: 400, y: 0 },
                { x: 400, y: 800 },
            ],
        ];
        const queries = [
            ...Array.from({ length: 200 }, randomSegment),
            [
                { x: 0, y: 800 },
                { x: 800, y: 0 },
            ],
            [
                { x: 0, y: 400 },
                { x: 800, y: 400 },
            ],
        ];
        const index = createSegmentIndex(paths);

        for (const [from, to] of queries) {
            const expected = paths.filter(([a, b]) =>
                segmentsCross(from, to, a, b),
            ).length;
            expect(index.crossings(from, to)).toBe(expected);
        }
    });
});
