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

import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
import { editorState } from "$lib/sharedState.svelte.js";
import { graphStore } from "$lib/stores/graphStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { GitWorkspaceImport } from "$lib/utils/gitWorkspaceImport.svelte.js";
import {
    FileState,
    JobState,
    OutcomeKind,
} from "$lib/utils/importProgress.svelte.js";

import GitWorkspaceFields from "../../src/routes/GitWorkspaceFields.svelte";
import NewWorkspaceDialog, {
    Tab,
} from "../../src/routes/NewWorkspaceDialog.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";

const URL = "https://github.com/entsoe/CGMES-AP.git";

function folder(path, files = [], zipCount = 0) {
    return { path, files, zipCount };
}

function preview(...folders) {
    return { commitId: "0123456789", folders };
}

function doubleClick(button) {
    button.dispatchEvent(new MouseEvent("dblclick", { bubbles: true }));
    flushSync();
}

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
        getGitPreview: vi.fn(),
        releaseGitPreview: vi.fn(),
        startGitImport: vi.fn(),
        getWorkspaces: vi.fn(),
    },
}));
vi.mock("$lib/stores/versionControlStore.ts", () => ({
    versionControlStore: { invalidateWorkspace: vi.fn() },
}));

describe("GitWorkspaceImport", () => {
    let gitImport;
    let app;
    let target;

    beforeEach(() => {
        vi.useFakeTimers();
        vi.resetAllMocks();
        editorState.reset();
        gitImport = new GitWorkspaceImport();
    });

    function render(component = GitWorkspaceFields, props = { gitImport }) {
        target = document.body.appendChild(document.createElement("div"));
        app = mount(component, { target, props });
        flushSync();
    }

    function button(label) {
        return [...document.querySelectorAll("button")].find(
            candidate => candidate.textContent.trim() === label,
        );
    }

    async function startFromDialog() {
        workspaceStore.getGitBranches.mockResolvedValue({
            data: { branches: ["main"], defaultBranch: "main" },
        });
        workspaceStore.getGitPreview.mockResolvedValue({
            data: preview(folder("", ["Saved.rdfa"])),
        });
        render(NewWorkspaceDialog, { showDialog: true, initialTab: Tab.GIT });
        await vi.advanceTimersByTimeAsync(0);
        comboBoxDriver(() => document.body).type(URL);
        for (const label of ["Next", "Next", "Next", "Create Workspace"]) {
            button(label).click();
            await vi.advanceTimersByTimeAsync(0);
        }
    }

    afterEach(async () => {
        if (app) await unmount(app);
        target?.remove();
        app = target = null;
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

    test("next_confirmedBranch_showsDirectMatchesAndKeepsSourceReadOnly", async () => {
        gitImport.repositoryUrl = URL;
        gitImport.token = "sample";
        workspaceStore.getGitBranches.mockResolvedValueOnce({
            data: {
                branches: ["draft", "release/3.0"],
                defaultBranch: "release/3.0",
            },
        });
        workspaceStore.getGitPreview.mockResolvedValueOnce({
            data: preview(
                folder(""),
                folder("docs"),
                folder("profiles"),
                folder("profiles/EQ", ["one.ttl", "two.zip", "Grid.RDFA"], 1),
                folder("profiles/TP", ["other.zip"], 1),
            ),
        });
        render();
        const { type, options } = comboBoxDriver(() => target);
        const find = selector => target.querySelector(selector);
        const row = path => find(`button[title="${path}"]`);
        expect(target.querySelectorAll("input")).toHaveLength(2);
        await gitImport.next();
        flushSync();
        const branch = find('[role="combobox"]');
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
        expect(gitImport.preview).toBeNull();
        await gitImport.next();
        flushSync();
        expect(target.textContent).toContain("01234567");
        expect(gitImport.step).toBe("folder");
        expect(row("docs").getAttribute("aria-disabled")).toBe("true");
        expect(find('input[type="checkbox"]')).toBeNull();
        expect(target.textContent).not.toContain("Workspace name");
        expect(gitImport.canContinue).toBe(false);
        expect(target.querySelectorAll("input")).toHaveLength(1);
        const search = find('input[type="search"]');
        type("tp");
        expect(target.textContent).toContain("profiles");
        expect(target.textContent).toContain("TP");
        expect(target.textContent).not.toContain("EQ");
        expect(gitImport.canContinue).toBe(false);
        flushSync(() => row("profiles/TP").click());
        expect(search.value).toBe("profiles/TP");
        expect(gitImport.canContinue).toBe(true);
        type("");
        const eq = row("profiles/EQ");
        flushSync(() => eq.click());
        expect(gitImport.path).toBe("profiles/EQ");
        expect(gitImport.name).toBe("EQ");
        expect(gitImport.canContinue).toBe(true);
        expect(target.textContent).toContain("1 workspace · 1 RDFS · 1 ZIP");
        expect(target.textContent).not.toContain("one.ttl");
        doubleClick(eq);
        expect(target.textContent).toContain("one.ttl");
        expect(target.textContent).toContain("two.zip");
        const profiles = row("profiles");
        expect(profiles.getAttribute("aria-disabled")).toBe("true");
        profiles.click();
        doubleClick(profiles);
        expect(target.textContent).not.toContain("one.ttl");
        expect(gitImport.path).toBe("profiles/EQ");
        gitImport.existingNames = ["EQ"];
        expect(gitImport.canContinue).toBe(true);
        await gitImport.next();
        flushSync();
        expect(gitImport.step).toBe("name");
        expect(target.textContent).toContain("profiles/EQ");
        expect(target.textContent).toContain("Grid.RDFA");
        expect(target.textContent).toContain("Changes in those files");
        expect(gitImport.canContinue).toBe(false);
        gitImport.name = "Custom";
        expect(gitImport.canContinue).toBe(true);
        const revision = gitImport.preview;
        flushSync(() => find('[aria-label="Edit Folder"]').click());
        expect(gitImport.step).toBe("folder");
        expect(gitImport.preview).toBe(revision);
        const path = find('input[type="search"]');
        expect(path.value).toBe("profiles/EQ");
        type("/profiles/TP/");
        expect(target.textContent).not.toContain("other.zip");
        flushSync(() => find('[aria-label="Expand TP"]').click());
        expect(target.textContent).toContain("other.zip");
        expect(gitImport.canContinue).toBe(true);
        await gitImport.next();
        flushSync();
        expect(gitImport.path).toBe("profiles/TP");
        expect(target.textContent).not.toContain("Changes in those files");
        expect(gitImport.name).toBe("Custom");
        flushSync(() => find('[aria-label="Edit Branch"]').click());
        expect(gitImport.step).toBe("branch");
        expect(gitImport.preview).toBeNull();
        expect(gitImport.name).toBe("Custom");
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
        const pending = Promise.withResolvers();
        workspaceStore.startGitImport.mockReturnValueOnce(pending.promise);
        await startFromDialog();
        expect(document.querySelector('[role="dialog"] input')).toBeNull();

        pending.resolve({ error: new Error("The workspace exists.") });
        await vi.advanceTimersByTimeAsync(0);
        flushSync();

        expect(document.body.textContent).toContain("The workspace exists.");
        expect(document.activeElement.labels[0].textContent).toContain(
            "Workspace name",
        );
    });

    test("next_multipleWorkspaceFiles_blocksOnlyThatFolder", () => {
        gitImport.preview = preview(
            folder("", ["Grid.rdfa", "Old.RDFA", "EQ.rdf"]),
            folder("model", ["Model.rdfa"]),
        );
        render();
        expect(gitImport.canContinue).toBe(false);
        expect(target.textContent).toContain("multiple .rdfa files");

        flushSync(() => target.querySelector('[title="model"]').click());
        expect(gitImport.canContinue).toBe(true);
        expect(target.querySelector('[role="alert"]')).toBeNull();
    });

    test("folder_manyFiles_pagesFilesBeforeNestedFolders", () => {
        const files = Array.from({ length: 200 }, (_, i) => i + ".ttl");
        gitImport.preview = preview(
            folder("", files),
            folder("child", ["one.ttl"]),
        );
        render();
        expect(target.textContent).toContain("198.ttl");
        expect(target.textContent).not.toContain("199.ttl");
        expect(target.textContent).not.toContain("child");
        [...target.querySelectorAll("button")]
            .find(button => button.textContent.trim() === "Show more")
            .click();
        flushSync();
        expect(target.textContent).toContain("199.ttl");
        expect(target.textContent).toContain("child");
        expect(target.textContent).not.toContain("Show more");
    });

    test("folder_filterShowsMatchBeforeParentFiles_selectingRootClearsFilter", () => {
        gitImport.preview = preview(
            folder(
                "",
                Array.from({ length: 200 }, (_, i) => i + ".ttl"),
            ),
            folder("other"),
            folder("target", ["one.ttl"]),
        );
        render();
        comboBoxDriver(() => target).type("tar");
        expect(target.textContent).toContain("target");
        expect(target.textContent).not.toContain("other");
        expect(target.textContent).not.toContain("0.ttl");
        const root = target.querySelector('[title="Repository root"]');
        flushSync(() => root.click());
        expect(target.querySelector("input").value).toBe("");
        expect(target.textContent).toContain("0.ttl");
        doubleClick(root);
        expect(target.textContent).not.toContain("0.ttl");
        doubleClick(root);
        flushSync(() =>
            [...target.querySelectorAll("button")]
                .find(button => button.textContent.trim() === "Show more")
                .click(),
        );
        expect(target.textContent).toContain("other");
        comboBoxDriver(() => target).type("tar");
        doubleClick(root);
        flushSync(() => root.click());
        expect(target.textContent).not.toContain("0.ttl");
        expect(target.textContent).not.toContain("target");
    });

    test("folder_selectFilteredParent_showsItsFilesWhenExpanded", () => {
        gitImport.preview = preview(
            folder(""),
            folder("parent", ["parent.ttl"]),
            folder("parent/child", ["child.ttl"]),
        );
        render();
        comboBoxDriver(() => target).type("child");
        expect(target.textContent).not.toContain("parent.ttl");
        const parent = target.querySelector('[title="parent"]');
        flushSync(() => parent.click());
        expect(target.textContent).toContain("parent.ttl");
        doubleClick(parent);
        expect(target.textContent).not.toContain("parent.ttl");
        doubleClick(parent);
        expect(target.textContent).toContain("parent.ttl");
    });

    test("next_pathDiffersOnlyInCase_selectsTheOnlyMatchingFolder", async () => {
        gitImport.preview = preview(
            folder(""),
            folder("CGMES"),
            folder("CGMES/RDFS", ["one.ttl"]),
        );
        gitImport.path = "/cgmes/rdfs/";

        await gitImport.next();

        expect(gitImport.step).toBe("name");
        expect(gitImport.path).toBe("CGMES/RDFS");
    });

    test("folder_severalPathsDifferOnlyInCase_asksToSelectOne", () => {
        gitImport.preview = preview(
            folder(""),
            folder("RDFS", ["one.ttl"]),
            folder("Rdfs", ["two.ttl"]),
        );
        render();
        comboBoxDriver(() => target).type("rdfs");

        expect(gitImport.canContinue).toBe(false);
        expect(target.textContent).toContain("Select a folder from the list.");
    });

    test("edit_folderBeyondTheFirstPage_showsTheSelectedFolder", async () => {
        const folders = Array.from({ length: 300 }, (_, i) =>
            folder(`folder-${i}`, ["one.ttl"]),
        );
        gitImport.preview = preview(folder(""), ...folders);
        gitImport.path = "folder-299";
        await gitImport.next();
        render();

        flushSync(() => gitImport.edit("folder"));

        expect(target.querySelector('[title="folder-299"]')).not.toBeNull();
    });

    test("next_branchTooLargeForPreview_importsTheTypedFolderDirectly", async () => {
        gitImport.repositoryUrl = URL;
        gitImport.token = "sample";
        gitImport.branches = ["main"];
        gitImport.branch = "main";
        workspaceStore.getGitPreview.mockResolvedValueOnce({
            error: Object.assign(new Error("Too many paths."), {
                problem: "PREVIEW_TOO_LARGE",
            }),
        });
        await gitImport.next();
        render();
        comboBoxDriver(() => target).type("/CGMES/RDFS/");
        await gitImport.next();
        flushSync();
        expect(target.textContent).toContain("CGMES/RDFS");

        workspaceStore.startGitImport.mockResolvedValueOnce({
            data: { jobId: "job-1" },
        });
        graphStore.getImportStatus.mockResolvedValue({
            data: {
                state: JobState.FAILED,
                files: [],
                errorMessage: "The folder does not exist.",
            },
        });
        await gitImport.next();
        await vi.runAllTimersAsync();

        const [name, request] = workspaceStore.startGitImport.mock.lastCall;
        expect(name).toBe("RDFS");
        expect(request).toEqual({
            repositoryUrl: URL,
            branch: "refs/heads/main",
            path: "CGMES/RDFS",
            previewId: undefined,
            token: "sample",
        });
        expect(gitImport.step).toBe("folder");
        expect(gitImport.error).toBe("The folder does not exist.");
    });

    test("next_changedBranchWithoutPreviousPath_selectsOnlyCandidate", async () => {
        gitImport.branches = ["main", "next"];
        gitImport.branch = "next";
        gitImport.path = "old";
        workspaceStore.getGitPreview.mockResolvedValueOnce({
            data: preview(folder(""), folder("new", ["one.ttl"])),
        });
        await gitImport.next();
        expect(gitImport.path).toBe("new");
        expect(gitImport.canContinue).toBe(true);
    });

    test("reset_previewArrivesAfterClosing_doesNotRestoreFields", async () => {
        gitImport.repositoryUrl = URL;
        workspaceStore.getGitBranches.mockResolvedValueOnce({
            data: { branches: ["draft"] },
        });
        await gitImport.next();
        expect(gitImport.canContinue).toBe(false);
        gitImport.branch = "draft";
        const pending = Promise.withResolvers();
        workspaceStore.getGitPreview.mockReturnValueOnce(pending.promise);
        const next = gitImport.next();
        gitImport.reset();
        pending.resolve({ data: { folders: [] } });
        await next;
        expect(gitImport.step).toBe("repository");
        expect(gitImport.preview).toBeNull();
        expect(gitImport.canContinue).toBe(false);
    });

    test("next_folderWithLeadingSpace_importsTheSelectedPathAndRevision", async () => {
        gitImport.repositoryUrl = URL;
        gitImport.branch = "refs/heads/main";
        gitImport.branches = [gitImport.branch];
        workspaceStore.getGitPreview.mockResolvedValueOnce({
            data: preview(
                folder("EQ", ["one.ttl"]),
                folder(" EQ", ["two.ttl"]),
            ),
        });
        await gitImport.next();
        const [previewId, request] = workspaceStore.getGitPreview.mock.lastCall;
        expect(request.branch).toBe("refs/heads/refs/heads/main");
        gitImport.path = " EQ";
        expect(gitImport.selectedFolder.files).toEqual(["two.ttl"]);
        await gitImport.next();
        workspaceStore.startGitImport.mockResolvedValueOnce({
            error: new Error(),
        });
        await gitImport.next();
        expect(workspaceStore.startGitImport.mock.lastCall[1]).toMatchObject({
            previewId,
            branch: request.branch,
            path: " EQ",
        });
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

    test("dismiss_onlyConstraintsFilesImported_opensWorkspace", async () => {
        workspaceStore.startGitImport.mockResolvedValue({
            error: null,
            data: { jobId: "job-1" },
        });
        graphStore.getImportStatus.mockResolvedValue({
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
        gitImport.repositoryUrl = URL;
        gitImport.name = "CGMES-AP";
        await gitImport.start();
        await vi.runAllTimersAsync();

        await gitImport.dismiss();

        expect(workspaceStore.getWorkspaces).toHaveBeenCalledWith(true);
        expect(editorState.selectedWorkspace.getValue()).toBe("CGMES-AP");
    });

    test("start_invalidWorkspace_keepsArchiveProblemsVisible", async () => {
        const problems = ["manifest.json is missing."];
        graphStore.getImportStatus.mockResolvedValue({
            data: { state: JobState.FAILED, problems },
        });
        await gitImport.job.start("Saved", async () => ({
            data: { jobId: "job" },
        }));
        await vi.runAllTimersAsync();

        expect(gitImport.job.progress.problems).toEqual(problems);
    });

    test("close_pendingStart_waitsForResult", async ({ onTestFinished }) => {
        const pending = Promise.withResolvers();
        workspaceStore.startGitImport.mockReturnValueOnce(pending.promise);
        const outcome = {
            kind: OutcomeKind.WORKSPACE_IMPORTED,
            schemaNames: [],
        };
        graphStore.getImportStatus
            .mockResolvedValueOnce({
                data: { state: JobState.CHECKING_SCHEMAS },
            })
            .mockResolvedValue({
                data: { state: JobState.COMPLETED, outcome },
            });

        await startFromDialog();

        const open = vi.fn();
        const keys = ["ctrl", "i"];
        const options = { closeDialogs: true };
        onTestFinished(shortcutStore.register("import", keys, open, options));
        const ctrlI = { key: "i", code: "KeyI", ctrlKey: true };
        flushSync(() =>
            shortcutStore.handleEvent(new KeyboardEvent("keydown", ctrlI)),
        );
        expect(open).not.toHaveBeenCalled();
        expect(button("Cancel").disabled).toBe(true);
        pending.resolve({ data: { jobId: "job" } });
        await vi.waitFor(() =>
            expect(document.body.textContent).toContain("Checking RDFS files"),
        );
        expect(document.body.textContent).not.toContain("100%");
        expect(button("Cancel")).toBeUndefined();
        flushSync(() => button("").click());
        expect(graphStore.cancelImport).toHaveBeenCalledTimes(1);
        await vi.runAllTimersAsync();
        button("Close").click();
        await vi.advanceTimersByTimeAsync(0);

        expect(editorState.selectedWorkspace.getValue()).toBe("CGMES-AP");
        expect(editorState.selectedGraph.getValue()).toBeNull();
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

    test("next_reloadedBranch_importsEnteredFolderAndReleasesOnlyUnusedPreview", async () => {
        gitImport.repositoryUrl = URL;
        gitImport.branches = ["main"];
        gitImport.branch = "main";
        workspaceStore.getGitPreview.mockResolvedValue({
            data: preview(
                folder("", ["root.ttl"]),
                folder("parent", ["parent.ttl"]),
            ),
        });
        workspaceStore.startGitImport.mockResolvedValue({
            data: { jobId: "job-1" },
        });
        const file = { state: FileState.IMPORTED, schemaName: "parent" };
        graphStore.getImportStatus.mockResolvedValue({
            data: { state: JobState.COMPLETED, files: [file] },
        });

        await gitImport.next();
        const firstId = workspaceStore.getGitPreview.mock.lastCall[0];
        gitImport.path = "/parent/";
        gitImport.edit("branch");
        await gitImport.next();
        expect(gitImport.selectedFolder.files).toEqual(["parent.ttl"]);

        await gitImport.next();
        await gitImport.start();
        await vi.runAllTimersAsync();
        expect(gitImport.job.progress.jobState).toBe(JobState.COMPLETED);
        const dismissed = gitImport.dismiss();
        gitImport.reset();
        await dismissed;
        expect(
            workspaceStore.releaseGitPreview,
        ).toHaveBeenCalledExactlyOnceWith(firstId);
    });
});
