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
import {
    FileState,
    JobState,
    OutcomeKind,
} from "$lib/utils/importProgress.svelte.js";
import { workspaceState } from "$lib/workspaceState.svelte.js";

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
        vi.mocked(workspaceStore.getWorkspaces).mockReset();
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

    test("start_jobFailsWhileReadingTheRepository_returnsToFormWithError", async () => {
        vi.mocked(workspaceStore.startGitImport).mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        vi.mocked(graphStore.getImportStatus)
            .mockResolvedValueOnce({
                data: { state: JobState.READING_SOURCE, files: [] },
            })
            .mockResolvedValue({
                data: {
                    state: JobState.FAILED,
                    files: [],
                    errorMessage: 'The branch "release" does not exist.',
                },
            });
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        gitImport.name = "Profiles";
        gitImport.branch = "release";

        await gitImport.start();
        await vi.runAllTimersAsync();

        expect(gitImport.error).toBe('The branch "release" does not exist.');
        expect(gitImport.job.progress).toBeNull();
        expect(gitImport.branch).toBe("release");
    });

    test("dismiss_onlyConstraintsFilesImported_opensWorkspace", async () => {
        vi.mocked(workspaceStore.startGitImport).mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        vi.mocked(graphStore.getImportStatus).mockResolvedValue({
            data: {
                state: JobState.COMPLETED,
                files: [
                    {
                        state: FileState.IMPORTED,
                        constraintsFileName: "EQ-SHACL.ttl",
                    },
                ],
                outcome: {
                    kind: OutcomeKind.GRAPHS_IMPORTED,
                    constraintsFileNames: ["EQ-SHACL.ttl"],
                },
            },
        });
        const activate = vi
            .spyOn(workspaceState, "activate")
            .mockReturnValue(undefined);
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        gitImport.name = "CGMES-AP";
        await gitImport.start();
        await vi.runAllTimersAsync();

        await gitImport.dismiss();

        expect(workspaceStore.getWorkspaces).toHaveBeenCalledWith(true);
        expect(activate).toHaveBeenCalledWith("CGMES-AP");
    });

    test("dismiss_cancelledWhileRunning_doesNotOpenWorkspace", async () => {
        const importedFile = { state: FileState.IMPORTED, schemaName: "EQ" };
        vi.mocked(workspaceStore.startGitImport).mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        vi.mocked(graphStore.getImportStatus)
            .mockResolvedValueOnce({
                data: { state: JobState.RUNNING, files: [importedFile] },
            })
            .mockResolvedValue({
                data: { state: JobState.CANCELLED, files: [importedFile] },
            });
        const gitImport = new GitWorkspaceImport();
        gitImport.repositoryUrl = URL;
        await gitImport.start();

        await gitImport.dismiss();

        expect(graphStore.cancelImport).toHaveBeenCalledWith(
            "CGMES-AP",
            "job-1",
        );
        expect(workspaceStore.getWorkspaces).not.toHaveBeenCalled();
    });
});
