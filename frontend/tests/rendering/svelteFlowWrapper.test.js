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

import { flushSync, mount, tick, unmount } from "svelte";
import { fromStore, writable } from "svelte/store";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import { EdgeLayoutPersistence } from "$lib/rendering/svelteflow/interaction/edgeLayoutPersistence.js";
import { layoutDiagram } from "$lib/rendering/svelteflow/layout/elkLayout.js";
import {
    computePartialLayout,
    RoutingTimeoutError,
} from "$lib/rendering/svelteflow/layout/partialLayout.js";
import SvelteFlowWrapper from "$lib/rendering/svelteflow/svelteFlowWrapper.svelte";
import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
import { versionControlStore } from "$lib/stores/versionControlStore.ts";
import { userSettings } from "$lib/userSettings.svelte.js";

const flow = vi.hoisted(() => ({
    svelteFlow: {
        fitView: vi.fn(async () => true),
        fitBounds: vi.fn(async () => true),
        getInternalNode: vi.fn(() => undefined),
        getViewport: vi.fn(() => ({ x: 0, y: 0, zoom: 1 })),
        setViewport: vi.fn(),
    },
    nodesInitialized: null,
    props: null,
}));

function classNode(id, x, y, needsLayout = false) {
    return {
        id,
        type: "class",
        position: { x, y },
        data: { label: id, attributes: [], enumEntries: [], needsLayout },
    };
}

function associationEdge(id, source, target, needsLayout = false) {
    return {
        id,
        type: "association",
        source,
        target,
        data: { edgePoints: [], needsLayout },
    };
}

// SvelteFlow cannot measure nodes in jsdom, so it is replaced and the tests mark the nodes as
// measured themselves.
vi.mock("@xyflow/svelte", async importOriginal => {
    const { fromStore, writable } = await import("svelte/store");
    flow.nodesInitialized = writable(false);
    const nodesInitialized = fromStore(flow.nodesInitialized);
    return {
        ...(await importOriginal()),
        SvelteFlow: (_anchor, props) => {
            flow.props = props;
        },
        Background: () => {},
        useSvelteFlow: () => flow.svelteFlow,
        useNodes: () => ({ current: [] }),
        useEdges: () => ({ current: [] }),
        useNodesInitialized: () => nodesInitialized,
    };
});

vi.mock("$lib/rendering/svelteflow/layout/elkLayout.js", () => ({
    layoutDiagram: vi.fn(),
    prewarmLayout: vi.fn(),
}));

vi.mock("$lib/rendering/svelteflow/layout/partialLayout.js", () => ({
    computePartialLayout: vi.fn(),
    RoutingTimeoutError: class RoutingTimeoutError extends Error {},
}));

vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: {
        canRedo: vi.fn(async () => false),
        registerUnsavedChanges: vi.fn(() => () => {}),
    },
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        isReadOnly: vi.fn(async () => false),
        getNamespaces: vi.fn(async () => []),
        getSelectableNamespaces: vi.fn(async () => []),
    },
}));

describe("svelteFlowWrapper", () => {
    let component;
    let diagramNodes;
    const loading = { isLoading: false };

    beforeEach(() => {
        vi.clearAllMocks();
        flow.nodesInitialized.set(false);
    });

    afterEach(() => {
        unmount(component);
        document.body.innerHTML = "";
    });

    async function mountDiagram(nodes, { measure = true, edges = [] } = {}) {
        diagramNodes = writable(nodes);
        const currentNodes = fromStore(diagramNodes);
        component = mount(SvelteFlowWrapper, {
            target: document.body,
            props: {
                get nodes() {
                    return currentNodes.current;
                },
                edges,
                get isLoading() {
                    return loading.isLoading;
                },
                set isLoading(value) {
                    loading.isLoading = value;
                },
            },
        });
        flushSync();
        if (measure) {
            await measureNodes();
        }
    }

    async function measureNodes() {
        flow.nodesInitialized.set(false);
        flushSync();
        flow.nodesInitialized.set(true);
        flushSync();
        await tick();
    }

    async function reloadDiagram(nodes) {
        forceReloadTrigger.trigger();
        flushSync();
        diagramNodes.set(nodes);
        flushSync();
        await measureNodes();
    }

    async function triggerReload() {
        forceReloadTrigger.trigger();
        flushSync();
        await tick();
    }

    function fitCount() {
        return (
            flow.svelteFlow.fitBounds.mock.calls.length +
            flow.svelteFlow.fitView.mock.calls.length
        );
    }

    test("mount_diagramWithLayout_fitsViewOnce", async () => {
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)]);

        expect(fitCount()).toBe(1);
    });

    test("reload_sameDiagramWithNewNodes_keepsView", async () => {
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)]);

        await reloadDiagram([classNode("a", 10, 20), classNode("b", 320, 40)]);
        await triggerReload();

        expect(fitCount()).toBe(1);
    });

    test("reload_afterAutoLayout_keepsView", async () => {
        layoutDiagram.mockImplementation(async classNodes => ({
            nodes: classNodes.map((node, index) => ({
                ...node,
                position: { x: index * 300, y: 40 },
            })),
            layoutedEdges: [],
        }));
        await mountDiagram([
            classNode("a", 0, 0, true),
            classNode("b", 0, 0, true),
        ]);
        await vi.waitFor(() => expect(layoutDiagram).toHaveBeenCalled());
        await new Promise(resolve => setTimeout(resolve));
        const fitsAfterLayout = fitCount();

        await triggerReload();

        expect(fitsAfterLayout).toBeGreaterThan(0);
        expect(fitCount()).toBe(fitsAfterLayout);
    });

    test("mount_classesNeedingLayoutAwayFromTheOrigin_laysOutTheDiagram", async () => {
        layoutDiagram.mockImplementation(async classNodes => ({
            nodes: classNodes,
            layoutedEdges: [],
        }));

        await mountDiagram([
            classNode("a", 10, 20, true),
            classNode("b", 300, 40, true),
        ]);

        await vi.waitFor(() => expect(layoutDiagram).toHaveBeenCalled());
    });

    test("reload_afterAutoLayout_endsTheLoadingState", async () => {
        layoutDiagram.mockImplementation(async classNodes => ({
            nodes: classNodes.map((node, index) => ({
                ...node,
                position: { x: index * 300, y: 40 },
            })),
            layoutedEdges: [],
        }));
        await mountDiagram([
            classNode("a", 0, 0, true),
            classNode("b", 0, 0, true),
        ]);
        await vi.waitFor(() => expect(layoutDiagram).toHaveBeenCalled());
        await new Promise(resolve => setTimeout(resolve));

        loading.isLoading = true;
        await triggerReload();

        expect(loading.isLoading).toBe(false);
    });

    test("mount_laidOutClassesAtTheOrigin_keepsTheirPositions", async () => {
        await mountDiagram([classNode("a", 0, 0), classNode("b", 0, 0)]);
        await new Promise(resolve => setTimeout(resolve));

        expect(layoutDiagram).not.toHaveBeenCalled();
        expect(computePartialLayout).not.toHaveBeenCalled();
    });

    test("mount_someClassesNeedingLayout_placesOnlyThemAsAnAutomaticLayout", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        computePartialLayout.mockResolvedValue({
            positions: new Map([["new", { x: 400, y: 60 }]]),
            routes: new Map(),
        });

        await mountDiagram([
            classNode("a", 10, 20),
            classNode("new", 0, 0, true),
        ]);
        await vi.waitFor(() => expect(save).toHaveBeenCalled());

        expect(layoutDiagram).not.toHaveBeenCalled();
        expect([...computePartialLayout.mock.calls[0][0].classIds]).toEqual([
            "new",
        ]);
        expect(computePartialLayout).toHaveBeenCalledTimes(1);
        expect(save.mock.calls[0][0]).toMatchObject({
            automatic: true,
            classes: [expect.objectContaining({ classUUID: "new" })],
        });
    });

    test("mount_classNeedingLayoutWhileRedoIsPossible_placesItWithoutSaving", async () => {
        versionControlStore.canRedo.mockResolvedValueOnce(true);
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        computePartialLayout.mockResolvedValue({
            positions: new Map([["new", { x: 400, y: 60 }]]),
            routes: new Map(),
        });

        await mountDiagram([
            classNode("a", 10, 20),
            classNode("new", 0, 0, true),
        ]);
        await vi.waitFor(() =>
            expect(computePartialLayout).toHaveBeenCalledTimes(1),
        );
        await new Promise(resolve => setTimeout(resolve));

        expect(save).not.toHaveBeenCalled();
        expect(loading.isLoading).toBe(false);
    });

    test("mount_routingFailsWhileRedoIsPossible_warnsAboutTheStraightEdges", async () => {
        versionControlStore.canRedo.mockResolvedValueOnce(true);
        const showWarning = vi.spyOn(toastStore, "warning");
        computePartialLayout.mockResolvedValue({
            positions: new Map([["new", { x: 400, y: 60 }]]),
            routes: new Map(),
            routingFailed: true,
        });

        await mountDiagram([
            classNode("a", 10, 20),
            classNode("new", 0, 0, true),
        ]);

        await vi.waitFor(() =>
            expect(showWarning).toHaveBeenCalledWith(
                "Edges not routed",
                expect.any(String),
            ),
        );
    });

    test("mount_edgeNeedingLayoutBetweenLaidOutClasses_routesOnlyItAsAnAutomaticLayout", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        computePartialLayout.mockResolvedValue({
            positions: new Map(),
            routes: new Map([
                [
                    "new",
                    [
                        { x: 110, y: 40 },
                        { x: 200, y: 120 },
                        { x: 300, y: 60 },
                    ],
                ],
            ]),
        });

        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)], {
            edges: [
                associationEdge("old", "a", "b"),
                associationEdge("new", "b", "a", true),
            ],
        });
        await vi.waitFor(() => expect(save).toHaveBeenCalled());

        expect(layoutDiagram).not.toHaveBeenCalled();
        expect(computePartialLayout).toHaveBeenCalledTimes(1);
        const [input] = computePartialLayout.mock.calls[0];
        expect([...input.classIds]).toEqual([]);
        expect([...input.edgeIds]).toEqual(["new"]);
        expect(save.mock.calls[0][0]).toMatchObject({
            automatic: true,
            classes: [],
        });
        expect([...save.mock.calls[0][0].edgesToSave]).toEqual(["new"]);
    });

    test("mount_noClassOrEdgeNeedingLayout_runsNoLayout", async () => {
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)], {
            edges: [associationEdge("old", "a", "b")],
        });
        await new Promise(resolve => setTimeout(resolve));

        expect(layoutDiagram).not.toHaveBeenCalled();
        expect(computePartialLayout).not.toHaveBeenCalled();
    });

    test("reload_whileClassesArePlaced_fitsOnlyTheNewDiagramAfterItsOwnPlacement", async () => {
        const finishes = [];
        computePartialLayout.mockImplementation(
            () => new Promise(resolve => finishes.push(resolve)),
        );
        const placed = id => ({
            positions: new Map([[id, { x: 400, y: 60 }]]),
            routes: new Map(),
        });
        await mountDiagram([
            classNode("a", 10, 20),
            classNode("newA", 0, 0, true),
        ]);
        await vi.waitFor(() => expect(finishes).toHaveLength(1));

        await reloadDiagram([
            classNode("b", 10, 20),
            classNode("newB", 0, 0, true),
        ]);
        await vi.waitFor(() => expect(finishes).toHaveLength(2));
        finishes[0](placed("newA"));
        await new Promise(resolve => setTimeout(resolve));
        const fitsAfterDroppedPlacement = fitCount();
        finishes[1](placed("newB"));
        await vi.waitFor(() => expect(fitCount()).toBe(1));

        expect(fitsAfterDroppedPlacement).toBe(0);
    });

    test("mount_someClassesNeedingLayout_showsTheLoadingStateBeforeTheyAreMeasured", async () => {
        await mountDiagram(
            [classNode("a", 10, 20), classNode("new", 0, 0, true)],
            { measure: false },
        );

        expect(loading.isLoading).toBe(true);
        expect(computePartialLayout).not.toHaveBeenCalled();
    });

    test("applyPartialLayout_whileALayoutRuns_ignoresTheSecondCall", async () => {
        let finish;
        computePartialLayout.mockImplementation(
            () => new Promise(resolve => (finish = resolve)),
        );
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)]);

        const first = component.applyPartialLayout({ classIds: ["a"] });
        await component.applyPartialLayout({ classIds: ["b"] });
        finish({ positions: new Map(), routes: new Map() });
        await first;
        computePartialLayout.mockResolvedValue({
            positions: new Map(),
            routes: new Map(),
        });
        await component.applyPartialLayout({ classIds: ["b"] });

        expect(computePartialLayout).toHaveBeenCalledTimes(2);
        expect(
            computePartialLayout.mock.calls.map(([input]) => [
                ...input.classIds,
            ]),
        ).toEqual([["a"], ["b"]]);
    });

    test("applyPartialLayout_layoutFails_showsAnErrorAndUnblocks", async () => {
        const showError = vi.spyOn(toastStore, "error");
        vi.spyOn(console, "error").mockImplementation(() => {});
        computePartialLayout.mockRejectedValueOnce(new Error("broken"));
        await mountDiagram([classNode("a", 10, 20)]);

        await component.applyPartialLayout({ classIds: ["a"] });
        computePartialLayout.mockResolvedValue({
            positions: new Map(),
            routes: new Map(),
        });
        await component.applyPartialLayout({ classIds: ["a"] });

        expect(showError).toHaveBeenCalledWith(
            "Layout failed",
            "The diagram elements could not be laid out.",
        );
        expect(computePartialLayout).toHaveBeenCalledTimes(2);
    });

    test("applyPartialLayout_classPlaced_savesItsNewPositionInOneRequest", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        computePartialLayout.mockResolvedValue({
            positions: new Map([["b", { x: 500, y: 60 }]]),
            routes: new Map(),
        });
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)]);

        await component.applyPartialLayout({ classIds: ["b"] });

        expect(save).toHaveBeenCalledTimes(1);
        expect(save.mock.calls[0][0].classes).toEqual([
            expect.objectContaining({
                classUUID: "b",
                xPosition: 500,
                yPosition: 60,
            }),
        ]);
    });

    test("applyPartialLayout_otherDiagramLoadedMeanwhile_dropsTheResult", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        let finish;
        computePartialLayout.mockImplementation(
            () => new Promise(resolve => (finish = resolve)),
        );
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)]);

        const running = component.applyPartialLayout({ classIds: ["b"] });
        await reloadDiagram([classNode("c", 10, 20)]);
        finish({
            positions: new Map([["b", { x: 500, y: 60 }]]),
            routes: new Map(),
        });
        await running;

        expect(save).not.toHaveBeenCalled();
    });

    test("applyPartialLayout_failsAfterOtherDiagramLoaded_showsNoError", async () => {
        const error = vi.spyOn(toastStore, "error");
        vi.spyOn(console, "error").mockImplementation(() => {});
        let fail;
        computePartialLayout.mockImplementation(
            () => new Promise((_resolve, reject) => (fail = reject)),
        );
        await mountDiagram([classNode("a", 10, 20), classNode("b", 300, 40)]);

        const running = component.applyPartialLayout({ classIds: ["b"] });
        await reloadDiagram([classNode("c", 10, 20)]);
        fail(new Error("worker failed"));
        await running;

        expect(error).not.toHaveBeenCalled();
    });

    test.each([
        [true, "success", "Laid out diagram"],
        [false, "error", "Layout not saved"],
    ])(
        "resetLayout_saved%s_shows%sToastOnceAnswered",
        async (saved, kind, title) => {
            const toasts = {
                success: vi.spyOn(toastStore, "success"),
                error: vi.spyOn(toastStore, "error"),
            };
            let answer;
            const save = vi
                .spyOn(EdgeLayoutPersistence.prototype, "saveDiagramLayout")
                .mockReturnValue(new Promise(resolve => (answer = resolve)));
            layoutDiagram.mockImplementation(async classNodes => ({
                nodes: classNodes,
                layoutedEdges: [],
            }));
            try {
                await mountDiagram([
                    classNode("a", 10, 20),
                    classNode("b", 300, 40),
                ]);

                await component.applyELKLayout({ reset: true });
                expect(toasts.success).not.toHaveBeenCalled();
                answer(saved);
                await tick();

                expect(toasts[kind]).toHaveBeenCalledWith(
                    title,
                    expect.any(String),
                );
                expect(
                    toasts[saved ? "error" : "success"],
                ).not.toHaveBeenCalled();
            } finally {
                save.mockRestore();
            }
        },
    );

    async function dropClassWithRerouting(computeResult) {
        userSettings.set("rerouteEdgesOfMovedClasses", true);
        computePartialLayout.mockImplementation(computeResult);
        const moved = classNode("a", 10, 20);
        await mountDiagram([moved, classNode("b", 300, 40)], {
            edges: [associationEdge("ab", "a", "b")],
        });
        flow.props.onnodedragstart({ node: moved, nodes: [moved] });
        flow.props.onnodedragstop({
            node: moved,
            nodes: [{ ...moved, position: { x: 50, y: 60 } }],
        });
        await new Promise(resolve => setTimeout(resolve));
        flushSync();
    }

    test("dropClass_edgesRerouted_savesTheMoveWithAllItsEdgesInOneRequest", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        try {
            await dropClassWithRerouting(async () => ({
                positions: new Map(),
                routes: new Map([
                    [
                        "ab",
                        [
                            { x: 100, y: 80, role: "source" },
                            { x: 300, y: 80, role: "target" },
                        ],
                    ],
                ]),
            }));

            expect(computePartialLayout).toHaveBeenCalledWith(
                expect.objectContaining({ edgeIds: new Set(["ab"]) }),
            );
            expect(save).toHaveBeenCalledTimes(1);
            expect(save).toHaveBeenCalledWith(
                expect.objectContaining({
                    classes: [expect.objectContaining({ classUUID: "a" })],
                    edgesToSave: "changed",
                }),
            );
            expect(loading.isLoading).toBe(false);
        } finally {
            userSettings.set("rerouteEdgesOfMovedClasses", false);
        }
    });

    test("dropClass_reroutingTakesTooLong_savesTheMoveAndWarns", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        const warning = vi.spyOn(toastStore, "warning");
        try {
            await dropClassWithRerouting(async () => {
                throw new RoutingTimeoutError();
            });

            expect(save).toHaveBeenCalledTimes(1);
            expect(save).toHaveBeenCalledWith(
                expect.objectContaining({
                    classes: [expect.objectContaining({ classUUID: "a" })],
                }),
            );
            expect(warning).toHaveBeenCalledWith(
                "Edges not rerouted",
                expect.stringContaining('"a"'),
            );
            expect(loading.isLoading).toBe(false);
        } finally {
            userSettings.set("rerouteEdgesOfMovedClasses", false);
        }
    });

    test("dropClass_otherDiagramLoadedWhileItsEdgesAreRerouted_savesTheMove", async () => {
        userSettings.set("rerouteEdgesOfMovedClasses", true);
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        computePartialLayout.mockImplementation(() => new Promise(() => {}));
        const moved = classNode("a", 10, 20);
        await mountDiagram([moved, classNode("b", 300, 40)], {
            edges: [associationEdge("ab", "a", "b")],
        });

        try {
            flow.props.onnodedragstart({ node: moved, nodes: [moved] });
            flow.props.onnodedragstop({
                node: moved,
                nodes: [{ ...moved, position: { x: 50, y: 60 } }],
            });
            await tick();
            expect(save).not.toHaveBeenCalled();
            await reloadDiagram([classNode("c", 10, 20)]);

            expect(save).toHaveBeenCalledWith(
                expect.objectContaining({
                    classes: [
                        expect.objectContaining({
                            classUUID: "a",
                            xPosition: 50,
                            yPosition: 60,
                        }),
                    ],
                }),
            );
        } finally {
            userSettings.set("rerouteEdgesOfMovedClasses", false);
        }
    });

    test.each([
        ["pageLeft", true, () => window.dispatchEvent(new Event("pagehide"))],
        ["diagramClosed", false, () => unmount(component)],
    ])(
        "dropClass_%sWhileItsEdgesAreRerouted_savesTheMoveOnce",
        async (_name, keepalive, leave) => {
            const save = vi.spyOn(
                EdgeLayoutPersistence.prototype,
                "saveDiagramLayout",
            );
            let finish;
            try {
                await dropClassWithRerouting(
                    () => new Promise(resolve => (finish = resolve)),
                );
                expect(save).not.toHaveBeenCalled();

                leave();
                finish({ positions: new Map(), routes: new Map() });
                await new Promise(resolve => setTimeout(resolve));

                expect(save).toHaveBeenCalledTimes(1);
                expect(save.mock.calls[0][0]).toMatchObject({
                    classes: [{ classUUID: "a", xPosition: 50, yPosition: 60 }],
                    keepalive,
                });
            } finally {
                userSettings.set("rerouteEdgesOfMovedClasses", false);
            }
        },
    );

    test.each([
        [
            "applyPartialLayout",
            () => component.applyPartialLayout({ edgeIds: ["ab"] }),
        ],
        ["resetLayout", () => component.applyELKLayout({ reset: true })],
    ])(
        "%s_edgePointsNotSavedYet_savesThemBeforeTheLayout",
        async (_name, layOut) => {
            const calls = [];
            vi.spyOn(
                EdgeLayoutPersistence.prototype,
                "saveAll",
            ).mockImplementation(() => calls.push("edge points"));
            vi.spyOn(
                EdgeLayoutPersistence.prototype,
                "saveDiagramLayout",
            ).mockImplementation(async () => calls.push("layout"));
            computePartialLayout.mockResolvedValue({
                positions: new Map(),
                routes: new Map(),
            });
            layoutDiagram.mockImplementation(async classNodes => ({
                nodes: classNodes,
                layoutedEdges: new Map(),
            }));
            try {
                await mountDiagram(
                    [classNode("a", 10, 20), classNode("b", 300, 40)],
                    { edges: [associationEdge("ab", "a", "b")] },
                );
                calls.length = 0;

                await layOut();

                expect(calls).toEqual(["edge points", "layout"]);
            } finally {
                vi.restoreAllMocks();
            }
        },
    );

    test("applyELKLayout_onLoadAndOnReset_savesOnlyTheFirstAsAutomatic", async () => {
        const save = vi.spyOn(
            EdgeLayoutPersistence.prototype,
            "saveDiagramLayout",
        );
        layoutDiagram.mockImplementation(async classNodes => ({
            nodes: classNodes,
            layoutedEdges: [],
        }));
        await mountDiagram([classNode("a", 0, 0, true)]);
        await vi.waitFor(() => expect(save).toHaveBeenCalledTimes(1));

        await component.applyELKLayout({ reset: true });

        expect(save.mock.calls.map(([layout]) => layout.automatic)).toEqual([
            true,
            false,
        ]);
    });
});
