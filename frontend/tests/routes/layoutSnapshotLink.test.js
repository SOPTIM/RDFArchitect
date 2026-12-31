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
import { afterEach, expect, test, vi } from "vitest";

import { probeBackendConnection } from "$lib/api/backendConnectionMonitor.svelte.js";
import { loadSnapshot } from "$lib/api/generated/index.ts";
import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import Layout from "../../src/routes/+layout.svelte";

import { goto } from "$app/navigation";
import { page } from "$app/state";

const TOKEN = "u8hPlR9wEogJqoqFoomzEw";
const SNAPSHOT_WORKSPACE = `SNAPSHOT_Grid_${TOKEN}`;

let mounted = null;
let target = null;

async function openLink(url) {
    page.url = new URL(url);
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(Layout, { target });
    for (let i = 0; i < 5; i++) {
        await new Promise(resolve => setTimeout(resolve, 0));
        flushSync();
    }
}

vi.mock("$app/state", () => ({
    page: { url: new URL("http://localhost/"), state: {} },
}));
vi.mock("$app/navigation", () => ({
    afterNavigate: vi.fn(),
    beforeNavigate: vi.fn(),
    goto: vi.fn(async () => {}),
    replaceState: vi.fn(),
}));
vi.mock("$lib/config/runtime", () => ({
    PUBLIC_BACKEND_URL: "",
    PUBLIC_DESKTOP: false,
    PUBLIC_EMBED_SESSION_HANDSHAKE: false,
    PUBLIC_SHARE_SNAPSHOT_ENABLED: true,
}));
vi.mock(
    "$lib/api/backendConnectionMonitor.svelte.js",
    async importOriginal => ({
        ...(await importOriginal()),
        installBackendFetchInterceptor: vi.fn(),
        probeBackendConnection: vi.fn(),
    }),
);
vi.mock("$lib/eventhandling/toastStore.svelte.js", () => ({
    toastStore: {
        dismiss: vi.fn(),
        error: vi.fn(),
        getToasts: vi.fn(() => []),
        info: vi.fn(),
        success: vi.fn(),
    },
}));
vi.mock("$lib/api/generated/index.ts", async importOriginal => ({
    ...(await importOriginal()),
    loadSnapshot: vi.fn(async () => ({ data: "SUCCESS" })),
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
vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: {
        canRedo: vi.fn(async () => false),
        canUndo: vi.fn(async () => false),
        refreshAfterReload: vi.fn(async () => {}),
        knownHistoryEnds: vi.fn(() => ({ canUndo: false, canRedo: false })),
        subscribe: vi.fn(() => () => {}),
    },
}));

afterEach(() => {
    if (mounted) unmount(mounted);
    mounted = null;
    target?.remove();
    vi.clearAllMocks();
});

test("loadSnapshot_sessionHasOtherWorkspaces_opensTheSnapshotWorkspace", async () => {
    // A session can hold other workspaces, listed in no particular order.
    vi.mocked(workspaceStore.getWorkspaces).mockResolvedValue([
        { label: "team-model" },
        { label: SNAPSHOT_WORKSPACE },
    ]);

    await openLink(
        `http://localhost/?snapshot=${TOKEN}&class=urn%3Aclass%3AACLineSegment`,
    );

    expect(goto).toHaveBeenCalledExactlyOnceWith(
        `/mainpage?${new URLSearchParams({ workspace: SNAPSHOT_WORKSPACE, class: "urn:class:ACLineSegment" })}`,
    );
});

test.each([
    { name: "workspaceListFails_staysAndShowsAnError", workspaces: null },
    {
        name: "workspaceListFailsAndLinkNamesWorkspace_staysAndShowsAnError",
        workspaces: null,
        parameters: "&workspace=Grid",
    },
    {
        name: "noSnapshotWorkspace_staysAndShowsAnError",
        workspaces: [{ label: "team-model" }],
    },
])("loadSnapshot_$name", async ({ workspaces, parameters = "" }) => {
    vi.mocked(workspaceStore.getWorkspaces).mockResolvedValue(workspaces);

    await openLink(`http://localhost/?snapshot=${TOKEN}${parameters}`);

    expect(goto).not.toHaveBeenCalled();
    expect(toastStore.success).not.toHaveBeenCalled();
    expect(toastStore.error).toHaveBeenCalledTimes(1);
});

test("loadSnapshot_newSessionAndProbeAnsweredLast_opensTheSnapshotWorkspace", async () => {
    // The backend starts a session for each request without a cookie, and the last answer's
    // cookie stays.
    let cookie = null;
    const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
    vi.mocked(probeBackendConnection).mockImplementationOnce(async () => {
        const session = cookie ?? [];
        await sleep(20);
        cookie = session;
    });
    vi.mocked(loadSnapshot).mockImplementationOnce(async () => {
        const session = cookie ?? [];
        session.push({ label: SNAPSHOT_WORKSPACE });
        cookie = session;
        await sleep(40);
        return { data: "SUCCESS" };
    });
    vi.mocked(workspaceStore.getWorkspaces).mockImplementation(
        async () => cookie,
    );

    await openLink(`http://localhost/?snapshot=${TOKEN}`);

    await vi.waitFor(() =>
        expect(goto).toHaveBeenCalledExactlyOnceWith(
            `/mainpage?workspace=${SNAPSHOT_WORKSPACE}`,
        ),
    );
});

test.each([
    {
        name: "backendDoesNotAnswer_doesNotBlameTheLink",
        response: undefined,
        expected: "The backend did not answer",
    },
    {
        name: "backendRefusesToken_saysTheLinkIsInvalid",
        response: { status: 500 },
        expected: "The snapshot link is invalid or has expired",
    },
])("loadSnapshot_$name", async ({ response, expected }) => {
    vi.mocked(loadSnapshot).mockResolvedValueOnce({ error: {}, response });

    await openLink(`http://localhost/?snapshot=${TOKEN}`);

    expect(goto).not.toHaveBeenCalled();
    expect(toastStore.error).toHaveBeenCalledExactlyOnceWith(
        "Could not load snapshot",
        expect.stringContaining(expected),
    );
});

test.each([
    {
        name: "linkNamesWorkspaceOfTheSession_opensIt",
        requested: "team-model",
        expected: "team-model",
    },
    {
        name: "linkNamesUnknownWorkspace_opensTheSnapshotWorkspace",
        requested: "Grid",
        expected: SNAPSHOT_WORKSPACE,
    },
])("loadSnapshot_$name", async ({ requested, expected }) => {
    vi.mocked(workspaceStore.getWorkspaces).mockResolvedValue([
        { label: "team-model" },
        { label: SNAPSHOT_WORKSPACE },
    ]);

    await openLink(
        `http://localhost/?snapshot=${TOKEN}&workspace=${requested}&schema=EQ`,
    );

    expect(goto).toHaveBeenCalledExactlyOnceWith(
        `/mainpage?workspace=${expected}&schema=EQ`,
    );
});
