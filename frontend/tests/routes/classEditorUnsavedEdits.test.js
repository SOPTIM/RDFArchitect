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

import { flushSync, mount, unmount } from "svelte";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
import {
    ClassType,
    editorState,
    forceReloadTrigger,
} from "$lib/sharedState.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { navigateToClass } from "$lib/utils/model-navigation.js";

import MainPage from "../../src/routes/mainpage/+page.svelte";

import { beforeNavigate, goto } from "$app/navigation";

const WORKSPACES = [{ label: "Draft" }, { label: "Review" }];
const CLASS = "5f0c1e5e-0000-4000-8000-000000000001";
const OTHER_CLASS = "5f0c1e5e-0000-4000-8000-000000000002";

let schemasOfClass;
let mounted;
let target;

async function settle() {
    for (let i = 0; i < 8; i++) {
        await new Promise(resolve => setTimeout(resolve, 0));
        flushSync();
    }
}

function openClass(classUUID) {
    navigateToClass({
        workspaceName: "Review",
        schemaName: "eq",
        packageUUID: "p-1",
        classUUID,
    });
}

/** Navigates as the router does: every component may cancel. */
function navigateTo(path) {
    const cancel = vi.fn();
    const from = { url: new URL("/mainpage", "http://localhost") };
    const to = { url: new URL(path, "http://localhost") };
    vi.mocked(beforeNavigate).mock.calls.forEach(([guard]) =>
        guard({ from, to, cancel }),
    );
    return { cancel, to };
}

function comment() {
    return target.querySelector("textarea");
}

async function editComment(text = "edited") {
    comment().value = text;
    comment().dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
}

async function removeAttribute() {
    target.querySelector('[title="Remove attribute"]').click();
    await settle();
}

function question() {
    return document.querySelector("[role=alertdialog]");
}

async function answer(name) {
    [...question().querySelectorAll("button")]
        .find(button => button.textContent.trim() === name)
        .click();
    await settle();
}

function selection() {
    return [
        editorState.selectedWorkspace.getValue(),
        editorState.selectedDiagram.getProperty("id"),
        editorState.selectedClass.getProperty("id"),
        editorState.classEditorSchema.getProperty("schemaName"),
    ];
}

vi.mock("$app/navigation", () => ({ beforeNavigate: vi.fn(), goto: vi.fn() }));
vi.mock("$lib/config/runtime", () => ({
    PUBLIC_BACKEND_URL: "",
    PUBLIC_DESKTOP: false,
    PUBLIC_SHARE_SNAPSHOT_ENABLED: false,
    PUBLIC_GIT_IMPORT_ENABLED: false,
}));
vi.mock("../../src/routes/mainpage/renderingWrapper.svelte", () => ({
    default: () => {},
}));
vi.mock(
    "../../src/routes/mainpage/packageNavigation/packageNavigation.svelte",
    () => ({ default: () => {} }),
);
vi.mock(
    "../../src/routes/mainpage/classEditor/fetch-class-editor-context.js",
    () => ({
        getClasses: async () => [],
        getPackages: async () => [],
        getDataTypes: async () => [
            { prefix: "http://example.org/#", label: "Int" },
        ],
    }),
);
vi.mock("$lib/actions/schemaExtensionActions.js", async importOriginal => ({
    ...(await importOriginal()),
    getClassSchemas: async (_, classUUID) =>
        schemasOfClass.map(schemaName => ({
            schemaName,
            classUUID,
            present: true,
        })),
}));
vi.mock("$lib/stores/crossProfileStore.ts", () => ({
    crossProfileStore: {
        getDiagram: async () => ({
            classes: [
                {
                    uuid: "merged",
                    sources: schemasOfClass.map(name => ({
                        schema: { name },
                        classUUID: CLASS,
                    })),
                },
            ],
        }),
        invalidateWorkspace: vi.fn(),
    },
}));
vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: { getGraphs: async () => [{}, {}] },
}));
vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: {
        getClassInfo: async (_, schemaName, uuid) => ({
            uuid,
            prefix: "http://example.org/#",
            label: "Pump",
            comment: `${uuid} in ${schemaName}`,
            stereotypes: [],
            attributes: ["a", "b"].map(label => ({
                uuid: `5f0c1e5e-0000-4000-8000-00000000000${label}`,
                prefix: "http://example.org/#",
                label,
                dataType: { prefix: "http://example.org/#", label: "Int" },
                multiplicity: "1..1",
                stereotypes: [],
            })),
            associationPairs: [],
            enumEntries: [],
        }),
        getClasses: async () => [],
        replaceClass: vi.fn(),
        invalidateGraph: vi.fn(),
    },
}));
vi.mock("$lib/stores/datatypesStore.ts", () => ({
    datatypesStore: {
        getStereotypes: async () => [],
        getPrimitives: async () => [],
        getDatatypes: async () => [],
        getEnums: async () => [],
        invalidateGraph: vi.fn(),
    },
}));
vi.mock("$lib/stores/workspaceStore.ts", async () => {
    const { writable } = await import("svelte/store");
    const state = writable({ data: null, loading: false, error: null });
    return {
        workspaceStore: {
            subscribe: state.subscribe,
            set: state.set,
            getWorkspaces: vi.fn(),
            isReadOnly: async () => false,
            getGitLink: async () => null,
            getSelectableNamespaces: async () => [],
        },
    };
});

beforeEach(async () => {
    vi.stubGlobal(
        "ResizeObserver",
        class {
            observe() {}
            disconnect() {}
        },
    );
    schemasOfClass = ["eq", "ssh"];
    vi.mocked(classStore.replaceClass).mockResolvedValue({ error: null });
    vi.mocked(workspaceStore.getWorkspaces).mockResolvedValue(WORKSPACES);
    workspaceStore.set({ data: WORKSPACES, loading: false, error: null });
    editorState.reset();
    openClass(CLASS);
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(MainPage, { target });
    await settle();
});

afterEach(() => {
    unmount(mounted);
    target.remove();
    vi.clearAllMocks();
    vi.unstubAllGlobals();
});

describe("a selection that closes the class editor or opens another class", () => {
    const LEAVE = [
        [
            "click another workspace tab",
            () =>
                target.querySelector('[role=tab][aria-label="Draft"]').click(),
        ],
        ["reset the selection", () => editorState.reset()],
        ["open another class", () => openClass(OTHER_CLASS)],
        [
            "show another schema of the class",
            () =>
                editorState.classEditorSchema.updateValue({
                    classUuid: CLASS,
                    schemaName: "ssh",
                }),
        ],
    ];

    test.each(LEAVE)(
        "leaveClass_unsavedEdits_keepsClassAndSelectionUntilDiscarded (%s)",
        async (_, leave) => {
            const before = selection();
            await editComment();
            const editor = comment();

            leave();
            await settle();
            expect(question()).not.toBeNull();
            await answer("Cancel");
            expect(selection()).toEqual(before);
            expect(comment()).toBe(editor);
            expect(comment().value).toBe("edited");

            leave();
            await settle();
            await answer("Discard");
            expect(selection()).not.toEqual(before);
            expect(comment()?.value).not.toBe("edited");
        },
    );

    test.each(LEAVE)("leaveClass_noEdits_doesNotAsk (%s)", async (_, leave) => {
        const before = selection();

        leave();
        await settle();

        expect(question()).toBeNull();
        expect(selection()).not.toEqual(before);
    });

    test.each([
        ["open another class", () => openClass(OTHER_CLASS)],
        ["press Escape", () => eventStack.executeNewestEvent()],
        ["go back to another page", () => navigateTo("/changelog")],
    ])(
        "leaveClass_textStillInASelectionField_asksAndKeepsIt (%s)",
        async (_, leave) => {
            const label = [...target.querySelectorAll("label")].find(
                ({ textContent }) => textContent === "Derived from",
            );
            const superClass = document.getElementById(label.htmlFor);
            superClass.focus();
            superClass.value = "http://example.org/#Thing";
            superClass.dispatchEvent(new Event("input", { bubbles: true }));
            await settle();

            leave();
            await settle();
            expect(question()).not.toBeNull();
            await answer("Cancel");

            expect(superClass.value).toBe("http://example.org/#Thing");
        },
    );

    test("leaveClass_saveRefused_keepsTheClassOpen", async () => {
        vi.mocked(classStore.replaceClass).mockResolvedValueOnce({
            error: { status: 409 },
        });
        await editComment();
        openClass(OTHER_CLASS);
        await settle();
        await answer("Save");
        expect(comment().value).toBe("edited");

        openClass(OTHER_CLASS);
        await settle();
        await answer("Save");
        expect(comment().value).toBe(`${OTHER_CLASS} in eq`);
    });

    test.each([
        ["comment", () => editComment()],
        ["removed attribute", () => removeAttribute()],
    ])("leaveClass_duringTheSave_goesOnOnceSaved (%s)", async (_, edit) => {
        const slowSave = Promise.withResolvers();
        vi.mocked(classStore.replaceClass).mockReturnValueOnce(
            slowSave.promise,
        );
        await edit();
        openClass(OTHER_CLASS);
        await settle();
        await answer("Save");
        editorState.reset();
        await settle();
        expect(question()).not.toBeNull();

        slowSave.resolve({ error: null });
        await settle();

        expect(question()).toBeNull();
        expect(comment().value).toBe(`${OTHER_CLASS} in eq`);
    });
});

test("selectGraph_mergedClass_asksOnlyIfTheEditorWouldShowAnotherSchema", async () => {
    editorState.reset();
    editorState.selectWorkspace("Review");
    editorState.selectedClass.updateValue({
        type: ClassType.MERGED_CLASS,
        id: "merged",
    });
    await settle();
    await editComment();

    editorState.selectGraph("Review", "eq");
    await settle();
    expect(question()).toBeNull();
    expect(comment().value).toBe("edited");

    editorState.selectGraph("Review", "ssh");
    await settle();
    expect(question()).not.toBeNull();
    await answer("Cancel");
    expect(comment().value).toBe("edited");
});

test("reload_mergedClassGoneFromItsSchema_showsTheOtherSchema", async () => {
    editorState.reset();
    editorState.selectWorkspace("Review");
    editorState.selectedClass.updateValue({
        type: ClassType.MERGED_CLASS,
        id: "merged",
    });
    await settle();
    await editComment();

    schemasOfClass = ["ssh"];
    forceReloadTrigger.trigger();
    await settle();

    expect(question()).toBeNull();
    expect(comment()).not.toBeNull();
    expect(
        editorState.openClassOccurrences.getProperty("activeSchemaName"),
    ).toBe("ssh");
});

test("renameGraph_unsavedEdits_keepsThemWithoutAsking", async () => {
    await editComment();

    editorState.renameGraph("Review", "eq", "eq2");
    await settle();

    expect(question()).toBeNull();
    expect(editorState.selectedClassGraph.getValue()).toBe("eq2");
    expect(comment().value).toBe("edited");
});

test("openAnotherPage_unsavedEdits_goesOnOnceDiscarded", async () => {
    await editComment();

    const { cancel, to } = navigateTo("/changelog");
    await settle();
    expect(cancel).toHaveBeenCalled();
    expect(goto).not.toHaveBeenCalled();

    await answer("Discard");
    expect(goto).toHaveBeenCalledWith(to.url);
});

test("reloadPage_unsavedEdits_letsTheBrowserAsk", async () => {
    const reload = () => {
        const event = new Event("beforeunload", { cancelable: true });
        window.dispatchEvent(event);
        return event.defaultPrevented;
    };
    expect(reload()).toBe(false);

    await editComment();

    expect(reload()).toBe(true);
});
