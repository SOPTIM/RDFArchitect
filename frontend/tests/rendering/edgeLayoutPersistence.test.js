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

import { beforeEach, describe, expect, test, vi } from "vitest";

import {
    updateClassPositions,
    updateDatasetEdgeLayouts,
    updateDiagramLayout,
    updateEdgeLayouts,
} from "$lib/api/generated/index.ts";
import {
    EdgeLayoutPersistence,
    edgePointDrag,
    toEdgeLayoutDTO,
} from "$lib/rendering/svelteflow/interaction/edgeLayoutPersistence.js";
import {
    createBendPoint,
    createDockingPoint,
} from "$lib/rendering/svelteflow/interaction/edgePointOperations.js";
import { versionControlStore } from "$lib/stores/versionControlStore.ts";

const GRAPH_TARGET = {
    workspaceName: "ds",
    schemaName: "http://example.com/graph",
    diagramUUID: "diagram",
};

function edge(id, edgePoints = [], selected = false) {
    return {
        id,
        type: "association",
        source: `${id}-source-class`,
        target: `${id}-target-class`,
        selected,
        data: {
            sourceObject: `${id}-source-object`,
            targetObject: `${id}-target-object`,
            edgePoints,
        },
    };
}

function withPoints(shownEdge, edgePoints) {
    return { ...shownEdge, data: { ...shownEdge.data, edgePoints } };
}

function selected(shownEdge, isSelected) {
    return { ...shownEdge, selected: isSelected };
}

function answer(data = []) {
    return Promise.resolve({ data });
}

function sentEdges(apiCall, callIndex = 0) {
    return apiCall.mock.calls[callIndex][0].body;
}

function settle() {
    return new Promise(resolve => setTimeout(resolve));
}

/** A persistence over a mutable list of shown edges, like the edges state of the wrapper. */
function persistenceFor(
    initialEdges,
    { target = GRAPH_TARGET, readOnly = false, getLabelsOf } = {},
) {
    const state = { edges: initialEdges, target, readOnly };
    const persistence = new EdgeLayoutPersistence({
        getEdges: () => state.edges,
        setEdges: value => (state.edges = value),
        getTarget: () => state.target,
        isReadOnly: () => state.readOnly,
        getLabelsOf,
    });
    persistence.load(initialEdges);
    const show = nextEdges => {
        state.edges = nextEdges;
        persistence.track(nextEdges);
    };
    return { state, persistence, show };
}

vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: { refreshAfterSave: vi.fn(result => result) },
}));

vi.mock("$lib/api/generated/index.ts", () => ({
    updateClassPositions: vi.fn(),
    updateDatasetClassPositions: vi.fn(),
    updateDatasetDiagramLayout: vi.fn(),
    updateDatasetEdgeLayouts: vi.fn(),
    updateDiagramLayout: vi.fn(),
    updateEdgeLayouts: vi.fn(),
}));

beforeEach(() => {
    vi.clearAllMocks();
    updateEdgeLayouts.mockImplementation(() => answer());
    updateDatasetEdgeLayouts.mockImplementation(() => answer());
    updateDiagramLayout.mockImplementation(() => answer());
    updateClassPositions.mockImplementation(() => answer());
    edgePointDrag.active = false;
});

describe("toEdgeLayoutDTO", () => {
    test("sends the edge points in order with the side of each docking point", () => {
        const source = createDockingPoint(0, 0, "source");
        const bend = createBendPoint(50, 50);
        const target = createDockingPoint(100, 100, "target");

        const layout = toEdgeLayoutDTO(edge("e", [source, bend, target]));

        expect(layout).toEqual({
            kind: "association",
            sourceObject: "e-source-object",
            targetObject: "e-target-object",
            sourceClass: "e-source-class",
            targetClass: "e-target-class",
            points: [
                { id: source.id, x: 0, y: 0, side: "source" },
                { id: bend.id, x: 50, y: 50, side: null },
                {
                    id: target.id,
                    x: 100,
                    y: 100,
                    side: "target",
                },
            ],
        });
    });

    test("keeps the side of a lone docking point at the target", () => {
        const bend = createBendPoint(50, 50);
        const target = createDockingPoint(100, 100, "target");

        const layout = toEdgeLayoutDTO(edge("e", [bend, target]));

        expect(layout.points.map(point => point.side)).toEqual([
            null,
            "target",
        ]);
    });
});

describe("EdgeLayoutPersistence", () => {
    test("loading a diagram saves nothing", () => {
        persistenceFor([edge("e", [createBendPoint(1, 1)])]);

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
    });

    test("saves an edited edge once it is deselected", async () => {
        const shown = edge("e", [], true);
        const { show } = persistenceFor([shown]);
        const bend = createBendPoint(10, 20);

        show([withPoints(shown, [bend])]);
        expect(updateEdgeLayouts).not.toHaveBeenCalled();

        show([selected(withPoints(shown, [bend]), false)]);
        await settle();

        expect(updateEdgeLayouts).toHaveBeenCalledTimes(1);
        expect(updateEdgeLayouts.mock.calls[0][0].path).toEqual(GRAPH_TARGET);
        expect(sentEdges(updateEdgeLayouts)[0].points).toEqual([
            { id: bend.id, x: 10, y: 20, side: null },
        ]);
    });

    test("saves the selected edge right away when asked to and waits for the answer", async () => {
        const shown = edge("e", [], true);
        const { show, persistence } = persistenceFor([shown]);
        show([withPoints(shown, [createBendPoint(10, 20)])]);
        let respond;
        updateEdgeLayouts.mockImplementation(
            () => new Promise(resolve => (respond = resolve)),
        );

        let saved = false;
        const saving = persistence.saveNow().then(() => (saved = true));
        await settle();

        expect(updateEdgeLayouts).toHaveBeenCalledTimes(1);
        expect(saved).toBe(false);

        respond({ data: [] });
        await saving;
        expect(saved).toBe(true);
    });

    test("saves the manually placed labels of an edge together with it", async () => {
        const shown = edge("e", [], true);
        const label = {
            identifiedObjectUUID: "end",
            kind: "multiplicity",
            x: 3,
            y: 4,
        };
        const getLabelsOf = vi.fn(edges =>
            edges.some(saved => saved.id === "e") ? [label] : [],
        );
        const { show } = persistenceFor([shown], { getLabelsOf });
        const docking = createDockingPoint(0, 5, "source");

        show([selected(withPoints(shown, [docking]), false)]);
        await settle();

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
        expect(updateDiagramLayout).toHaveBeenCalledTimes(1);
        const body = updateDiagramLayout.mock.calls[0][0].body;
        expect(body.labels).toEqual([label]);
        expect(body.edges[0].points[0]).toMatchObject({ side: "source" });
    });

    test("saves a diagram across the dataset over the dataset route", async () => {
        const datasetTarget = {
            workspaceName: "ds",
            schemaName: null,
            diagramUUID: "d",
        };
        const shown = edge("e");
        const { show } = persistenceFor([shown], { target: datasetTarget });

        show([withPoints(shown, [createBendPoint(1, 1)])]);
        await settle();

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
        expect(updateDatasetEdgeLayouts.mock.calls[0][0].path).toEqual({
            workspaceName: "ds",
            diagramUUID: "d",
        });
    });

    test("saves nothing in a read only workspace", async () => {
        const shown = edge("e");
        const { show } = persistenceFor([shown], { readOnly: true });

        show([withPoints(shown, [createBendPoint(1, 1)])]);
        await settle();

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
    });

    test("holds the edges back during a node drag and saves them with the classes", async () => {
        const shown = edge("e");
        const { persistence, show } = persistenceFor([shown]);
        const classes = [{ classUUID: "c", xPosition: 1, yPosition: 2 }];

        persistence.beginNodeDrag();
        show([withPoints(shown, [createDockingPoint(5, 5, "source")])]);
        persistence.saveDiagramLayout({ classes, labels: [] });
        await settle();

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
        const diagramLayout = updateDiagramLayout.mock.calls[0][0].body;
        expect(diagramLayout.classes).toBe(classes);
        expect(
            diagramLayout.edges.map(layout => layout.points[0].side),
        ).toEqual(["source"]);
    });

    test("saves all edges after a new layout and nothing more afterwards", async () => {
        const first = edge("first");
        const second = edge("second");
        const { state, persistence } = persistenceFor([first, second]);

        state.edges = [withPoints(first, [createBendPoint(1, 1)]), second];
        persistence.saveDiagramLayout({ edgesToSave: "all" });
        persistence.track(state.edges);
        await settle();

        expect(updateDiagramLayout).toHaveBeenCalledTimes(1);
        expect(sentEdges(updateDiagramLayout).edges).toHaveLength(2);
        expect(updateEdgeLayouts).not.toHaveBeenCalled();
    });

    test("saves the unsaved edges of the previous diagram before loading the next", async () => {
        const shown = edge("e", [], true);
        const { state, persistence, show } = persistenceFor([shown]);
        show([withPoints(shown, [createBendPoint(1, 1)])]);

        state.target = { ...GRAPH_TARGET, diagramUUID: "next" };
        const nextEdges = [edge("other")];
        persistence.load(nextEdges);
        state.edges = nextEdges;
        await settle();

        expect(updateEdgeLayouts.mock.calls[0][0].path.diagramUUID).toBe(
            "diagram",
        );
    });

    test("saves points the editor gave an edge on its own as an automatic layout, once", async () => {
        const shown = edge("loop");
        const { state, persistence, show } = persistenceFor([shown]);
        const loop = withPoints(shown, [
            createDockingPoint(25, 0, "source"),
            createBendPoint(25, -50),
            createDockingPoint(75, 0, "target"),
        ]);

        persistence.saveAutomatically(state.edges, [loop]);
        show([loop]);
        await settle();

        expect(updateDiagramLayout).toHaveBeenCalledTimes(1);
        expect(updateDiagramLayout.mock.calls[0][0].body.automatic).toBe(true);
        expect(
            updateDiagramLayout.mock.calls[0][0].body.edges[0].points,
        ).toHaveLength(3);
        expect(updateEdgeLayouts).not.toHaveBeenCalled();
    });

    test("leaves an edge the user changed before to be saved as usual", async () => {
        const shown = edge("loop");
        const { state, persistence } = persistenceFor([shown]);
        const edited = withPoints(shown, [createBendPoint(1, 1)]);
        persistence.track([selected(edited, true)]);
        state.edges = [edited];

        persistence.saveAutomatically(
            [edited],
            [withPoints(shown, [createBendPoint(2, 2)])],
        );
        await settle();

        expect(updateDiagramLayout).not.toHaveBeenCalled();
    });

    test("sends with keepalive when the page is left", () => {
        const shown = edge("e", [], true);
        const { persistence, show } = persistenceFor([shown]);
        show([withPoints(shown, [createBendPoint(1, 1)])]);

        persistence.saveAll({ keepalive: true });

        expect(updateEdgeLayouts.mock.calls[0][0].keepalive).toBe(true);
    });

    test("sends a new point under the id it was created with, in every request", async () => {
        const shown = edge("e");
        const { show } = persistenceFor([shown]);
        const bend = createBendPoint(1, 1);
        let answerFirstRequest;
        updateEdgeLayouts.mockImplementationOnce(
            () => new Promise(resolve => (answerFirstRequest = resolve)),
        );

        show([withPoints(shown, [bend])]);
        show([withPoints(shown, [{ ...bend, x: 2 }])]);
        await settle();
        expect(updateEdgeLayouts).toHaveBeenCalledTimes(1);

        answerFirstRequest({ data: "success" });
        await settle();

        expect(updateEdgeLayouts).toHaveBeenCalledTimes(2);
        expect(sentEdges(updateEdgeLayouts, 0)[0].points[0].id).toBe(bend.id);
        expect(sentEdges(updateEdgeLayouts, 1)[0].points[0].id).toBe(bend.id);
    });

    test("dissolves a bend point that was never moved off the line before saving", async () => {
        const shown = edge("e");
        const { state, persistence, show } = persistenceFor([shown]);
        const source = createDockingPoint(0, 0, "source");
        const target = createDockingPoint(100, 100, "target");

        show([withPoints(shown, [source, createBendPoint(50, 52), target])]);
        await settle();

        expect(
            sentEdges(updateEdgeLayouts)[0].points.map(point => point.id),
        ).toEqual([source.id, target.id]);
        expect(state.edges[0].data.edgePoints).toEqual([source, target]);
        persistence.track(state.edges);
        expect(updateEdgeLayouts).toHaveBeenCalledTimes(1);
    });

    test("sends nothing if the edge ends up with the points it was saved with", async () => {
        const source = createDockingPoint(0, 0, "source");
        const target = createDockingPoint(100, 100, "target");
        const shown = edge("e", [source, target], true);
        const { show } = persistenceFor([shown]);

        show([withPoints(shown, [source, createBendPoint(50, 50), target])]);
        show([
            selected(
                withPoints(shown, [source, createBendPoint(50, 50), target]),
                false,
            ),
        ]);
        await settle();

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
    });

    test("does not save points the diagram moved on its own", async () => {
        const shown = edge("e", [createDockingPoint(0, 0, "source")]);
        const { state, persistence, show } = persistenceFor([shown]);
        const docked = withPoints(shown, [createDockingPoint(0, 5, "source")]);

        state.edges = [docked];
        persistence.acceptWithoutSaving([shown], state.edges);
        show(state.edges);
        await settle();

        expect(updateEdgeLayouts).not.toHaveBeenCalled();
    });

    test("still saves a dragged point the diagram moved on its own before it was recorded", async () => {
        const shown = edge("e", [createDockingPoint(0, 0, "source")]);
        const { state, persistence, show } = persistenceFor([shown]);
        const dragged = withPoints(shown, [
            createDockingPoint(0, 20, "source"),
        ]);
        const docked = withPoints(shown, [createDockingPoint(0, 25, "source")]);

        edgePointDrag.active = true;
        show([dragged]);
        edgePointDrag.active = false;
        state.edges = [docked];
        persistence.acceptWithoutSaving([dragged], state.edges);
        show(state.edges);
        await settle();

        expect(sentEdges(updateEdgeLayouts)[0].points[0].y).toBe(25);
    });

    test("does not save a point while it is dragged", async () => {
        const shown = edge("e", [], true);
        const { persistence, show } = persistenceFor([shown]);
        const bend = createBendPoint(1, 1);

        edgePointDrag.active = true;
        show([withPoints(shown, [{ ...bend, x: 5 }])]);
        persistence.saveAll({ keepalive: true });
        expect(updateEdgeLayouts).not.toHaveBeenCalled();

        edgePointDrag.active = false;
        persistence.saveAll({ keepalive: true });
        expect(sentEdges(updateEdgeLayouts)[0].points[0].x).toBe(5);
    });

    test("saveDiagramLayout_classesMoved_refreshesTheUndoState", async () => {
        const { persistence } = persistenceFor([edge("e")]);
        const classes = [{ classUUID: "c", xPosition: 1, yPosition: 2 }];

        persistence.saveDiagramLayout({ classes, labels: [] });
        await settle();

        expect(versionControlStore.refreshAfterSave).toHaveBeenCalledTimes(1);
    });

    test("saves classes that moved without any edge or label over the class route", async () => {
        const { persistence } = persistenceFor([edge("e")]);
        const classes = [{ classUUID: "c", xPosition: 1, yPosition: 2 }];

        persistence.beginNodeDrag();
        persistence.saveDiagramLayout({ classes, labels: [] });
        await settle();

        expect(updateDiagramLayout).not.toHaveBeenCalled();
        expect(updateClassPositions.mock.calls[0][0]).toMatchObject({
            path: GRAPH_TARGET,
            body: classes,
        });
    });

    test("saveDiagramLayout_automaticClassesWithoutEdges_sendsTheLayoutAsAutomatic", async () => {
        const { persistence } = persistenceFor([edge("e")]);
        const classes = [{ classUUID: "c", xPosition: 1, yPosition: 2 }];

        persistence.saveDiagramLayout({ classes, labels: [], automatic: true });
        await settle();

        expect(updateClassPositions).not.toHaveBeenCalled();
        expect(updateDiagramLayout.mock.calls[0][0].body).toMatchObject({
            classes,
            automatic: true,
        });
    });

    test("saveDiagramLayout_requestFails_resolvesToFalse", async () => {
        vi.spyOn(console, "error").mockImplementation(() => {});
        const { persistence } = persistenceFor([edge("e")]);
        updateDiagramLayout.mockResolvedValueOnce({ error: { status: 500 } });

        const failed = await persistence.saveDiagramLayout({
            edgesToSave: "all",
        });
        const saved = await persistence.saveDiagramLayout({
            edgesToSave: "all",
        });

        expect([failed, saved]).toEqual([false, true]);
    });

    test("saveDiagramLayout_keepalive_isSentAtOnceAlthoughAnEarlierRequestIsRunning", async () => {
        const { state, persistence } = persistenceFor([edge("e")]);
        updateDiagramLayout.mockReturnValueOnce(new Promise(() => {}));
        persistence.saveDiagramLayout({ edgesToSave: "all" });
        await settle();

        state.edges = [withPoints(state.edges[0], [createBendPoint(5, 5)])];
        persistence.saveDiagramLayout({ classes: [], keepalive: true });

        expect(updateDiagramLayout).toHaveBeenCalledTimes(2);
        expect(updateDiagramLayout.mock.calls[1][0].keepalive).toBe(true);
    });

    test("saveDiagramLayout_editedEdgeSavedBeforeItIsRerouted_sendsBothInOrder", async () => {
        const { state, persistence } = persistenceFor([edge("e")]);
        state.edges = [withPoints(state.edges[0], [createBendPoint(5, 5)])];
        persistence.saveAll();
        state.edges = [withPoints(state.edges[0], [createBendPoint(9, 9)])];

        await persistence.saveDiagramLayout({
            edgesToSave: new Set(["e"]),
            action: { name: "REROUTE_EDGE" },
        });

        expect(sentEdges(updateEdgeLayouts)[0].points[0].x).toBe(5);
        expect(sentEdges(updateDiagramLayout).edges[0].points[0].x).toBe(9);
        expect(updateEdgeLayouts.mock.invocationCallOrder[0]).toBeLessThan(
            updateDiagramLayout.mock.invocationCallOrder[0],
        );
    });

    test("saveDiagramLayout_edgeIdsGiven_savesOnlyThoseEdgesAndKeepsTheOthersForTheirOwnSave", async () => {
        const routed = edge("routed");
        const other = edge("other");
        const { persistence, show } = persistenceFor([routed, other]);
        const classes = [{ classUUID: "c", xPosition: 1, yPosition: 2 }];

        persistence.beginNodeDrag();
        show([
            withPoints(routed, [createDockingPoint(5, 5, "source")]),
            withPoints(other, [createDockingPoint(9, 9, "source")]),
        ]);
        persistence.saveDiagramLayout({
            classes,
            labels: [],
            automatic: true,
            edgesToSave: new Set(["routed"]),
        });
        await settle();

        const automaticSave = updateDiagramLayout.mock.calls[0][0].body;
        expect(automaticSave.automatic).toBe(true);
        expect(automaticSave.edges).toHaveLength(1);
        expect(automaticSave.edges[0].points[0].x).toBe(5);

        persistence.saveAll();
        await settle();

        expect(sentEdges(updateEdgeLayouts, 0)[0].points[0].x).toBe(9);
    });
});
