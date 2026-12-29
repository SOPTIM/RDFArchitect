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

import { validateSchema } from "$lib/api/generated/index.ts";
import { CGMESVersion } from "$lib/models/cgmes-constants.js";
import { graphStore } from "$lib/stores/graphStore.ts";
import { ontologyStore } from "$lib/stores/ontologyStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import ExportDialog from "../../src/routes/ExportDialog.svelte";

const WORKSPACE = "cgmes";
const SCHEMA = "http://graph#Equipment";

let mounted = null;
let target = null;

async function settle() {
    for (let i = 0; i < 5; i++) {
        flushSync();
        await tick();
        await new Promise(resolve => setTimeout(resolve, 0));
    }
}

async function open() {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(ExportDialog, {
        target,
        props: {
            showDialog: true,
            lockedWorkspaceName: WORKSPACE,
            lockedSchemaName: SCHEMA,
        },
    });
    await settle();
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

// Only the one call is replaced: the dialog reaches for other generated calls, and a factory
// without them would not provide those exports.
vi.mock("$lib/api/generated/index.ts", async importOriginal => ({
    ...(await importOriginal()),
    validateSchema: vi.fn(),
}));

vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: { getGraphs: vi.fn(), invalidateWorkspace: vi.fn() },
}));

vi.mock("$lib/stores/ontologyStore.ts", () => ({
    ontologyStore: {
        getOntologyForGraph: vi.fn(),
        generateOntologyEntries: vi.fn(),
    },
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        getWorkspaces: vi.fn(),
        getNamespaces: vi.fn(),
        getAvailableNamespaces: vi.fn(),
        isReadOnly: vi.fn(),
        saveNamespaces: vi.fn(),
    },
}));

beforeEach(() => {
    validateSchema.mockResolvedValue({ data: { valid: true, issues: [] } });
    graphStore.getGraphs.mockResolvedValue([
        { name: SCHEMA, ontologyHeader: true },
    ]);
    ontologyStore.getOntologyForGraph.mockResolvedValue(null);
    ontologyStore.generateOntologyEntries.mockResolvedValue({
        error: null,
        data: [],
    });
    workspaceStore.getWorkspaces.mockResolvedValue([
        { label: WORKSPACE, readOnly: false },
    ]);
    workspaceStore.getNamespaces.mockResolvedValue([]);
    workspaceStore.getAvailableNamespaces.mockResolvedValue([]);
    workspaceStore.isReadOnly.mockResolvedValue(false);
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

test("open_schemaStatesAnOntologyHeader_validatesOnceAgainstCgmes30", async () => {
    await open();

    expect(validateSchema).toHaveBeenCalledTimes(1);
    expect(validateSchema).toHaveBeenCalledWith({
        path: {
            workspaceName: WORKSPACE,
            schemaName: SCHEMA,
            cgmesVersion: CGMESVersion.V3_0,
        },
    });
});

test("open_schemaHasNoOntologyHeader_validatesAgainstCgmes2415", async () => {
    graphStore.getGraphs.mockResolvedValue([
        { name: SCHEMA, ontologyHeader: false },
    ]);

    await open();

    expect(validateSchema).toHaveBeenCalledTimes(1);
    expect(validateSchema).toHaveBeenCalledWith({
        path: {
            workspaceName: WORKSPACE,
            schemaName: SCHEMA,
            cgmesVersion: CGMESVersion.V2_4_15,
        },
    });
});
