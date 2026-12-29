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
import { ReactiveClass } from "$lib/models/reactive/models/reactive-class.svelte.js";
import { editorState } from "$lib/sharedState.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";

import ClassEditorButtonsHost from "./ClassEditorButtonsHost.svelte";

const OPEN_CLASS = "0f5c8e1a-3b7d-4c2e-9a61-2d4b8f7e9c10";
const OTHER_CLASS = "3f2b1c44-8a1e-4f2b-9c77-2a5d6e7f8091";
const THIRD_CLASS = "7c9e6679-7425-40de-944b-e07fc1f90ae7";

let mounted = null;
let target = null;
let dialog = null;
let reactiveClass = null;
let classEditorContext = null;

/** The class "Breaker", renamed to "Switch" and not saved yet. */
function createRenamedClass() {
    const cls = new ReactiveClass(
        OPEN_CLASS,
        "http://example.org#",
        "Breaker",
        null,
        null,
        null,
        [],
        [],
        [],
        [],
        () => undefined,
        { classes: [], namespaces: [], datatypes: [] },
    );
    cls.label.value = "Switch";
    return cls;
}

function mountButtons() {
    classEditorContext = {
        readOnly: false,
        workspaceName: "Draft",
        schemaName: "a",
    };
    mounted = mount(ClassEditorButtonsHost, {
        target,
        context: new Map([["classEditor", classEditorContext]]),
        props: { reactiveClass },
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
    mapReactiveClassToClassDto: vi.fn(cls => ({
        uuid: cls.uuid.value,
        label: cls.label.value,
    })),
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
    reactiveClass = createRenamedClass();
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
    async function answer(label) {
        const button = await vi.waitFor(() => {
            const found = [
                ...document.querySelectorAll('[role="alertdialog"] button'),
            ].find(candidate => candidate.textContent.trim() === label);
            expect(found).toBeDefined();
            return found;
        });
        button.click();
    }

    beforeEach(() => {
        editorState.reset();
        editorState.selectedClass.updateValue({ type: null, id: OPEN_CLASS });
        mountButtons();
        mounted.askBeforeOpening(OTHER_CLASS);
    });

    test("handleSave_refusedByTheBackend_staysOnTheClass", async () => {
        const refused = Promise.resolve({ error: { status: 409 } });
        vi.mocked(classStore.replaceClass).mockReturnValueOnce(refused);

        await answer("Save");
        await refused;
        await tick();

        expect(classStore.replaceClass).toHaveBeenCalledTimes(1);
        expect(editorState.selectedClass.getProperty("id")).toBe(OPEN_CLASS);
    });

    test("handleSave_acceptedByTheBackend_opensTheOtherClass", async () => {
        await answer("Save");

        await vi.waitFor(() =>
            expect(editorState.selectedClass.getProperty("id")).toBe(
                OTHER_CLASS,
            ),
        );
    });

    describe("while the save runs", () => {
        let slowSave = null;

        async function endSave() {
            slowSave.resolve({ error: null });
            await new Promise(resolve => setTimeout(resolve, 0));
        }

        beforeEach(async () => {
            slowSave = Promise.withResolvers();
            vi.mocked(classStore.replaceClass).mockReturnValueOnce(
                slowSave.promise,
            );
            await answer("Save");
        });

        test("handleSave_workspaceSwitched_opensNoClass", async () => {
            editorState.reset();
            await endSave();

            expect(editorState.selectedClass.getProperty("id")).toBeNull();
        });

        test("handleSave_schemaSwitched_staysOnTheClass", async () => {
            editorState.classEditorSchema.updateValue({
                classUuid: OPEN_CLASS,
                schemaName: "b",
            });
            await endSave();

            expect(editorState.selectedClass.getProperty("id")).toBe(
                OPEN_CLASS,
            );
        });

        test("handleSave_formerLabelTypedAgain_keepsItAsUnsaved", async () => {
            reactiveClass.label.value = "Breaker";
            await endSave();

            expect(reactiveClass.label.isModified).toBe(true);
            expect(editorState.selectedClass.getProperty("id")).toBe(
                OPEN_CLASS,
            );
        });

        test("handleSave_editedAfterAReload_staysOnTheClass", async () => {
            const reloadedClass = createRenamedClass();
            reloadedClass.label.value = "Fuse";
            mounted.reload(reloadedClass);
            await endSave();

            expect(editorState.selectedClass.getProperty("id")).toBe(
                OPEN_CLASS,
            );
        });

        test("handleSave_reloadedAndSchemaSwitched_dropsTheCachedClassOfTheSavedSchema", async () => {
            vi.mocked(classStore.invalidateGraph).mockClear();
            mounted.reload(createRenamedClass());
            classEditorContext.schemaName = "b";
            editorState.selectedDiagram.trigger();
            flushSync();
            await endSave();

            expect(classStore.invalidateGraph).toHaveBeenCalledWith(
                "Draft",
                "a",
            );
        });

        test("handleSave_askedAgainAndCancelled_staysOnTheClass", async () => {
            mounted.askBeforeOpening(THIRD_CLASS);
            await answer("Cancel");
            await endSave();

            expect(editorState.selectedClass.getProperty("id")).toBe(
                OPEN_CLASS,
            );
        });

        test("handleSave_askedAgainAndClosedWithEscape_staysOnTheClass", async () => {
            mounted.askBeforeOpening(THIRD_CLASS);
            await vi.waitFor(() =>
                expect(
                    document.querySelector('[role="alertdialog"]'),
                ).not.toBeNull(),
            );
            document.querySelector('[role="alertdialog"]').dispatchEvent(
                new KeyboardEvent("keydown", {
                    key: "Escape",
                    bubbles: true,
                }),
            );
            await vi.waitFor(() =>
                expect(
                    document.querySelector('[role="alertdialog"]'),
                ).toBeNull(),
            );
            await endSave();

            expect(editorState.selectedClass.getProperty("id")).toBe(
                OPEN_CLASS,
            );
        });

        test("handleSave_askedAgainAndNotAnswered_opensTheClassAnsweredFor", async () => {
            mounted.askBeforeOpening(THIRD_CLASS);
            await endSave();

            expect(editorState.selectedClass.getProperty("id")).toBe(
                OTHER_CLASS,
            );
        });
    });
});
