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

import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { graphStore } from "$lib/stores/graphStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { GitWorkspaceImport } from "$lib/utils/gitWorkspaceImport.svelte.js";
import { JobState } from "$lib/utils/importProgress.svelte.js";

const URL = "https://github.com/entsoe/CGMES-AP.git";

vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: {
        getImportStatus: vi.fn(),
        cancelImport: vi.fn(),
        resolvePrefixConflicts: vi.fn(),
    },
}));
vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        startGitImport: vi.fn(),
        discard: vi.fn(),
        getWorkspaces: vi.fn(),
    },
}));
vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: { invalidateWorkspace: vi.fn() },
}));

describe("GitWorkspaceImport", () => {
    beforeEach(() => {
        vi.useFakeTimers();
        vi.mocked(graphStore.getImportStatus).mockReset();
        vi.mocked(graphStore.cancelImport).mockReset();
        vi.mocked(workspaceStore.startGitImport).mockReset();
        vi.mocked(workspaceStore.discard).mockReset();
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    test("sendsTokenUnencrypted_tokenWithHttpUrl_returnsTrue", () => {
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = "http://git.example.com/profiles.git";
        gitImport.token = "secret";

        expect(gitImport.sendsTokenUnencrypted).toBe(true);
    });

    test("start_backendRefuses_keepsFormWithError", async () => {
        vi.mocked(workspaceStore.startGitImport).mockResolvedValue({
            error: new Error('The branch "release" does not exist.'),
        });
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        gitImport.name = "Profiles";
        gitImport.branch = "release";

        await gitImport.start();

        expect(gitImport.error).toBe('The branch "release" does not exist.');
        expect(gitImport.job.progress).toBeNull();
    });

    test("dismiss_cancelledImport_discardsWorkspaceOnceJobHasStopped", async () => {
        vi.mocked(workspaceStore.startGitImport).mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        vi.mocked(graphStore.getImportStatus)
            .mockResolvedValueOnce({
                data: { state: JobState.RUNNING, files: [] },
            })
            .mockResolvedValueOnce({
                data: { state: JobState.RUNNING, files: [] },
            })
            .mockResolvedValue({
                data: { state: JobState.CANCELLED, files: [] },
            });
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        gitImport.name = "CGMES-AP";
        await gitImport.start();

        gitImport.cancel();
        const dismissed = gitImport.dismiss();
        await vi.runAllTimersAsync();
        await dismissed;

        expect(workspaceStore.discard).toHaveBeenCalledWith("CGMES-AP");
        expect(graphStore.getImportStatus).toHaveBeenLastCalledWith(
            "CGMES-AP",
            "job-1",
        );
    });
});
