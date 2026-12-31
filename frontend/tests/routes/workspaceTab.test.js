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
import { afterEach, expect, test, vi } from "vitest";

import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import WorkspaceTab from "../../src/routes/mainpage/workspaceTabs/WorkspaceTab.svelte";

const api = vi.hoisted(() => ({
    listDatasets: vi.fn(),
    exportWorkspaceToGit: vi.fn(),
}));

const git = {
    repositoryUrl: "https://example.com/grid.git",
    branch: "main",
    path: "",
    commitId: "0123456789",
};

let app;
vi.mock("$lib/api/generated", async importOriginal => ({
    ...(await importOriginal()),
    ...api,
}));
afterEach(() => unmount(app));

test("gitLink_workspaceExportedToGit_isShownWithoutReload", async () => {
    api.listDatasets.mockResolvedValueOnce({ data: [{ name: "Grid" }] });
    api.listDatasets.mockResolvedValue({ data: [{ name: "Grid", git }] });
    api.exportWorkspaceToGit.mockResolvedValue({ data: { git } });
    await workspaceStore.getWorkspaces();
    app = mount(WorkspaceTab, {
        target: document.body,
        props: { name: "Grid", onActivate: () => {} },
    });
    flushSync();
    expect(document.body.innerHTML).not.toContain("linked to Git");

    await workspaceStore.exportToGit("Grid", {});
    flushSync();

    expect(document.body.innerHTML).toContain("linked to Git");
});
