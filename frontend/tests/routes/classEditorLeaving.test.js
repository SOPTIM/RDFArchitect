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
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";

import ClassEditor from "../../src/routes/mainpage/classEditor/classEditor.svelte";

import { beforeNavigate, goto } from "$app/navigation";

let mounted;
let target;

async function settle() {
    for (let i = 0; i < 5; i++) {
        await new Promise(resolve => setTimeout(resolve, 0));
        flushSync();
    }
}

/**
 * Navigates as the router does: every component may cancel. Returns whether one did. A `null` path
 * stands for reloading or closing the window.
 */
async function navigateTo(path) {
    const navigation = {
        from: { url: new URL("/mainpage", "http://localhost") },
        to: path && { url: new URL(path, "http://localhost") },
        cancel: vi.fn(),
    };
    vi.mocked(beforeNavigate).mock.calls.forEach(([guard]) =>
        guard(navigation),
    );
    await settle();
    return navigation.cancel.mock.calls.length > 0;
}

function questions() {
    return document.querySelectorAll("[role=alertdialog]");
}

async function click(name) {
    [...questions()[0].querySelectorAll("button")]
        .find(button => button.textContent.trim() === name)
        .click();
    await settle();
}

async function editComment() {
    const comment = target.querySelector("textarea");
    comment.value = "edited";
    comment.dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
}

vi.mock("$app/navigation", () => ({ beforeNavigate: vi.fn(), goto: vi.fn() }));
vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));
vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: { getClassInfo: vi.fn(), getClasses: vi.fn(async () => []) },
}));
vi.mock("$lib/stores/packageStore.ts", () => ({
    packageStore: { getPackages: async () => ({ internal: [], external: [] }) },
}));
vi.mock("$lib/stores/datatypesStore.ts", () => ({
    datatypesStore: {
        getStereotypes: async () => [],
        getPrimitives: async () => [],
        getDatatypes: async () => [],
        getEnums: async () => [],
    },
}));
vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        isReadOnly: async () => false,
        getSelectableNamespaces: async () => [],
    },
}));
vi.mock(
    "../../src/routes/mainpage/classEditor/fetch-class-editor-context.js",
    () => ({
        getClasses: async () => [],
        getPackages: async () => [],
        getDataTypes: async () => [],
    }),
);

beforeEach(async () => {
    vi.stubGlobal(
        "ResizeObserver",
        class {
            observe() {}
            disconnect() {}
        },
    );
    classStore.getClassInfo.mockResolvedValue({
        uuid: "c1",
        prefix: "http://example.org/#",
        label: "A",
        comment: "text",
        stereotypes: [],
        attributes: [],
        associationPairs: [],
        enumEntries: [],
    });
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(ClassEditor, {
        target,
        props: { workspaceName: "ws", schemaName: "eq", classUuid: "c1" },
    });
    await settle();
});

afterEach(() => {
    unmount(mounted);
    target.remove();
    vi.clearAllMocks();
    vi.unstubAllGlobals();
});

test.each(["/shacl?file=f1", "/changelog", "/migrate"])(
    "openAnotherPage_unsavedClassEdits_asksFirst (%s)",
    async path => {
        expect(await navigateTo(path)).toBe(false);
        await editComment();

        expect(await navigateTo(path)).toBe(true);
        expect(questions()).toHaveLength(1);
        expect(goto).not.toHaveBeenCalled();

        await click("Discard");
        expect(goto).toHaveBeenCalledWith(new URL(path, "http://localhost"));
        expect(await navigateTo(path)).toBe(false);
    },
);

test.each(["/mainpage?class=c1", null])(
    "stayOnThePageOrReload_unsavedClassEdits_doesNotAsk (%s)",
    async path => {
        await editComment();

        expect(await navigateTo(path)).toBe(false);
        expect(questions()).toHaveLength(0);
    },
);

test("unsavedDialog_escape_forgetsTheAction", async () => {
    const action = vi.fn();
    await editComment();
    eventStack.guardAction(action);
    await settle();

    questions()[0].dispatchEvent(
        new KeyboardEvent("keydown", { key: "Escape", bubbles: true }),
    );
    await vi.waitFor(() => expect(questions()).toHaveLength(0));
    mounted.closeClassEditor();
    await settle();
    await click("Discard");

    expect(action).not.toHaveBeenCalled();
});
