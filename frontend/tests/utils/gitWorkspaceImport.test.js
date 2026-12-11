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
import {
    GitWorkspaceImport,
    suggestedWorkspaceName,
} from "$lib/utils/gitWorkspaceImport.svelte.js";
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

describe("suggestedWorkspaceName", () => {
    test("suggestedWorkspaceName_pathGiven_returnsLastFolder", () => {
        expect(suggestedWorkspaceName(URL, "CGMES/RDFS/")).toBe("RDFS");
    });

    test("suggestedWorkspaceName_folderWithDot_keepsTheDot", () => {
        expect(suggestedWorkspaceName(URL, "releases/v3.0")).toBe("v3.0");
    });

    test("suggestedWorkspaceName_emptyPath_returnsRepositoryName", () => {
        expect(suggestedWorkspaceName(URL, "")).toBe("CGMES-AP");
    });

    test("suggestedWorkspaceName_invalidUrl_returnsEmptyName", () => {
        expect(suggestedWorkspaceName("not a url", "")).toBe("");
    });
});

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

    test("name_notEdited_followsPath", () => {
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        gitImport.path = "CGMES/RDFS";

        expect(gitImport.name).toBe("RDFS");
    });

    test("name_edited_staysAsTyped", () => {
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        gitImport.name = "Profiles";
        gitImport.path = "CGMES/RDFS";

        expect(gitImport.name).toBe("Profiles");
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
