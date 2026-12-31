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

import { describe, expect, test, vi } from "vitest";

import {
    decorateEdges,
    EDGE_Z_INDEX,
    ELEVATED_EDGE_Z_INDEX,
    classesNeedingLayout,
    edgesNeedingLayout,
    edgesOfClasses,
    edgesToRerouteAfterMove,
    elevateEdges,
    hiddenUntilLaidOut,
    isRaisedBySelection,
    laidOut,
    needsFullLayout,
    onlySelectedEdgeId,
    PENDING_LAYOUT_CLASS,
    shown,
} from "$lib/rendering/svelteflow/diagram/diagramElements.js";
import { toEdgeLayoutDTO } from "$lib/rendering/svelteflow/interaction/edgeLayoutPersistence.js";
import {
    getSourceDockingPoint,
    getTargetDockingPoint,
} from "$lib/rendering/svelteflow/interaction/edgePointOperations.js";

function renderedPoint(id, x, y, side = null) {
    return { id, x, y, side };
}

function renderedEdge(edgePoints) {
    return {
        id: "edge",
        type: "association",
        source: "source-class",
        target: "target-class",
        data: { sourceObject: "a", targetObject: "b", edgePoints },
    };
}

vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: { refreshAfterSave: vi.fn(result => result) },
}));

vi.mock("$lib/api/generated/index.ts", () => ({}));

describe("decorateEdges", () => {
    test("marks the rendered docking points with their side", () => {
        const [edge] = decorateEdges([
            renderedEdge([
                renderedPoint("s", 0, 0, "source"),
                renderedPoint("m", 50, 50),
                renderedPoint("t", 100, 100, "target"),
            ]),
        ]);

        expect(edge.data.edgePoints).toEqual([
            { id: "s", x: 0, y: 0, isDockingPoint: true, side: "source" },
            { id: "m", x: 50, y: 50 },
            { id: "t", x: 100, y: 100, isDockingPoint: true, side: "target" },
        ]);
    });

    test("recognizes a lone docking point at the target", () => {
        const [edge] = decorateEdges([
            renderedEdge([
                renderedPoint("m", 50, 50),
                renderedPoint("t", 100, 100, "target"),
            ]),
        ]);

        expect(getSourceDockingPoint(edge.data.edgePoints)).toBeNull();
        expect(getTargetDockingPoint(edge.data.edgePoints).id).toBe("t");
    });

    test("sends the rendered points back as they were rendered", () => {
        const [edge] = decorateEdges([
            renderedEdge([
                renderedPoint("s", 0, 0, "source"),
                renderedPoint("t", 100, 100, "target"),
            ]),
        ]);

        expect(toEdgeLayoutDTO(edge).points).toEqual([
            { id: "s", x: 0, y: 0, side: "source" },
            { id: "t", x: 100, y: 100, side: "target" },
        ]);
    });
});

describe("elevateEdges", () => {
    test("raises the elevated edge and lowers the others", () => {
        const edges = elevateEdges(
            [
                { id: "a", selected: true, zIndex: EDGE_Z_INDEX },
                { id: "b", selected: false, zIndex: ELEVATED_EDGE_Z_INDEX },
            ],
            edge => edge.selected,
        );

        expect(edges.map(edge => edge.zIndex)).toEqual([
            ELEVATED_EDGE_Z_INDEX,
            EDGE_Z_INDEX,
        ]);
    });

    test("returns the same array when nothing changes", () => {
        const edges = [{ id: "a", selected: false, zIndex: EDGE_Z_INDEX }];

        expect(elevateEdges(edges, edge => edge.selected)).toBe(edges);
    });
});

describe("isRaisedBySelection", () => {
    test("raises the edited edge and every selected self-association", () => {
        expect(
            isRaisedBySelection({ id: "ab", source: "a", target: "b" }, "ab"),
        ).toBe(true);
        expect(
            isRaisedBySelection(
                { id: "aa", source: "a", target: "a", selected: true },
                null,
            ),
        ).toBe(true);
    });

    test("does not raise other selected edges or unselected self-associations", () => {
        expect(
            isRaisedBySelection(
                { id: "ab", source: "a", target: "b", selected: true },
                null,
            ),
        ).toBe(false);
        expect(
            isRaisedBySelection(
                { id: "aa", source: "a", target: "a", selected: false },
                "ab",
            ),
        ).toBe(false);
    });
});

describe("onlySelectedEdgeId", () => {
    test("returns the id of the only selected edge", () => {
        expect(
            onlySelectedEdgeId([
                { id: "a", selected: false },
                { id: "b", selected: true },
            ]),
        ).toBe("b");
    });

    test("returns null when several edges are selected", () => {
        expect(
            onlySelectedEdgeId([
                { id: "a", selected: true },
                { id: "b", selected: true },
            ]),
        ).toBeNull();
    });
});

describe("needsFullLayout", () => {
    const classAt = (id, x, needsLayout) => ({
        id,
        type: "class",
        position: { x, y: 0 },
        data: { needsLayout },
    });

    test("needsFullLayout_noClassLaidOut_returnsTrue", () => {
        expect(
            needsFullLayout([classAt("a", 100, true), classAt("b", 0, true)]),
        ).toBe(true);
    });

    test("needsFullLayout_oneClassLaidOutAtTheOrigin_returnsFalse", () => {
        expect(
            needsFullLayout([classAt("a", 0, false), classAt("b", 0, true)]),
        ).toBe(false);
    });

    test("needsFullLayout_onlyLabels_returnsFalse", () => {
        expect(
            needsFullLayout([
                { id: "l", type: "label", position: { x: 0, y: 0 } },
            ]),
        ).toBe(false);
    });
});

describe("classesNeedingLayout", () => {
    test("classesNeedingLayout_mixedNodes_returnsOnlyTheClassesThatNeedOne", () => {
        expect(
            classesNeedingLayout([
                { id: "placed", type: "class", data: { needsLayout: false } },
                { id: "new", type: "class", data: { needsLayout: true } },
                { id: "l", type: "label", data: { needsLayout: true } },
                { id: "noFlag", type: "class", data: {} },
            ]),
        ).toEqual(["new"]);
    });
});

describe("hiddenUntilLaidOut", () => {
    test("hiddenUntilLaidOut_elementNeedingLayout_isHiddenUntilLaidOut", () => {
        const hidden = hiddenUntilLaidOut({
            id: "a",
            data: { needsLayout: true },
        });

        expect(hidden.class).toBe(PENDING_LAYOUT_CLASS);
        expect(laidOut(hidden)).toEqual({
            id: "a",
            data: { needsLayout: false },
        });
    });

    test("shown_elementThatCouldNotBeLaidOut_isShownAgain", () => {
        const hidden = hiddenUntilLaidOut({
            id: "a",
            data: { needsLayout: true },
        });

        expect(shown(hidden)).toEqual({ id: "a", data: { needsLayout: true } });
    });

    test("hiddenUntilLaidOut_laidOutElement_staysVisible", () => {
        const element = { id: "a", data: { needsLayout: false } };

        expect(hiddenUntilLaidOut(element)).toBe(element);
    });
});

describe("edgesNeedingLayout", () => {
    test("edgesNeedingLayout_mixedEdges_returnsOnlyTheEdgesThatNeedOne", () => {
        expect(
            edgesNeedingLayout([
                { id: "routed", data: { needsLayout: false } },
                { id: "new", data: { needsLayout: true } },
                { id: "noData" },
            ]),
        ).toEqual(["new"]);
    });
});

describe("edgesOfClasses", () => {
    test("edgesOfClasses_edgesAndLoops_returnsThoseTouchingTheClasses", () => {
        const edges = [
            { id: "ab", source: "a", target: "b" },
            { id: "bc", source: "b", target: "c" },
            { id: "aa", source: "a", target: "a" },
            { id: "cd", source: "c", target: "d" },
        ];

        expect(edgesOfClasses(edges, ["a"])).toEqual(["ab", "aa"]);
    });
});

describe("edgesToRerouteAfterMove", () => {
    test("edgesToRerouteAfterMove_twoClassesMovedTogether_skipsTheEdgeBetweenThemAndLoops", () => {
        const edges = [
            { id: "ab", source: "a", target: "b" },
            { id: "bc", source: "b", target: "c" },
            { id: "aa", source: "a", target: "a" },
            { id: "cd", source: "c", target: "d" },
        ];

        expect([...edgesToRerouteAfterMove(edges, ["a", "b"])]).toEqual(["bc"]);
    });
});
