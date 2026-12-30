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

import { mount, unmount } from "svelte";
import { afterEach, describe, expect, test, vi } from "vitest";

import {
    deleteDataset,
    deleteGraph,
    getCrossProfileDiagram,
    listDatasets,
    listGraphs,
} from "$lib/api/generated/index.ts";
import { editorState } from "$lib/sharedState.svelte.js";
import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";

import GraphDeleteDialog from "../../src/routes/GraphDeleteDialog.svelte";
import WorkspaceDeleteDialog from "../../src/routes/WorkspaceDeleteDialog.svelte";

const WORKSPACE = "cgmes";
const BEFORE = { classes: [{ uuid: "deleted" }] };
const AFTER = { classes: [] };

let mounted = null;

function button(label) {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === label,
    );
}

async function cacheMergedDiagram() {
    getCrossProfileDiagram
        .mockResolvedValueOnce({ data: BEFORE })
        .mockResolvedValueOnce({ data: AFTER });
    listGraphs.mockResolvedValue({ data: [] });
    listDatasets.mockResolvedValue({ data: [] });
    expect(await crossProfileStore.getDiagram(WORKSPACE)).toEqual(BEFORE);
}

async function confirm(dialog, label, props = {}) {
    mounted = mount(dialog, {
        target: document.body,
        props: { showDialog: true, ...props },
    });
    await vi.waitFor(() => expect(button(label)?.disabled).toBe(false));
    button(label).click();
    await vi.waitFor(() => expect(button(label)).toBeUndefined());
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/api/generated/index.ts", () => ({
    deleteDataset: vi.fn(),
    deleteGraph: vi.fn(),
    getCrossProfileDiagram: vi.fn(),
    listDatasets: vi.fn(),
    listGraphs: vi.fn(),
}));

describe("merged diagram after a deletion", () => {
    afterEach(async () => {
        if (mounted) await unmount(mounted);
        mounted = null;
        editorState.reset();
        crossProfileStore.invalidateWorkspace(WORKSPACE);
        vi.resetAllMocks();
    });

    test("deleteGraph_mergedDiagramCached_nextReadIsFresh", async () => {
        await cacheMergedDiagram();
        editorState.selectGraph(WORKSPACE, "Topology");
        deleteGraph.mockResolvedValue({ error: undefined });

        await confirm(GraphDeleteDialog, "Delete Schema");

        expect(await crossProfileStore.getDiagram(WORKSPACE)).toEqual(AFTER);
    });

    test("deleteWorkspace_mergedDiagramCached_nextReadIsFresh", async () => {
        await cacheMergedDiagram();
        deleteDataset.mockResolvedValue({ error: undefined });

        await confirm(WorkspaceDeleteDialog, "Delete Workspace", {
            workspaceName: WORKSPACE,
        });

        expect(await crossProfileStore.getDiagram(WORKSPACE)).toEqual(AFTER);
    });
});
