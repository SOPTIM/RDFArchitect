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

import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { EDGE_INTERACTION_CONFIG } from "$lib/rendering/svelteflow/interaction/edgeInteractionConfig.js";
import {
    routeEdges,
    routePrepared,
} from "$lib/rendering/svelteflow/layout/edgeRouter.js";
import { layoutDiagram } from "$lib/rendering/svelteflow/layout/elkLayout.js";
import {
    LAYOUT_SPACING,
    PARTIAL_LAYOUT_CONFIG,
} from "$lib/rendering/svelteflow/layout/layoutConfig.js";
import {
    rectOf,
    rectsOverlap,
} from "$lib/rendering/svelteflow/layout/layoutGeometry.js";
import { computePartialLayout } from "$lib/rendering/svelteflow/layout/partialLayout.js";

const { minGap, maxProposalGap } = PARTIAL_LAYOUT_CONFIG.placement;

function classNode(id, x, y, { width = 100, height = 50, data = {} } = {}) {
    return {
        id,
        position: { x, y },
        measured: { width, height },
        data: { label: id, attributes: [], ...data },
    };
}

function association(id, source, target) {
    return { id, source, target, type: "association", data: {} };
}

/** Lets ELK put the given classes at the given positions and keep all others where they are. */
function elkPlaces(positions) {
    layoutDiagram.mockImplementation(async nodes => ({
        nodes: nodes.map(node => ({
            ...node,
            position: positions[node.id] ?? node.position,
        })),
        layoutedEdges: new Map(),
    }));
}

function rectAfter(nodes, positions, id) {
    const node = nodes.find(candidate => candidate.id === id);
    return rectOf({ ...node, position: positions.get(id) ?? node.position });
}

function gapBetween(a, b) {
    const dx = Math.max(0, b.x - (a.x + a.width), a.x - (b.x + b.width));
    const dy = Math.max(0, b.y - (a.y + a.height), a.y - (b.y + b.height));
    return Math.hypot(dx, dy);
}

vi.mock("$lib/rendering/svelteflow/layout/elkLayout.js", () => ({
    layoutDiagram: vi.fn(),
}));

beforeEach(() => {
    layoutDiagram.mockReset();
});

describe("computePartialLayout", () => {
    test("computePartialLayout_onlyClassOfTheDiagram_neverPlacesItAtTheOrigin", async () => {
        elkPlaces({ new: { x: 0, y: 0 } });

        const { positions } = await computePartialLayout({
            classNodes: [classNode("new", 0, 0)],
            edges: [],
            classIds: new Set(["new"]),
        });

        expect(positions.get("new")).not.toEqual({ x: 0, y: 0 });
    });

    test("computePartialLayout_classWithOneNeighbor_placesOnlyItRightNextToTheNeighbor", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("far", 2000, 2000),
            classNode("new", 0, 0),
        ];
        elkPlaces({ a: { x: 0, y: 0 }, new: { x: 180, y: 0 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "a", "new")],
            classIds: new Set(["new"]),
        });

        expect([...positions.keys()]).toEqual(["new"]);
        const placed = rectAfter(nodes, positions, "new");
        const neighbor = rectAfter(nodes, positions, "a");
        expect(rectsOverlap(placed, neighbor, minGap - 1)).toBe(false);
        expect(gapBetween(placed, neighbor)).toBeLessThanOrEqual(
            LAYOUT_SPACING.betweenLayers,
        );
    });

    test("computePartialLayout_proposedSpotTaken_movesNextToTheNeighborWithoutOverlap", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("b", 180, 0),
            classNode("new", 0, 0),
        ];
        elkPlaces({ a: { x: 0, y: 0 }, new: { x: 180, y: 0 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "a", "new")],
            classIds: new Set(["new"]),
        });

        const placed = rectAfter(nodes, positions, "new");
        for (const id of ["a", "b"]) {
            const other = rectAfter(nodes, positions, id);
            expect(rectsOverlap(placed, other, minGap - 1)).toBe(false);
        }
        expect(
            gapBetween(placed, rectAfter(nodes, positions, "a")),
        ).toBeLessThanOrEqual(maxProposalGap);
    });

    test("computePartialLayout_proposalFarFromItsOnlyNeighbor_placesItNextToTheNeighbor", async () => {
        const nodes = [classNode("hub", 0, 0), classNode("new", 0, 0)];
        elkPlaces({ hub: { x: 0, y: 0 }, new: { x: 180, y: 1500 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "hub", "new")],
            classIds: new Set(["new"]),
        });

        expect(
            gapBetween(
                rectAfter(nodes, positions, "new"),
                rectAfter(nodes, positions, "hub"),
            ),
        ).toBeLessThanOrEqual(maxProposalGap);
    });

    test("computePartialLayout_connectedNewClasses_keepsTheirOffsetFromElk", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("new1", 0, 0),
            classNode("new2", 0, 0),
        ];
        elkPlaces({
            a: { x: 0, y: 0 },
            new1: { x: 180, y: 0 },
            new2: { x: 360, y: 0 },
        });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [
                association("e1", "a", "new1"),
                association("e2", "new1", "new2"),
            ],
            classIds: new Set(["new1", "new2"]),
        });

        expect(positions.get("new2").x - positions.get("new1").x).toBe(180);
        expect(positions.get("new2").y - positions.get("new1").y).toBe(0);
    });

    test("computePartialLayout_classUsedAsAttributeType_placesItNextToTheClassUsingIt", async () => {
        const nodes = [
            classNode("other", 0, 0),
            classNode("user", 1000, 1000, {
                data: { attributes: [{ type: "Kind" }] },
            }),
            classNode("kind", 0, 0, { data: { label: "Kind" } }),
        ];

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [],
            classIds: new Set(["kind"]),
        });

        expect(layoutDiagram).not.toHaveBeenCalled();
        const placed = rectAfter(nodes, positions, "kind");
        const user = rectAfter(nodes, positions, "user");
        expect(rectsOverlap(placed, user, minGap - 1)).toBe(false);
        expect(gapBetween(placed, user)).toBeLessThanOrEqual(
            LAYOUT_SPACING.betweenLayers,
        );
    });

    test("computePartialLayout_attributeTypeLabelNotUnique_placesItRightOfTheDiagram", async () => {
        const nodes = [
            classNode("other", 0, 0),
            classNode("otherKind", 0, 300, { data: { label: "Kind" } }),
            classNode("user", 1000, 1000, {
                data: { attributes: [{ type: "Kind" }] },
            }),
            classNode("kind", 0, 0, { data: { label: "Kind" } }),
        ];

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [],
            classIds: new Set(["kind"]),
        });

        expect(positions.get("kind")).toEqual({
            x: 1100 + LAYOUT_SPACING.betweenLayers,
            y: 0,
        });
    });

    test("computePartialLayout_classWithoutAnyConnection_placesItRightOfTheDiagramAtTheTop", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("b", 400, 300),
            classNode("new", 0, 0),
        ];

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [],
            classIds: new Set(["new"]),
        });

        expect(positions.get("new")).toEqual({
            x: 500 + LAYOUT_SPACING.betweenLayers,
            y: 0,
        });
    });

    test("computePartialLayout_placedClass_routesItsEdgesAndTheEdgesAskedForOnly", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("b", 0, 400),
            classNode("new", 0, 0),
        ];
        elkPlaces({ a: { x: 0, y: 0 }, new: { x: 180, y: 0 } });

        const { routes } = await computePartialLayout({
            classNodes: nodes,
            edges: [
                association("e", "a", "new"),
                association("asked", "a", "b"),
                association("untouched", "b", "a"),
            ],
            classIds: new Set(["new"]),
            edgeIds: new Set(["asked"]),
        });

        expect([...routes.keys()].sort()).toEqual(["asked", "e"]);
    });

    test("computePartialLayout_placedClassWithSelfAssociation_givesTheLoopItsDefaultShapeAtTheNewPosition", async () => {
        const nodes = [classNode("a", 0, 0), classNode("new", 0, 0)];
        elkPlaces({ a: { x: 0, y: 0 }, new: { x: 180, y: 0 } });

        const { positions, routes } = await computePartialLayout({
            classNodes: nodes,
            edges: [
                association("e", "a", "new"),
                association("loop", "new", "new"),
            ],
            classIds: new Set(["new"]),
        });

        const { x, y } = positions.get("new");
        const top = y - EDGE_INTERACTION_CONFIG.selfLoopHeightPx;
        expect(routes.get("loop")).toEqual([
            { x: x + 25, y, role: "source" },
            { x: x + 25, y: top, role: "bend" },
            { x: x + 75, y: top, role: "bend" },
            { x: x + 75, y, role: "target" },
        ]);
    });

    test("computePartialLayout_classNotMeasuredYet_throws", async () => {
        const nodes = [
            classNode("a", 0, 0),
            { ...classNode("new", 0, 0), measured: undefined },
        ];

        await expect(
            computePartialLayout({
                classNodes: nodes,
                edges: [association("e", "a", "new")],
                classIds: new Set(["new"]),
            }),
        ).rejects.toThrow("measured");
        expect(layoutDiagram).not.toHaveBeenCalled();
    });

    test("computePartialLayout_neighborNotMeasuredYet_givesElkASizeForIt", async () => {
        const nodes = [
            { ...classNode("a", 0, 0), measured: undefined },
            classNode("new", 0, 0),
        ];
        elkPlaces({ new: { x: 180, y: 0 } });

        await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "a", "new")],
            classIds: new Set(["new"]),
        });

        const elkNodes = layoutDiagram.mock.calls[0][0];
        expect(elkNodes.map(node => node.measured)).toEqual([
            { width: 0, height: 0 },
            { width: 100, height: 50 },
        ]);
    });

    test("computePartialLayout_onlyEdgesAsked_keepsEveryClass", async () => {
        const nodes = [classNode("a", 0, 0), classNode("b", 400, 0)];

        const { positions, routes } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "a", "b")],
            edgeIds: new Set(["e"]),
        });

        expect(positions.size).toBe(0);
        expect(layoutDiagram).not.toHaveBeenCalled();
        expect(routes.has("e")).toBe(true);
    });

    test("computePartialLayout_sameDiagramInOtherOrder_returnsSameResult", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("b", 180, 0),
            classNode("c", 0, 200),
            classNode("new", 0, 0),
        ];
        const edges = [
            association("e1", "a", "new"),
            association("e2", "c", "new"),
            association("e3", "b", "c"),
        ];
        elkPlaces({
            a: { x: 0, y: 0 },
            c: { x: 0, y: 200 },
            new: { x: 180, y: 100 },
        });
        const classIds = new Set(["new"]);

        const result = await computePartialLayout({
            classNodes: nodes,
            edges,
            classIds,
        });
        const reversed = await computePartialLayout({
            classNodes: [...nodes].reverse(),
            edges: [...edges].reverse(),
            classIds,
        });

        expect(reversed).toEqual(result);
        const [firstElkInput, secondElkInput] = layoutDiagram.mock.calls;
        expect(secondElkInput).toEqual(firstElkInput);
    });

    test("computePartialLayout_elkPutsTheClassLeftOfItsNeighbor_placesItLeftOfTheNeighbor", async () => {
        const nodes = [classNode("a", 0, 0), classNode("new", 0, 0)];
        elkPlaces({ a: { x: 1000, y: 1000 }, new: { x: 820, y: 1000 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "a", "new")],
            classIds: new Set(["new"]),
        });

        const placed = rectAfter(nodes, positions, "new");
        expect(placed.x + placed.width).toBeLessThanOrEqual(0);
        expect(placed.y).toBe(0);
    });

    test("computePartialLayout_proposalFarAwayAndSpotsBesideTheNeighborTaken_staysNearTheNeighbor", async () => {
        const nodes = [
            classNode("hub", 0, 0),
            classNode("right", 180, 0),
            classNode("left", -180, 0),
            classNode("above", 0, -110),
            classNode("below", 0, 110),
            classNode("new", 0, 0),
        ];
        elkPlaces({ hub: { x: 0, y: 0 }, new: { x: 180, y: 5000 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "hub", "new")],
            classIds: new Set(["new"]),
        });

        expect(
            gapBetween(
                rectAfter(nodes, positions, "new"),
                rectAfter(nodes, positions, "hub"),
            ),
        ).toBeLessThanOrEqual(maxProposalGap);
    });

    test("computePartialLayout_otherEdgeRunsThroughTheProposedSpot_placesTheClassBesideThatEdge", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("p", 210, -400, { width: 40, height: 40 }),
            classNode("q", 210, 400, { width: 40, height: 40 }),
            classNode("new", 0, 0),
        ];
        const throughSpot = {
            ...association("through", "p", "q"),
            data: {
                edgePoints: [
                    { x: 230, y: -360, isDockingPoint: true, side: "source" },
                    { x: 230, y: 400, isDockingPoint: true, side: "target" },
                ],
            },
        };
        elkPlaces({ a: { x: 0, y: 0 }, new: { x: 180, y: 0 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "a", "new"), throughSpot],
            classIds: new Set(["new"]),
        });

        const placed = rectAfter(nodes, positions, "new");
        expect(placed.x > 230 || placed.x + placed.width < 230).toBe(true);
    });

    test("computePartialLayout_connectedNewClassesWithoutPlacedNeighbor_keepsTheirArrangementFromElk", async () => {
        const nodes = [
            classNode("a", 0, 0),
            classNode("new1", 0, 0),
            classNode("new2", 0, 0),
        ];
        elkPlaces({ new1: { x: 0, y: 0 }, new2: { x: 180, y: 0 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [association("e", "new1", "new2")],
            classIds: new Set(["new1", "new2"]),
        });

        expect(positions.get("new2").x - positions.get("new1").x).toBe(180);
        expect(positions.get("new2").y).toBe(positions.get("new1").y);
    });

    test("computePartialLayout_edgeToAClassNotInTheDiagram_ignoresThatEdge", async () => {
        const nodes = [classNode("a", 0, 0), classNode("new", 0, 0)];
        elkPlaces({ a: { x: 0, y: 0 }, new: { x: 180, y: 0 } });

        const { positions } = await computePartialLayout({
            classNodes: nodes,
            edges: [
                association("e", "a", "new"),
                association("dangling", "a", "missing"),
            ],
            classIds: new Set(["new"]),
        });

        expect(positions.has("new")).toBe(true);
    });
});

describe("computePartialLayout with web workers", () => {
    /** Stands in for a web worker: answers with the router, or never when `hangs` is set. */
    function stubWorker({ hangs = false } = {}) {
        const created = [];
        class FakeWorker {
            constructor() {
                this.terminate = vi.fn();
                created.push(this);
            }
            postMessage(data) {
                if (!hangs) {
                    setTimeout(() =>
                        this.onmessage({
                            data: { routes: [...routePrepared(data)] },
                        }),
                    );
                }
            }
        }
        vi.stubGlobal("Worker", FakeWorker);
        return created;
    }

    const nodes = [
        classNode("a", 0, 0),
        classNode("blocker", 200, -50, { width: 100, height: 150 }),
        classNode("c", 400, 0),
    ];
    const edges = [association("e", "a", "c")];

    afterEach(() => {
        vi.unstubAllGlobals();
        vi.useRealTimers();
    });

    test("computePartialLayout_withWorker_routesInTheWorkerLikeOnTheMainThreadAndEndsIt", async () => {
        const workers = stubWorker();

        const { routes } = await computePartialLayout({
            classNodes: nodes,
            edges,
            edgeIds: new Set(["e"]),
        });

        expect(routes).toEqual(routeEdges(nodes, edges, new Set(["e"])));
        expect(workers).toHaveLength(1);
        expect(workers[0].terminate).toHaveBeenCalled();
    });

    test("computePartialLayout_workerDoesNotAnswer_failsAfterTheTimeout", async () => {
        vi.useFakeTimers();
        const workers = stubWorker({ hangs: true });

        const layout = computePartialLayout({
            classNodes: nodes,
            edges,
            edgeIds: new Set(["e"]),
        });
        const rejected = expect(layout).rejects.toThrow("took too long");
        await vi.runAllTimersAsync();

        await rejected;
        expect(workers[0].terminate).toHaveBeenCalled();
    });

    test("computePartialLayout_routingTimesOutAfterPlacing_keepsThePlacementWithStraightEdges", async () => {
        vi.useFakeTimers();
        stubWorker({ hangs: true });
        elkPlaces({ new: { x: 0, y: 200 } });

        const layout = computePartialLayout({
            classNodes: [...nodes, classNode("new", 0, 0)],
            edges: [...edges, association("n", "new", "a")],
            classIds: new Set(["new"]),
        });
        await vi.runAllTimersAsync();
        const { positions, routes, routingFailed } = await layout;

        expect(routingFailed).toBe(true);
        expect(positions.has("new")).toBe(true);
        expect(routes.get("n")).toHaveLength(2);
    });

    test("computePartialLayout_onlySelfAssociationToRoute_startsNoWorker", async () => {
        const workers = stubWorker();

        await computePartialLayout({
            classNodes: nodes,
            edges: [association("loop", "a", "a")],
            edgeIds: new Set(["loop"]),
        });

        expect(workers).toHaveLength(0);
    });
});
