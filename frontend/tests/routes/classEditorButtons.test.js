/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

import { flushSync, mount, tick, unmount } from "svelte";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
import { editorState } from "$lib/sharedState.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";

import ClassEditorButtons from "../../src/routes/mainpage/classEditor/components/ClassEditorButtons.svelte";

let mounted = null;
let target = null;
let dialog = null;

function mountButtons(props = {}) {
    mounted = mount(ClassEditorButtons, {
        target,
        context: new Map([
            [
                "classEditor",
                { readOnly: false, workspaceName: "Draft", schemaName: "a" },
            ],
        ]),
        props: {
            reactiveClass: {
                isValid: true,
                isModified: true,
                associations: { isModified: false },
                save() {
                    this.isModified = false;
                },
            },
            showDiscardSaveConfirmDialog: false,
            pendingAction: null,
            closeClassEditor: vi.fn(),
            ...props,
        },
    });
    flushSync();
}

function pressCtrlSWhileTyping() {
    return shortcutStore.handleEvent(
        new KeyboardEvent("keydown", {
            key: "s",
            code: "KeyS",
            ctrlKey: true,
            cancelable: true,
        }),
        { typing: true },
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));
vi.mock("$lib/models/reactive/mapper/map-reactive-object-to-dto.js", () => ({
    mapReactiveClassToClassDto: vi.fn(() => ({ uuid: "c-1" })),
}));
vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: {
        replaceClass: vi.fn(async () => ({ error: null })),
        invalidateGraph: vi.fn(),
    },
}));
vi.mock("$lib/stores/datatypesStore.ts", () => ({
    datatypesStore: { invalidateGraph: vi.fn() },
}));
vi.mock("$lib/stores/crossProfileStore.ts", () => ({
    crossProfileStore: { invalidateWorkspace: vi.fn() },
}));

beforeEach(() => {
    vi.mocked(classStore.replaceClass).mockClear();
    target = document.createElement("div");
    document.body.appendChild(target);
});

afterEach(() => {
    if (mounted) unmount(mounted);
    mounted = null;
    target?.remove();
    dialog?.remove();
    dialog = null;
});

describe("the class editor's Ctrl+S in a text field", () => {
    beforeEach(() => mountButtons());

    test("handleEvent_typingWithClassChanges_savesTheClass", () => {
        expect(pressCtrlSWhileTyping()).toBe(true);

        expect(classStore.replaceClass).toHaveBeenCalledTimes(1);
    });

    test("handleEvent_typingInADialogOnTop_leavesTheClassAlone", () => {
        dialog = document.createElement("div");
        dialog.setAttribute("role", "dialog");
        document.body.appendChild(dialog);

        expect(pressCtrlSWhileTyping()).toBe(false);

        expect(classStore.replaceClass).not.toHaveBeenCalled();
    });
});

describe("the question about unsaved changes when another class is opened", () => {
    async function answerSave() {
        await vi.waitFor(() =>
            expect(
                document.querySelector('[title="Save changes"]'),
            ).not.toBeNull(),
        );
        document.querySelector('[title="Save changes"]').click();
    }

    beforeEach(() => {
        editorState.selectedClass.updateValue({ type: null, id: "c-1" });
        mountButtons({
            showDiscardSaveConfirmDialog: true,
            pendingAction: () =>
                editorState.selectedClass.updateValue({
                    type: null,
                    id: "c-2",
                }),
        });
    });

    test("handleSave_refusedByTheBackend_staysOnTheClass", async () => {
        const refused = Promise.resolve({ error: { status: 409 } });
        vi.mocked(classStore.replaceClass).mockReturnValueOnce(refused);

        await answerSave();
        await refused;
        await tick();

        expect(classStore.replaceClass).toHaveBeenCalledTimes(1);
        expect(editorState.selectedClass.getProperty("id")).toBe("c-1");
    });

    test("handleSave_acceptedByTheBackend_opensTheOtherClass", async () => {
        await answerSave();

        await vi.waitFor(() =>
            expect(editorState.selectedClass.getProperty("id")).toBe("c-2"),
        );
    });

    test("handleSave_workspaceSwitchedDuringTheSave_opensNoClass", async () => {
        const slowSave = Promise.withResolvers();
        vi.mocked(classStore.replaceClass).mockReturnValueOnce(
            slowSave.promise,
        );

        await answerSave();
        editorState.reset();
        slowSave.resolve({ error: null });
        await new Promise(resolve => setTimeout(resolve, 0));

        expect(editorState.selectedClass.getProperty("id")).toBeNull();
    });
});
