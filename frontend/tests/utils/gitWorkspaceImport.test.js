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

import { describe, expect, test, vi } from "vitest";

import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { GitWorkspaceImport } from "$lib/utils/gitWorkspaceImport.svelte.js";

vi.mock("$lib/stores/graphStore.ts", () => ({ graphStore: {} }));
vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: { startGitImport: vi.fn() },
}));
vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: {},
}));

describe("GitWorkspaceImport", () => {
    test("start_backendRefuses_keepsFormWithError", async () => {
        vi.mocked(workspaceStore.startGitImport).mockResolvedValue({
            error: new Error(
                "The repository could not be read. Check URL, branch and path.",
            ),
        });
        const gitImport = new GitWorkspaceImport();
        gitImport.name = "Profiles";
        gitImport.repositoryUrl = "https://github.com/entsoe/CGMES-AP.git";
        gitImport.branch = "release";

        await gitImport.start();

        expect(gitImport.error).toBe(
            "The repository could not be read. Check URL, branch and path.",
        );
        expect(gitImport.job.progress).toBeNull();
    });
});
