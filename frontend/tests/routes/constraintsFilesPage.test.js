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
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { fetchWorkspaceFile } from "$lib/desktop/desktopApi.js";
import { saveWorkspace } from "$lib/desktop/saveWorkspace.js";
import { saveFile } from "$lib/utils/fileUtils";

import { toastStore } from "../../src/lib/eventhandling/toastStore.svelte.js";
import {
    editorState,
    forceReloadTrigger,
} from "../../src/lib/sharedState.svelte.js";
import { versionControlStore } from "../../src/lib/stores/versionControlStore.ts";
import Page from "../../src/routes/shacl/+page.svelte";
import { revealed } from "./TurtleEditorStub.svelte";

const files = vi.hoisted(() => ({
    listFiles: vi.fn(),
    readFile: vi.fn(),
    saveText: vi.fn(),
    createFile: vi.fn(),
    renameFile: vi.fn(),
    deleteFile: vi.fn(),
    importFile: vi.fn(),
    showFileOnPage: vi.fn(),
    checkFile: vi.fn(),
    checkAllFiles: vi.fn(),
}));

const A = { id: "a", name: "A.ttl", revision: "ra", parseError: null };
const B = { id: "b", name: "B.ttl", revision: "rb", parseError: null };
const UNKNOWN_CLASS = {
    kind: "SCHEMA",
    code: "UNKNOWN_CLASS",
    severity: "ERROR",
    message: "Unknown class",
    term: "urn:x",
    line: 7,
    column: null,
};

let mounted;
let target;

function findings(fileId, revision, found = []) {
    return { fileId, revision, schemasChecked: true, findings: found };
}

function buttonContaining(text) {
    return [...document.querySelectorAll("button")].find(element =>
        element.textContent.includes(text),
    );
}

function problems() {
    return document.querySelector("[aria-label=Problems]").textContent;
}

async function settle() {
    for (let i = 0; i < 5; i++) {
        await new Promise(resolve => setTimeout(resolve, 0));
        flushSync();
    }
}

/** Finds a button by its text or title, in an open dialog first. */
function button(name) {
    const named = element =>
        element.textContent.trim() === name || element.title === name;
    const buttons = selector => [...document.querySelectorAll(selector)];
    return (
        buttons("[role=alertdialog] button, [role=dialog] button").find(
            named,
        ) ?? buttons("button").find(named)
    );
}

async function click(name) {
    button(name).click();
    await settle();
}

function editor() {
    return document.querySelector("textarea");
}

async function type(text) {
    editor().value = text;
    editor().dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
}

function dialogTitles() {
    return [...document.querySelectorAll("[role=alertdialog], [role=dialog]")]
        .map(dialog => dialog.textContent)
        .join(" ");
}

async function submitName(opener, name, submit) {
    await click(opener);
    const input = document.querySelector("input[type=text]");
    input.value = name;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
    await click(submit);
}

vi.mock("../../src/routes/shacl/constraintsFiles.js", () => files);
vi.mock(
    "$lib/monaco/TurtleEditor.svelte",
    () => import("./TurtleEditorStub.svelte"),
);
vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: { isReadOnly: async () => false, invalidate: () => {} },
}));
vi.mock("$lib/workspaceState.svelte.js", () => ({
    workspaceState: { load: vi.fn() },
}));
vi.mock("$app/state", () => ({
    page: { url: new URL("http://localhost/shacl") },
}));
vi.mock("$app/navigation", () => ({ beforeNavigate: vi.fn(), goto: vi.fn() }));
vi.mock("$lib/desktop/desktopApi.js", async importOriginal => ({
    ...(await importOriginal()),
    fetchWorkspaceFile: vi.fn(),
    markWorkspaceSaved: vi.fn(),
}));
vi.mock("$lib/utils/fileUtils", async importOriginal => ({
    ...(await importOriginal()),
    saveFile: vi.fn(),
}));

beforeEach(async () => {
    files.listFiles.mockResolvedValue([A, B]);
    files.readFile.mockImplementation(async (_workspace, id) => ({
        text: `${id}\n`,
        revision: `r${id}`,
    }));
    files.saveText.mockResolvedValue({ file: { ...A, revision: "ra2" } });
    files.createFile.mockResolvedValue({
        file: { ...B, id: "c", name: "C.ttl" },
    });
    files.renameFile.mockResolvedValue({ file: { ...A, name: "C.ttl" } });
    files.deleteFile.mockResolvedValue(true);
    files.checkFile.mockImplementation(async (_workspace, id) =>
        findings(id, `r${id}`),
    );
    editorState.selectedWorkspace.updateValue("ws1");
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(Page, { target });
    await settle();
});

afterEach(() => {
    unmount(mounted);
    target.remove();
    document.body.innerHTML = "";
    revealed.length = 0;
    vi.restoreAllMocks();
    vi.clearAllMocks();
});

test.each([
    { name: "load_listFails_keepsUnsavedText", list: null },
    { name: "load_openFileDeletedElsewhere_keepsUnsavedText", list: [B] },
])("$name", async ({ list }) => {
    await click("A.ttl");
    const listed = files.listFiles.mock.calls.length;
    await type("edited\n");
    expect(files.listFiles).toHaveBeenCalledTimes(listed);

    files.listFiles.mockResolvedValue(list);
    forceReloadTrigger.trigger();
    await settle();

    expect(editor().value).toBe("edited\n");
});

test("open_supersededByALaterOpen_showsTheLaterFile", async () => {
    let finishA;
    files.readFile.mockImplementationOnce(
        () => new Promise(resolve => (finishA = resolve)),
    );
    button("A.ttl").click();
    await click("B.ttl");

    finishA({ text: "a\n", revision: "ra" });
    await settle();

    expect(editor().value).toBe("b\n");
});

test.each([
    {
        name: "save_succeeds_refreshesUndoAndRedo",
        act: async () => {
            await type("edited\n");
            await click("Save");
        },
    },
    {
        name: "delete_succeeds_refreshesUndoAndRedo",
        act: async () => {
            await click("Delete");
            await click("Delete");
        },
    },
    {
        name: "new_succeeds_refreshesUndoAndRedo",
        act: () => submitName("New", "C.ttl", "New File"),
    },
    {
        name: "rename_succeeds_refreshesUndoAndRedo",
        act: () => submitName("Rename", "C.ttl", "Rename File"),
    },
])("$name", async ({ act }) => {
    await click("A.ttl");
    const trigger = vi.spyOn(forceReloadTrigger, "trigger");

    await act();

    expect(trigger).toHaveBeenCalled();
});

test("undo_otherWorkspaceSelectedWithUnsavedEdits_skipsTheStep", async () => {
    await click("A.ttl");
    await type("edited\n");

    editorState.selectedWorkspace.updateValue("ws2");
    await settle();
    expect(dialogTitles()).toContain("Unsaved changes");
    await click("Cancel");
    const result = await versionControlStore.undo();

    expect(result.skipped).toBe(true);
    expect(files.saveText).not.toHaveBeenCalled();
    expect(editor().value).toBe("edited\n");
});

test("delete_withUnsavedEdits_asksToSaveFirst", async () => {
    await click("A.ttl");
    await type("edited\n");

    await click("Delete");
    expect(dialogTitles()).toContain("Unsaved changes");
    expect(dialogTitles()).not.toContain('Delete "A.ttl"?');

    await click("Discard");
    expect(dialogTitles()).toContain('Delete "A.ttl"?');
});

test("save_replyAfterAnotherFileOpened_keepsThatFilesSavedState", async () => {
    let finishSave;
    files.saveText.mockImplementationOnce(
        () => new Promise(resolve => (finishSave = resolve)),
    );
    await click("A.ttl");
    await type("edited\n");
    await click("Save");
    await click("Discard");
    await click("B.ttl");

    finishSave({ file: { ...A, revision: "ra2" } });
    await settle();
    await type("b edited\n");
    await click("Discard");

    expect(editor().value).toBe("b\n");
});

test("new_typedWhileCreating_asksBeforeOpeningTheNewFile", async () => {
    let finishCreate;
    files.createFile.mockImplementationOnce(
        () => new Promise(resolve => (finishCreate = resolve)),
    );
    await click("A.ttl");
    await submitName("New", "C.ttl", "New File");
    await type("typed\n");

    finishCreate({ file: { ...B, id: "c", name: "C.ttl" } });
    await settle();

    expect(dialogTitles()).toContain("Unsaved changes");
    expect(editor().value).toBe("typed\n");
});

test("import_turtleThatDoesNotParse_opensTheFileWithoutReportingAFailure", async () => {
    const error = vi.spyOn(toastStore, "error");
    const success = vi.spyOn(toastStore, "success");
    files.importFile.mockResolvedValue({
        file: {
            ...B,
            id: "c",
            name: "C.ttl",
            parseError: { line: 3, column: 5, message: "Undefined prefix" },
        },
    });
    await click("Import");
    const input = document.querySelector("[role=dialog] input[type=file]");
    Object.defineProperty(input, "files", {
        value: [new File(["dct:x"], "C.ttl")],
    });
    input.dispatchEvent(new Event("change", { bubbles: true }));
    await settle();

    await click("Import");

    expect(files.showFileOnPage).toHaveBeenCalledWith("ws1", "c");
    expect(error).not.toHaveBeenCalled();
    expect(success).not.toHaveBeenCalled();
});

test("saveWorkspace_unsavedEditsOnThePage_savesTheFileBeforeTheWorkspace", async () => {
    const order = [];
    files.saveText.mockImplementation(async () => {
        order.push("file");
        return { file: { ...A, revision: "ra2" } };
    });
    vi.mocked(fetchWorkspaceFile).mockImplementation(async () => {
        order.push("workspace");
        return {
            blob: new Blob(["zip"]),
            version: "v2",
            workspaceId: null,
            fileName: "ws1.rdfa",
        };
    });
    await click("A.ttl");
    await type("edited\n");

    const result = await saveWorkspace("ws1");

    expect(result).toBe("saved");
    expect(files.saveText).toHaveBeenCalledWith("ws1", "a", "edited\n", "ra");
    expect(order).toEqual(["file", "workspace"]);
});

test("saveWorkspace_fileChangedElsewhere_writesNothingAndSaysSo", async () => {
    const error = vi.spyOn(toastStore, "error");
    files.saveText.mockResolvedValue({ stale: true });
    await click("A.ttl");
    await type("edited\n");

    const result = await saveWorkspace("ws1");

    expect(result).toBe("failed");
    expect(fetchWorkspaceFile).not.toHaveBeenCalled();
    expect(saveFile).not.toHaveBeenCalled();
    expect(error).toHaveBeenCalledWith(
        "Save failed",
        expect.stringContaining('"ws1" was not saved'),
    );
});

test("delete_otherFileEditedWhileDeleting_keepsThatFile", async () => {
    let finishDelete;
    files.deleteFile.mockImplementationOnce(
        () => new Promise(resolve => (finishDelete = resolve)),
    );
    await click("A.ttl");
    await click("Delete");
    await click("Delete");
    await click("B.ttl");
    await type("b edited\n");

    finishDelete(true);
    await settle();

    expect(editor().value).toBe("b edited\n");
});

test("checkOpenFile_findingWithLine_jumpsToItsLine", async () => {
    files.checkFile.mockResolvedValueOnce(findings("a", "ra", [UNKNOWN_CLASS]));
    await click("A.ttl");

    buttonContaining("Unknown class").click();

    expect(revealed).toEqual([7]);
});

test("checkOpenFile_requestFails_saysTheFileCouldNotBeChecked", async () => {
    files.checkFile.mockResolvedValueOnce(null);

    await click("A.ttl");

    expect(problems()).toContain("could not be checked");
    expect(problems()).not.toContain("No problems found");
});

test("checkOpenFile_answerForASavedOverRevision_isDropped", async () => {
    let finishFirst;
    files.checkFile
        .mockImplementationOnce(
            () => new Promise(resolve => (finishFirst = resolve)),
        )
        .mockResolvedValueOnce(findings("a", "ra2"));
    await click("A.ttl");
    await type("edited\n");
    files.listFiles.mockResolvedValue([{ ...A, revision: "ra2" }, B]);
    await click("Save");

    finishFirst(findings("a", "ra", [UNKNOWN_CLASS]));
    await settle();

    expect(files.checkFile).toHaveBeenCalledTimes(2);
    expect(problems()).toContain("No problems found");
});

test("load_reloadWithTheOpenFileUnchanged_checksItAgainAndForgetsOtherResults", async () => {
    files.checkAllFiles.mockResolvedValue([
        findings("a", "ra"),
        findings("b", "rb", [UNKNOWN_CLASS]),
    ]);
    await click("A.ttl");
    await click("Check all files");
    expect(buttonContaining("B.ttl").title).toContain("1 errors");
    const checks = files.checkFile.mock.calls.length;

    forceReloadTrigger.trigger();
    await settle();

    expect(files.checkFile).toHaveBeenCalledTimes(checks + 1);
    expect(buttonContaining("B.ttl").title).toBe("B.ttl");
});

test("checkOpenFile_answerForANewerStoredRevision_isNotShownAsFailure", async () => {
    files.checkFile.mockResolvedValueOnce(
        findings("a", "ra-elsewhere", [UNKNOWN_CLASS]),
    );

    await click("A.ttl");

    expect(problems()).not.toContain("could not be checked");
    expect(problems()).not.toContain("Unknown class");
    expect(problems()).toContain("has changed since it was opened here");
});

test("checkOpenFile_schemasTheTermsWereNotCheckedAgainst_namesThem", async () => {
    files.checkFile.mockResolvedValueOnce({
        ...findings("a", "ra"),
        skippedSchemas: ["Plain"],
    });

    await click("A.ttl");

    expect(problems()).toContain("Not checked against Plain");
});

test("checkAll_filesWithErrors_showTheirErrorCount", async () => {
    files.checkAllFiles.mockResolvedValue([
        findings("a", "ra", [UNKNOWN_CLASS, { ...UNKNOWN_CLASS, line: 9 }]),
        findings("b", "rb"),
    ]);

    await click("Check all files");

    expect(buttonContaining("A.ttl").title).toBe(
        "A.ttl: 2 errors, 0 warnings, 0 infos",
    );
    expect(buttonContaining("A.ttl").textContent).toContain("2");
    expect(buttonContaining("B.ttl").textContent.trim()).toBe("B.ttl");
});
