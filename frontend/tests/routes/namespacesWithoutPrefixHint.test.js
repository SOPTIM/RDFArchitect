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
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import NamespacesWithoutPrefixHintHost from "./NamespacesWithoutPrefixHintHost.svelte";

const EXT = "http://example.org/ext#";
const DCT = "http://purl.org/dc/terms/";

let mounted = null;
let target = null;

async function settle() {
    for (let i = 0; i < 5; i++) {
        flushSync();
        await tick();
        await new Promise(resolve => setTimeout(resolve, 0));
    }
}

async function render() {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(NamespacesWithoutPrefixHintHost, {
        target,
        props: { workspaceName: "ws", schemaName: "schema" },
    });
    await settle();
}

function hint() {
    return document.querySelector(
        '[data-testid="namespaces-without-prefix-hint"]',
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        isReadOnly: vi.fn(),
        getNamespaces: vi.fn(),
        getAvailableNamespaces: vi.fn(),
        saveNamespaces: vi.fn(),
    },
}));

beforeEach(() => {
    workspaceStore.isReadOnly.mockResolvedValue(false);
    workspaceStore.getNamespaces.mockResolvedValue([]);
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: EXT, configuredPrefix: null, generatesRdfXmlPrefix: true },
        { iri: DCT, configuredPrefix: "dct", generatesRdfXmlPrefix: false },
    ]);
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

test("render_namespaceGeneratesPrefix_listsOnlyThatNamespace", async () => {
    await render();

    expect(workspaceStore.getAvailableNamespaces).toHaveBeenCalledWith(
        "ws",
        "schema",
    );
    expect(hint().textContent).toContain("These namespaces have no prefix");
    expect(
        [...hint().querySelectorAll("li")].map(li => li.textContent.trim()),
    ).toEqual([EXT]);
});

test("render_configuredNamespace_showsConfiguredPrefix", async () => {
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: DCT, configuredPrefix: "dct", generatesRdfXmlPrefix: true },
    ]);

    await render();

    const [prefix, iri] = hint().querySelector("li").children;
    expect(prefix.textContent.trim()).toBe("dct:");
    expect(iri.textContent.trim()).toBe(DCT);
});

test("render_noNamespaceGeneratesPrefix_hidesHint", async () => {
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: DCT, configuredPrefix: "dct", generatesRdfXmlPrefix: false },
    ]);

    await render();

    expect(hint()).toBeNull();
});

test("clickCreateNamespaces_hint_opensNamespacesDialogWithMissingNamespace", async () => {
    await render();

    [...hint().querySelectorAll("button")]
        .find(button => button.textContent.includes("Create Namespaces"))
        .click();
    await settle();

    expect(document.body.textContent).toContain("Edit Namespaces - ws");
    const firstRow = document.querySelector('[data-testid="namespace-row"]');
    expect(firstRow.querySelectorAll("input")[1].value).toBe(EXT);
});

test("forceReload_namespacesSaved_hidesHintAfterReload", async () => {
    await render();
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: EXT, configuredPrefix: null, generatesRdfXmlPrefix: false },
    ]);

    forceReloadTrigger.trigger();
    await settle();

    expect(hint()).toBeNull();
});
