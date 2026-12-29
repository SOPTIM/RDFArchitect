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
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { graphStore } from "$lib/stores/graphStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { GitWorkspaceImport } from "$lib/utils/gitWorkspaceImport.svelte.js";
import { FileState, JobState } from "$lib/utils/importProgress.svelte.js";

import GitWorkspaceFields from "../../src/routes/GitWorkspaceFields.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";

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
        getGitBranches: vi.fn(),
        startGitImport: vi.fn(),
        getWorkspaces: vi.fn(),
    },
}));
vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: { invalidateWorkspace: vi.fn() },
}));

describe("GitWorkspaceImport", () => {
    let gitImport;

    beforeEach(() => {
        vi.useFakeTimers();
        vi.resetAllMocks();
        gitImport = new GitWorkspaceImport();
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    test("repositoryUrl_enteredAndCleared_keepsTokenUntilReset", () => {
        gitImport.token = "sample";
        gitImport.repositoryUrl = URL;
        expect(gitImport.token).toBe("sample");

        gitImport.repositoryUrl = "";
        expect(gitImport.token).toBe("sample");

        gitImport.reset();
        expect(gitImport.token).toBe("");
    });

    test("next_confirmedSteps_keepSourceReadOnlyAndPreserveEdits", async () => {
        gitImport.repositoryUrl = URL;
        gitImport.token = "sample";
        workspaceStore.getGitBranches.mockResolvedValueOnce({
            data: {
                branches: ["draft", "release/3.0"],
                defaultBranch: "release/3.0",
            },
        });
        const target = document.createElement("div");
        document.body.appendChild(target);
        const app = mount(GitWorkspaceFields, { target, props: { gitImport } });
        try {
            flushSync();
            expect(target.querySelectorAll("input")).toHaveLength(2);
            await gitImport.next();
            flushSync();
            const { type, options } = comboBoxDriver(() => target);
            const branch = target.querySelector('[role="combobox"]');
            expect(branch.value).toBe("release/3.0");
            expect(branch.selectionStart).toBe(0);
            expect(branch.selectionEnd).toBe(branch.value.length);
            type("missing");
            flushSync(() => branch.click());
            expect(options()).toHaveLength(2);
            type("DRAFT");
            expect(gitImport.canContinue).toBe(false);
            flushSync(() => options()[0].click());
            expect(gitImport.branch).toBe("draft");
            expect(gitImport.canContinue).toBe(true);
            expect(target.textContent).toContain(URL);
            expect(target.innerHTML).not.toContain("sample");
            await gitImport.next();
            flushSync();
            expect(gitImport.step).toBe("folder");
            expect(target.textContent).not.toContain("Workspace name");
            gitImport.path = "/profiles/EQ/";
            gitImport.existingNames = ["EQ"];
            expect(gitImport.canContinue).toBe(true);
            await gitImport.next();
            flushSync();
            expect(gitImport.step).toBe("name");
            expect(target.textContent).toContain("profiles/EQ");
            expect(gitImport.canContinue).toBe(false);
            gitImport.name = "Custom";
            expect(gitImport.canContinue).toBe(true);
            target.querySelector('[aria-label="Edit Folder"]').click();
            flushSync();
            expect(gitImport.step).toBe("folder");
            expect(gitImport.path).toBe("/profiles/EQ/");
            gitImport.path = "/ TP/";
            expect(gitImport.canContinue).toBe(true);
            await gitImport.next();
            flushSync();
            expect(gitImport.path).toBe("/ TP/");
            expect(gitImport.name).toBe("Custom");
            target.querySelector('[aria-label="Edit Branch"]').click();
            flushSync();
            expect(gitImport.step).toBe("branch");
            expect(gitImport.name).toBe("Custom");
        } finally {
            await unmount(app);
            target.remove();
        }
    });

    test("next_repositoryUrlChanged_clearsBranchAndPathOnlyForAnotherRepository", async () => {
        workspaceStore.getGitBranches.mockResolvedValue({
            data: { branches: ["main", "release"], defaultBranch: "main" },
        });
        gitImport.repositoryUrl = URL;
        await gitImport.next();
        gitImport.branch = "release";
        gitImport.path = "CGMES/RDFS";

        gitImport.edit("repository");
        gitImport.repositoryUrl = `${URL}x`;
        gitImport.repositoryUrl = URL;
        await gitImport.next();
        expect(gitImport.branch).toBe("release");
        expect(gitImport.path).toBe("CGMES/RDFS");

        gitImport.edit("repository");
        gitImport.repositoryUrl = "https://github.com/entsoe/NC-AP.git";
        await gitImport.next();
        expect(gitImport.branch).toBe("main");
        expect(gitImport.path).toBe("");
    });

    test("start_backendRefuses_focusesTheNameAgain", async () => {
        workspaceStore.startGitImport.mockResolvedValue({
            error: new Error("The workspace exists."),
        });
        gitImport.repositoryUrl = URL;
        gitImport.step = "name";
        const target = document.createElement("div");
        document.body.appendChild(target);
        const app = mount(GitWorkspaceFields, { target, props: { gitImport } });
        try {
            flushSync();
            const started = gitImport.start();
            flushSync();
            const input = target.querySelector("input");
            expect(input.disabled).toBe(true);
            // jsdom keeps the focus on a disabled field, browsers do not.
            input.blur();
            await started;
            flushSync();

            expect(document.activeElement).toBe(input);
        } finally {
            await unmount(app);
            target.remove();
        }
    });

    test("reset_branchesArriveAfterClosing_doesNotRestoreFields", async () => {
        gitImport.repositoryUrl = URL;
        const pending = Promise.withResolvers();
        workspaceStore.getGitBranches.mockReturnValueOnce(pending.promise);
        const next = gitImport.next();
        gitImport.reset();
        pending.resolve({ data: { branches: ["draft"] } });
        await next;
        expect(gitImport.step).toBe("repository");
        expect(gitImport.branches).toEqual([]);
        expect(gitImport.canContinue).toBe(false);
    });

    test("start_branchNamedLikeAFullRef_keepsTheEntireName", async () => {
        gitImport.repositoryUrl = URL;
        gitImport.branch = "refs/heads/main";
        workspaceStore.startGitImport.mockResolvedValueOnce({
            error: new Error(),
        });
        await gitImport.start();
        expect(workspaceStore.startGitImport.mock.calls[0][1].branch).toBe(
            "refs/heads/refs/heads/main",
        );
    });

    test("next_defaultBranchWithUnicodeSpace_preservesExactRef", async () => {
        gitImport.repositoryUrl = URL;
        const branch = "main\u00a0";
        workspaceStore.getGitBranches.mockResolvedValueOnce({
            data: { branches: ["main", branch], defaultBranch: branch },
        });
        await gitImport.next();
        expect(gitImport.canContinue).toBe(true);
        expect(gitImport.branchRef).toBe("refs/heads/" + branch);
    });

    test("name_notEdited_followsPath", () => {
        gitImport.repositoryUrl = URL;
        gitImport.path = "CGMES/RDFS";

        expect(gitImport.name).toBe("RDFS");
    });

    test("name_edited_staysAsTyped", () => {
        gitImport.repositoryUrl = URL;
        gitImport.name = "Profiles";
        gitImport.path = "CGMES/RDFS";

        expect(gitImport.name).toBe("Profiles");
    });

    test("start_backendRefuses_keepsFormWithError", async () => {
        workspaceStore.startGitImport.mockResolvedValue({
            error: new Error('The branch "release" does not exist.'),
        });
        gitImport.repositoryUrl = URL;
        gitImport.branch = "release";

        await gitImport.start();

        expect(gitImport.error).toBe('The branch "release" does not exist.');
        expect(gitImport.job.progress).toBeNull();
    });

    test("start_jobFailsWhileReadingTheRepository_returnsToFormWithError", async () => {
        workspaceStore.startGitImport.mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        graphStore.getImportStatus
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
        gitImport.repositoryUrl = URL;
        gitImport.name = "Profiles";
        gitImport.branch = "release";

        await gitImport.start();
        await vi.runAllTimersAsync();

        expect(gitImport.error).toBe('The branch "release" does not exist.');
        expect(gitImport.job.progress).toBeNull();
        expect(gitImport.branch).toBe("release");
    });

    test("dismiss_cancelledWhileRunning_doesNotOpenWorkspace", async () => {
        const importedFile = { state: FileState.IMPORTED, schemaName: "EQ" };
        workspaceStore.startGitImport.mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        graphStore.getImportStatus
            .mockResolvedValueOnce({
                data: { state: JobState.RUNNING, files: [importedFile] },
            })
            .mockResolvedValue({
                data: { state: JobState.CANCELLED, files: [importedFile] },
            });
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
