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

import { flushSync, mount, unmount } from "svelte";
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { saveWorkspace } from "$lib/desktop/saveWorkspace.js";
import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
import { editorState } from "$lib/sharedState.svelte.js";
import { versionControlStore } from "$lib/stores/versionControlStore.ts";

import Layout from "../../src/routes/+layout.svelte";

import { goto } from "$app/navigation";
import { page } from "$app/state";

let mounted = null;
let target = null;
let field = null;

function pressCtrlS({ repeat = false } = {}) {
    const event = new KeyboardEvent("keydown", {
        key: "s",
        code: "KeyS",
        ctrlKey: true,
        repeat,
        bubbles: true,
        cancelable: true,
    });
    field.dispatchEvent(event);
    flushSync();
    return event;
}

async function settle() {
    for (let i = 0; i < 5; i++) {
        await new Promise(resolve => setTimeout(resolve, 0));
        flushSync();
    }
}

vi.mock("$app/state", () => ({
    page: { url: new URL("http://localhost/changelog"), state: {} },
}));
vi.mock("$app/navigation", () => ({
    afterNavigate: vi.fn(),
    beforeNavigate: vi.fn(),
    goto: vi.fn(),
    replaceState: vi.fn(),
}));
vi.mock("$lib/config/runtime", () => ({
    PUBLIC_BACKEND_URL: "",
    PUBLIC_DESKTOP: true,
    PUBLIC_DESKTOP_HEARTBEAT_SECONDS: 10,
    PUBLIC_EMBED_SESSION_HANDSHAKE: false,
    PUBLIC_SHARE_SNAPSHOT_ENABLED: false,
    PUBLIC_GIT_IMPORT_ENABLED: false,
}));
vi.mock(
    "$lib/api/backendConnectionMonitor.svelte.js",
    async importOriginal => ({
        ...(await importOriginal()),
        installBackendFetchInterceptor: vi.fn(),
        probeBackendConnection: vi.fn(),
    }),
);
vi.mock("$lib/desktop/desktopApi.js", () => ({
    listRecoveredWorkspaces: vi.fn(async () => []),
    sendGoodbye: vi.fn(),
    sendHeartbeat: vi.fn(async () => ({ unsavedWorkspaces: [] })),
}));
vi.mock("$lib/desktop/saveWorkspace.js", async importOriginal => ({
    ...(await importOriginal()),
    saveWorkspace: vi.fn(async () => "saved"),
}));
vi.mock("$lib/stores/workspaceStore.ts", async () => {
    const { writable } = await import("svelte/store");
    const state = writable({ data: [], loading: false, error: null });
    return {
        workspaceStore: {
            subscribe: state.subscribe,
            getNamespaces: vi.fn(async () => []),
            getSelectableNamespaces: vi.fn(async () => []),
            getWorkspaces: vi.fn(async () => []),
            isReadOnly: vi.fn(async () => false),
            updateReadonly: vi.fn(),
        },
    };
});
vi.mock("$lib/stores/versionControlStore.ts", async () => {
    const { writable } = await import("svelte/store");
    const undoableWorkspaces = writable([]);
    return {
        versionControlStore: {
            canRedo: vi.fn(async () => false),
            canUndo: vi.fn(async () => false),
            refreshAfterReload: vi.fn(async () => {}),
            knownHistoryEnds: (undoable, workspace) => ({
                canUndo: undoable.includes(workspace),
                canRedo: false,
            }),
            subscribe: undoableWorkspaces.subscribe,
            setUndoable: undoableWorkspaces.set,
            undo: vi.fn(async () => ({ error: null, skipped: true })),
        },
    };
});

beforeEach(async () => {
    vi.mocked(saveWorkspace).mockClear();
    editorState.reset();
    editorState.selectedWorkspace.updateValue("Draft");
    target = document.createElement("div");
    document.body.appendChild(target);
    field = document.createElement("input");
    document.body.appendChild(field);
    mounted = mount(Layout, { target });
    await settle();
    field.focus();
});

afterEach(() => {
    if (mounted) unmount(mounted);
    mounted = null;
    target?.remove();
    field?.remove();
    editorState.reset();
});

test("keydown_ctrlSHeldInTextField_savesTheWorkspaceOnce", () => {
    const events = [
        pressCtrlS(),
        ...[1, 2, 3].map(() => pressCtrlS({ repeat: true })),
    ];

    expect(events.every(event => event.defaultPrevented)).toBe(true);
    expect(saveWorkspace).toHaveBeenCalledExactlyOnceWith("Draft", {
        saveAs: false,
    });
});

test.each([
    {
        name: "textSelected_leavesCopyToBrowser",
        selected: true,
        expectedCopies: 0,
        expectedPrevented: false,
    },
    {
        name: "noSelection_copiesSelectedClass",
        selected: false,
        expectedCopies: 1,
        expectedPrevented: true,
    },
])("keydown_ctrlC_$name", ({ selected, expectedCopies, expectedPrevented }) => {
    const copyClass = vi.fn();
    const unregister = shortcutStore.register(
        "copyClass",
        ["ctrl", "c"],
        copyClass,
    );
    const text = document.createElement("p");
    text.textContent = "generated shape";
    document.body.appendChild(text);
    if (selected) {
        window.getSelection().selectAllChildren(text);
    }
    const event = new KeyboardEvent("keydown", {
        key: "c",
        code: "KeyC",
        ctrlKey: true,
        bubbles: true,
        cancelable: true,
    });

    text.dispatchEvent(event);

    expect(copyClass).toHaveBeenCalledTimes(expectedCopies);
    expect(event.defaultPrevented).toBe(expectedPrevented);
    unregister();
    window.getSelection().removeAllRanges();
    text.remove();
});

test.each([
    {
        name: "onConstraintsPage_opensWorkspaceLog",
        path: "/shacl",
        expected: "/changelog?scope=workspace",
    },
    {
        name: "elsewhere_opensChangelog",
        path: "/mainpage",
        expected: "/changelog",
    },
])("keydown_ctrlShiftH_$name", ({ path, expected }) => {
    page.url = new URL(`http://localhost${path}`);
    field.blur();

    document.body.dispatchEvent(
        new KeyboardEvent("keydown", {
            key: "H",
            code: "KeyH",
            ctrlKey: true,
            shiftKey: true,
            bubbles: true,
            cancelable: true,
        }),
    );

    expect(goto).toHaveBeenLastCalledWith(expected);
    page.url = new URL("http://localhost/changelog");
});

test("keydown_ctrlZ_undoesOnlyWhatTheStoreKnowsForTheSelectedWorkspace", async () => {
    const pressCtrlZ = async () => {
        document.body.dispatchEvent(
            new KeyboardEvent("keydown", {
                key: "z",
                code: "KeyZ",
                ctrlKey: true,
                bubbles: true,
                cancelable: true,
            }),
        );
        await settle();
    };
    field.blur();

    await pressCtrlZ();
    expect(versionControlStore.undo).not.toHaveBeenCalled();

    versionControlStore.setUndoable(["Draft"]);
    await pressCtrlZ();
    expect(versionControlStore.undo).toHaveBeenCalledTimes(1);

    editorState.selectedWorkspace.updateValue("Other");
    await pressCtrlZ();
    expect(versionControlStore.undo).toHaveBeenCalledTimes(1);
});
