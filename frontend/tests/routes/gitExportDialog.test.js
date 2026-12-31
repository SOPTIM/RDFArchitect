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

import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import GitExportDialog from "../../src/routes/GitExportDialog.svelte";

const URL = "https://github.com/entsoe/CGMES-AP.git";
const LINK = {
    repositoryUrl: URL,
    branch: "main",
    path: "CGMES",
    commitId: "0123456789",
    workspaceFileName: "Model.rdfa",
};

const folders = [
    { path: "", files: [], zipCount: 0 },
    { path: "CGMES", files: ["Equipment.rdf", "Model.rdfa"], zipCount: 0 },
    { path: "docs", files: [], zipCount: 0 },
];

let app;

async function render(link) {
    workspaceStore.getGitLink.mockResolvedValue(link);
    app = mount(GitExportDialog, {
        target: document.body,
        props: { showDialog: true, workspaceName: "Grid" },
    });
    await vi.waitFor(() => {
        flushSync();
        expect(field("Repository URL").value).toBe(link?.repositoryUrl ?? "");
    });
}

function field(label) {
    return [...document.querySelectorAll("label")].find(
        candidate => candidate.textContent.trim() === label,
    )?.control;
}

function button(label) {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === label,
    );
}

function browse(label) {
    flushSync(() =>
        document.querySelector(`[aria-label="Browse... (${label})"]`).click(),
    );
}

function type(label, value) {
    const input = field(label);
    input.value = value;
    flushSync(() => input.dispatchEvent(new Event("input", { bubbles: true })));
}

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        getGitLink: vi.fn(),
        exportToGit: vi.fn(),
        getGitBranches: vi.fn(),
        getGitPreview: vi.fn(),
        releaseGitPreview: vi.fn(),
    },
}));

beforeEach(() => vi.resetAllMocks());
afterEach(() => unmount(app));

test("onOpen_workspaceWithoutGitLink_needsARepository", async () => {
    await render(null);
    expect(button("Commit and Push").disabled).toBe(true);

    type("Repository URL", URL);

    expect(button("Commit and Push").disabled).toBe(false);
});

test("exportToGit_linkedWorkspace_sendsThePrefilledTargetAndReportsTheCommit", async () => {
    const success = vi.spyOn(toastStore, "success");
    workspaceStore.exportToGit.mockResolvedValue({
        data: {
            git: { ...LINK, commitId: "abcdef0123" },
            schemaFiles: [],
            notices: [],
        },
    });
    await render(LINK);
    type("Token", "sample");
    type("Author name", "Jane Doe");
    expect(button("Commit and Push").disabled).toBe(true);
    type("Author email", "jane@example.com");

    button("Commit and Push").click();
    await vi.waitFor(() => expect(success).toHaveBeenCalled());

    expect(workspaceStore.exportToGit).toHaveBeenCalledWith("Grid", {
        repositoryUrl: URL,
        token: "sample",
        branch: "refs/heads/main",
        path: "CGMES",
        fileName: "Model.rdfa",
        message: "",
        authorName: "Jane Doe",
        authorEmail: "jane@example.com",
    });
    expect(success.mock.lastCall[1]).toContain("abcdef0");
    await vi.waitFor(() =>
        expect(document.querySelector("[role='dialog']")).toBeNull(),
    );
});

test("exportToGit_unchangedFiles_showsTheNoticesUntilClosed", async () => {
    workspaceStore.exportToGit.mockResolvedValue({
        data: {
            git: LINK,
            schemaFiles: ["Equipment.rdf"],
            notices: ["ZIP archives are not updated."],
        },
    });
    await render(LINK);

    button("Commit and Push").click();
    await vi.waitFor(() => expect(button("Close")).toBeDefined());

    const dialog = document.querySelector("[role='dialog']");
    expect(dialog.textContent).toContain("Equipment.rdf");
    expect(dialog.textContent).toContain("ZIP archives are not updated.");
    button("Close").click();
    await vi.waitFor(() =>
        expect(document.querySelector("[role='dialog']")).toBeNull(),
    );
});

test("onOpen_linkArrivesAfterInput_keepsTheInput", async () => {
    const pending = Promise.withResolvers();
    workspaceStore.getGitLink.mockReturnValue(pending.promise);
    app = mount(GitExportDialog, {
        target: document.body,
        props: { showDialog: true, workspaceName: "Grid" },
    });
    await vi.waitFor(() => expect(field("Branch")).toBeDefined());
    type("Branch", "draft");

    pending.resolve(LINK);
    await pending.promise;
    flushSync();

    expect(field("Branch").value).toBe("draft");
    expect(field("Repository URL").value).toBe("");
});

test("exportToGit_filesChangedByOthers_replacesThemOnlyAfterConfirmation", async () => {
    workspaceStore.exportToGit.mockResolvedValue({
        error: Object.assign(new Error("Equipment.ttl was changed."), {
            problem: "CONFIRMATION_REQUIRED",
            divergedFiles: ["Equipment.ttl", "Topology.rdf"],
            reformattedFiles: [],
            licenseTextFound: false,
        }),
    });
    await render(LINK);

    button("Commit and Push").click();
    await vi.waitFor(() => expect(button("Replace and Push")).toBeDefined());
    const listed = document.querySelectorAll("[role='alertdialog'] li");
    expect([...listed].map(item => item.textContent)).toEqual([
        "Equipment.ttl",
        "Topology.rdf",
    ]);
    button("Cancel").click();
    await vi.waitFor(() => expect(button("Replace and Push")).toBeUndefined());
    expect(workspaceStore.exportToGit).toHaveBeenCalledTimes(1);

    button("Commit and Push").click();
    await vi.waitFor(() => expect(button("Replace and Push")).toBeDefined());
    button("Replace and Push").click();
    await vi.waitFor(() =>
        expect(workspaceStore.exportToGit).toHaveBeenCalledTimes(3),
    );

    const consents = workspaceStore.exportToGit.mock.calls.map(
        ([, request]) => request.replaceDivergedFiles,
    );
    expect(consents).toEqual([undefined, undefined, true]);
});

test("exportToGit_filesWithOtherFormat_reformatsAfterConfirmation", async () => {
    workspaceStore.exportToGit.mockResolvedValueOnce({
        error: Object.assign(new Error("Confirm."), {
            problem: "CONFIRMATION_REQUIRED",
            divergedFiles: [],
            reformattedFiles: ["Equipment.rdf", "Topology.rdf"],
            licenseTextFound: true,
        }),
    });
    workspaceStore.exportToGit.mockResolvedValueOnce({
        error: new Error("Stop."),
    });
    await render(LINK);
    button("Commit and Push").click();
    await vi.waitFor(() => expect(button("Reformat and Push")).toBeDefined());
    expect(field("Keep license text").checked).toBe(true);
    const listed = document.querySelectorAll("[role='alertdialog'] li");
    expect([...listed].map(item => item.textContent)).toEqual([
        "Equipment.rdf",
        "Topology.rdf",
    ]);

    flushSync(() => field("Keep license text").click());
    button("Reformat and Push").click();
    await vi.waitFor(() =>
        expect(workspaceStore.exportToGit).toHaveBeenCalledTimes(2),
    );

    expect(workspaceStore.exportToGit.mock.lastCall[1]).toMatchObject({
        replaceDivergedFiles: false,
        reformatFiles: true,
        keepLicenseText: false,
    });
});

test("onClose_openConfirmation_closesItToo", async () => {
    workspaceStore.exportToGit.mockResolvedValue({
        error: Object.assign(new Error("Changed."), {
            problem: "CONFIRMATION_REQUIRED",
            divergedFiles: ["Equipment.ttl"],
            reformattedFiles: [],
            licenseTextFound: false,
        }),
    });
    await render(LINK);
    button("Commit and Push").click();
    await vi.waitFor(() => expect(button("Replace and Push")).toBeDefined());

    flushSync(() => button("").click());

    await vi.waitFor(() => expect(button("Replace and Push")).toBeUndefined());
    expect(document.querySelector("[role='dialog']")).toBeNull();
});

test("exportToGit_refused_staysOpenWithErrorAndCannotCloseWhileRunning", async () => {
    const pending = Promise.withResolvers();
    workspaceStore.exportToGit.mockReturnValue(pending.promise);
    await render(LINK);

    flushSync(() => button("Commit and Push").click());
    expect(field("Branch").disabled).toBe(true);
    flushSync(() => button("").click());
    expect(document.querySelector("[role='dialog']")).not.toBeNull();

    const focus = vi.spyOn(field("Token"), "focus");
    pending.resolve({ error: new Error("The branch has new commits.") });
    await vi.waitFor(() =>
        expect(document.querySelector("[role='alert']")?.textContent).toBe(
            "The branch has new commits.",
        ),
    );
    await vi.waitFor(() =>
        expect(focus).toHaveBeenCalledWith({ preventScroll: true }),
    );
    expect(field("Folder").value).toBe("CGMES");
});

test("browseFolders_noBranch_usesTheDefaultBranchAndOffersEveryFolder", async () => {
    workspaceStore.getGitPreview.mockResolvedValue({ data: { folders } });
    await render(null);
    type("Repository URL", URL);
    type("Token", "sample");

    browse("Folder");
    await vi.waitFor(() => expect(button("docs")).toBeDefined());

    expect(field("Branch").value).toBe("");
    const [previewId, request] = workspaceStore.getGitPreview.mock.lastCall;
    expect(request).toEqual({
        repositoryUrl: URL,
        token: "sample",
        branch: "",
    });
    expect(workspaceStore.releaseGitPreview).toHaveBeenCalledWith(previewId);
    flushSync(() => button("docs").click());
    expect(field("Folder").value).toBe("docs");
});

test("browseFolders_typedPath_marksANewFolderAndEnterDoesNotExport", async () => {
    workspaceStore.getGitPreview.mockResolvedValue({ data: { folders } });
    await render(LINK);
    browse("Folder");
    await vi.waitFor(() => expect(button("docs")).toBeDefined());
    expect(document.body.textContent).not.toContain("New folder.");

    type("Folder", "CGMS");
    field("Folder").dispatchEvent(
        new KeyboardEvent("keydown", { key: "Enter", bubbles: true }),
    );
    flushSync();

    expect(document.body.textContent).toContain("New folder.");
    expect(workspaceStore.exportToGit).not.toHaveBeenCalled();
});

test("browseFolders_pathDiffersOnlyInCase_isNotMarkedAsNew", async () => {
    workspaceStore.getGitPreview.mockResolvedValue({ data: { folders } });
    await render(LINK);
    browse("Folder");
    await vi.waitFor(() => expect(button("docs")).toBeDefined());

    type("Folder", "cgmes");

    expect(document.body.textContent).toMatch(
        /Differs from the folder "CGMES" only in\s+upper and lower case\./,
    );
    expect(document.body.textContent).not.toContain("New folder.");
});

test("browseFolders_branchChangesAfterwards_dropsTheFolders", async () => {
    workspaceStore.getGitPreview.mockResolvedValue({ data: { folders } });
    await render(LINK);
    browse("Folder");
    await vi.waitFor(() => expect(button("docs")).toBeDefined());

    type("Branch", "other");

    expect(button("docs")).toBeUndefined();
    expect(field("Folder").value).toBe("CGMES");
});

test("browseBranches_enterInTheOpenList_doesNotExport", async () => {
    workspaceStore.getGitBranches.mockResolvedValue({
        data: { branches: ["dev", "main"], defaultBranch: "main" },
    });
    await render({ ...LINK, branch: "" });
    browse("Branch");
    await vi.waitFor(() =>
        expect(field("Branch").placeholder).toBe("Default branch (main)"),
    );

    field("Branch").dispatchEvent(
        new KeyboardEvent("keydown", { key: "Enter", bubbles: true }),
    );
    flushSync();

    expect(workspaceStore.exportToGit).not.toHaveBeenCalled();
});

test("browseBranches_refused_showsTheReasonAndKeepsTheInput", async () => {
    workspaceStore.getGitBranches.mockResolvedValue({
        error: new Error("The repository cannot be read."),
    });
    await render(LINK);

    browse("Branch");

    await vi.waitFor(() =>
        expect(
            document.querySelector("[role='alert']")?.textContent.trim(),
        ).toBe("The repository cannot be read."),
    );
    expect(field("Branch").value).toBe("main");

    type("Repository URL", "https://github.com/entsoe/other.git");
    expect(document.querySelector("[role='alert']")).toBeNull();
});

test("browseBranches_repositoryWithoutBranches_showsTheReason", async () => {
    workspaceStore.getGitBranches.mockResolvedValue({
        data: { branches: [], defaultBranch: null },
    });
    await render(LINK);

    browse("Branch");

    await vi.waitFor(() =>
        expect(
            document.querySelector("[role='alert']")?.textContent.trim(),
        ).toBe("This repository has no branches."),
    );
});

test("browseBranches_urlChangedWhileLoading_doesNotShowTheOldDefaultBranch", async () => {
    const pending = Promise.withResolvers();
    workspaceStore.getGitBranches.mockReturnValue(pending.promise);
    await render(null);
    type("Repository URL", URL);
    browse("Branch");
    type("Repository URL", "https://github.com/entsoe/other.git");

    pending.resolve({ data: { branches: ["old"], defaultBranch: "old" } });
    await pending.promise;
    await vi.waitFor(() => {
        flushSync();
        expect(
            document.querySelector('[aria-label="Browse... (Branch)"]')
                .disabled,
        ).toBe(false);
    });

    expect(field("Branch").placeholder).toBe("Default branch");
});

test.each(["Branch", "Folder"])(
    "browse_typingInAnotherFieldMeanwhile_keepsTheFocus (%s)",
    async list => {
        const pending = Promise.withResolvers();
        workspaceStore.getGitBranches.mockReturnValue(pending.promise);
        workspaceStore.getGitPreview.mockReturnValue(pending.promise);
        await render(LINK);
        browse(list);
        field("Commit message").focus();

        pending.resolve({
            data: { branches: ["main"], defaultBranch: "main", folders },
        });
        await vi.waitFor(() => {
            flushSync();
            expect(document.body.textContent).not.toContain("Loading...");
        });
        await tick();

        expect(document.activeElement).toBe(field("Commit message"));
    },
);
