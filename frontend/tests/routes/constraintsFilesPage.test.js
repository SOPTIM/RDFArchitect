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
import { get } from "svelte/store";
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { fetchWorkspaceFile } from "$lib/desktop/desktopApi.js";
import { saveWorkspace } from "$lib/desktop/saveWorkspace.js";
import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
import { versionControlStore } from "$lib/stores/versionControlStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { saveFile } from "$lib/utils/fileUtils";
import { workspaceState } from "$lib/workspaceState.svelte.js";

import { toastStore } from "../../src/lib/eventhandling/toastStore.svelte.js";
import {
    editorState,
    forceReloadTrigger,
} from "../../src/lib/sharedState.svelte.js";
import Page from "../../src/routes/shacl/+page.svelte";
import { pageState } from "./pageState.svelte.js";
import { revealed } from "./TurtleEditorStub.svelte";

import { beforeNavigate, goto } from "$app/navigation";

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
const C = { id: "c", name: "C.ttl", revision: "rc", parseError: null };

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

/** Presses Enter on an element, or on the dialog where no button has the focus yet. */
async function pressEnter(element) {
    const event = new KeyboardEvent("keydown", {
        key: "Enter",
        bubbles: true,
        cancelable: true,
    });
    // As a browser does, which jsdom leaves out: Enter clicks the focused button.
    if (element.dispatchEvent(event) && element.matches("button")) {
        element.click();
    }
    await settle();
}

/** Lets a save run until the returned function is called with its outcome. */
function holdSave() {
    let finish;
    files.saveText.mockReturnValueOnce(
        new Promise(resolve => (finish = resolve)),
    );
    return async outcome => {
        finish(outcome);
        await settle();
    };
}

async function submitName(opener, name, submit) {
    await click(opener);
    const input = document.querySelector("input[type=text]");
    input.value = name;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
    await click(submit);
}

/** Opens the page at an address, as a link or a reload does. */
async function mountAt(address) {
    pageState.url = new URL(address, "http://localhost");
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(Page, { target });
    await settle();
}

/** Changes the address while the page is shown, as a link to the page does. */
async function navigateTo(address) {
    pageState.url = new URL(address, "http://localhost");
    await settle();
}

function heading() {
    return document.querySelector("h1")?.textContent.trim();
}

function pressCtrlS() {
    const event = new KeyboardEvent("keydown", {
        key: "s",
        code: "KeyS",
        ctrlKey: true,
        bubbles: true,
        cancelable: true,
    });
    return shortcutStore.handleEvent(event, { typing: true });
}

vi.mock("../../src/routes/shacl/constraintsFiles.js", () => files);
vi.mock(
    "$lib/monaco/TurtleEditor.svelte",
    () => import("./TurtleEditorStub.svelte"),
);
vi.mock("$lib/stores/workspaceStore.ts", async () => {
    const { writable } = await import("svelte/store");
    const workspaces = writable({ data: null });
    return {
        workspaceStore: {
            subscribe: workspaces.subscribe,
            set: names =>
                workspaces.set({ data: names.map(label => ({ label })) }),
            getWorkspaces: vi.fn(async () => get(workspaces).data),
            isReadOnly: vi.fn(async () => false),
            invalidate: () => {},
        },
    };
});
vi.mock("$lib/workspaceState.svelte.js", async importOriginal => {
    const { editorState } = await import("$lib/sharedState.svelte.js");
    const { workspaceState } = await importOriginal();
    return {
        workspaceState: {
            rename: workspaceState.rename,
            onRename: workspaceState.onRename,
            load: vi.fn(),
            activate: vi.fn(name =>
                editorState.selectedWorkspace.updateValue(name),
            ),
        },
    };
});
vi.mock("$app/state", async () => ({
    page: (await import("./pageState.svelte.js")).pageState,
}));
vi.mock("$app/navigation", async () => {
    const { pageState } = await import("./pageState.svelte.js");
    return {
        beforeNavigate: vi.fn(),
        goto: vi.fn(async url => {
            pageState.url = new URL(url, "http://localhost");
        }),
    };
});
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
    workspaceStore.set(["ws1", "ws2"]);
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
    await mountAt("/shacl");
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
        name: "save_succeeds_showsTheFileSavedAndReloadsUndo",
        act: async () => {
            files.listFiles.mockResolvedValue([{ ...A, revision: "ra2" }, B]);
            await type("edited\n");
            await click("Save");
        },
        shows: () => {
            expect(heading()).toBe("A.ttl");
            expect(editor().value).toBe("edited\n");
        },
    },
    {
        name: "delete_succeeds_listsTheFileNoMoreAndReloadsUndo",
        act: async () => {
            files.listFiles.mockResolvedValue([B]);
            await click("Delete");
            await click("Delete");
        },
        shows: () => {
            expect(button("A.ttl")).toBeUndefined();
            expect(heading()).toBeUndefined();
        },
    },
    {
        name: "new_succeeds_opensTheNewFileAndReloadsUndo",
        act: async () => {
            files.listFiles.mockResolvedValue([A, B, C]);
            await submitName("New", "C.ttl", "New File");
        },
        shows: () => expect(heading()).toBe("C.ttl"),
    },
    {
        name: "rename_succeeds_listsTheNewNameAndReloadsUndo",
        act: async () => {
            files.listFiles.mockResolvedValue([{ ...A, name: "C.ttl" }, B]);
            await submitName("Rename", "C.ttl", "Rename File");
        },
        shows: () => {
            expect(heading()).toBe("C.ttl");
            expect(button("A.ttl")).toBeUndefined();
        },
    },
])("$name", async ({ act, shows }) => {
    await click("A.ttl");
    // The layout reloads undo and redo on this trigger.
    const reload = vi.spyOn(forceReloadTrigger, "trigger");

    await act();

    shows();
    expect(reload).toHaveBeenCalled();
});

test("switchWorkspace_cancel_keepsThePagesWorkspaceSelected", async () => {
    await click("A.ttl");
    await type("edited\n");

    editorState.selectedWorkspace.updateValue("ws2");
    await settle();
    expect(dialogTitles()).toContain("Unsaved changes");
    await click("Cancel");

    expect(editorState.selectedWorkspace.getValue()).toBe("ws1");
    expect(document.body.textContent).toContain("Workspace ws1");
    expect(editor().value).toBe("edited\n");
});

test("switchWorkspace_saveFails_keepsThePagesWorkspaceSelected", async () => {
    files.saveText.mockResolvedValue({ stale: true });
    await click("A.ttl");
    await type("edited\n");

    editorState.selectedWorkspace.updateValue("ws2");
    await settle();
    await click("Save");

    expect(editorState.selectedWorkspace.getValue()).toBe("ws1");
    expect(dialogTitles()).toContain("File changed elsewhere");
});

test("switchWorkspace_cancelAfterItWasDeletedElsewhere_leavesTheOtherSelected", async () => {
    await click("A.ttl");
    await type("edited\n");
    editorState.selectedWorkspace.updateValue("ws2");
    await settle();

    workspaceStore.set(["ws2"]);
    await click("Cancel");

    expect(editorState.selectedWorkspace.getValue()).toBe("ws2");
    expect(editor().value).toBe("edited\n");
});

test("deleteWorkspace_unsavedEdits_dropsThemWithoutAsking", async () => {
    await click("A.ttl");
    await type("edited\n");

    workspaceStore.set(["ws2"]);
    editorState.reset();
    await settle();

    expect(dialogTitles()).not.toContain("Unsaved changes");
    expect(heading()).toBeUndefined();
    expect(workspaceState.activate).not.toHaveBeenCalledWith("ws1");
});

test("renameWorkspace_unsavedEditsAndRunningSave_keepsTheFileAndSavesToTheNewName", async () => {
    workspaceStore.rename = vi.fn(async () => ({ error: null }));
    const finishSave = holdSave();
    await click("A.ttl");
    await type("first\n");
    await click("Save");

    files.listFiles.mockResolvedValue([{ ...A, revision: "ra2" }, B]);
    await workspaceState.rename("ws1", "new");
    forceReloadTrigger.trigger();
    await finishSave({ file: { ...A, revision: "ra2" } });
    expect(dialogTitles()).not.toContain("Unsaved changes");
    expect(heading()).toBe("A.ttl");
    expect(document.body.textContent).toContain("Workspace new");

    await type("second\n");
    await click("Save");

    expect(files.saveText).toHaveBeenLastCalledWith(
        "new",
        "a",
        "second\n",
        "ra2",
    );
});

test.each([
    { name: "unsavedDialog_enterAfterOpening_saves", on: null, saved: true },
    {
        name: "unsavedDialog_enterOnCancel_staysUnsaved",
        on: "Cancel",
        saved: false,
        shown: "A.ttl •",
    },
    {
        name: "unsavedDialog_enterOnDiscard_dropsTheEdits",
        on: "Discard",
        saved: false,
    },
    { name: "unsavedDialog_enterOnSave_saves", on: "Save", saved: true },
])("$name", async ({ on, saved, shown = "B.ttl" }) => {
    await click("A.ttl");
    await type("edited\n");
    await click("B.ttl");

    await pressEnter(
        on ? button(on) : document.querySelector("[role=alertdialog]"),
    );

    expect(files.saveText).toHaveBeenCalledTimes(saved ? 1 : 0);
    expect(heading()).toBe(shown);
});

test("unsavedDialog_heldEnter_doesNotSave", async () => {
    await click("A.ttl");
    await type("edited\n");
    await click("B.ttl");

    document.querySelector("[role=alertdialog]").dispatchEvent(
        new KeyboardEvent("keydown", {
            key: "Enter",
            repeat: true,
            bubbles: true,
        }),
    );
    await settle();

    expect(files.saveText).not.toHaveBeenCalled();
    expect(dialogTitles()).toContain("Unsaved changes");
});

test("unsavedDialog_typedWhileItSaves_asksAgain", async () => {
    const finishSave = holdSave();
    await click("A.ttl");
    await type("first\n");
    await click("B.ttl");
    await click("Save");
    await type("second\n");
    await finishSave({ file: { ...A, revision: "ra2" } });

    expect(heading()).toBe("A.ttl •");
    expect(editor().value).toBe("second\n");
    expect(dialogTitles()).toContain("Unsaved changes");
});

test.each([
    {
        name: "staleDialog_enterOnClose_keepsBothTexts",
        on: () => document.querySelector("[role=dialog] button"),
        text: "mine\n",
    },
    {
        name: "staleDialog_enterOnReload_reloads",
        on: () => button("Reload"),
        text: "theirs\n",
    },
])("$name", async ({ on, text }) => {
    files.saveText.mockResolvedValue({ stale: true });
    await click("A.ttl");
    await type("mine\n");
    await click("Save");
    files.readFile.mockResolvedValue({ text: "theirs\n", revision: "ra2" });

    await pressEnter(on());

    await vi.waitFor(() =>
        expect(dialogTitles()).not.toContain("File changed elsewhere"),
    );
    expect(files.saveText).toHaveBeenCalledOnce();
    expect(editor().value).toBe(text);
});

test("staleDialog_enterAfterOpening_keepsAsking", async () => {
    files.saveText.mockResolvedValue({ stale: true });
    await click("A.ttl");
    await type("mine\n");
    await click("Save");
    const dialog = document.querySelector("[role=dialog]");
    await vi.waitFor(() => expect(document.activeElement).toBe(dialog));

    await pressEnter(document.activeElement);

    expect(files.saveText).toHaveBeenCalledOnce();
    expect(dialogTitles()).toContain("File changed elsewhere");
});

test.each([
    {
        name: "open_brokenElsewhereSinceListed_showsItsError",
        listed: null,
        stored: { line: 1, message: "Undefined prefix: ex" },
    },
    {
        name: "open_fixedElsewhereSinceListed_showsNoError",
        listed: { line: 1, message: "Undefined prefix: ex" },
        stored: null,
    },
])("$name", async ({ listed, stored }) => {
    files.listFiles.mockResolvedValue([{ ...A, parseError: listed }, B]);
    forceReloadTrigger.trigger();
    await settle();
    files.listFiles.mockResolvedValue([
        { ...A, revision: "ra2", parseError: stored },
        B,
    ]);
    files.readFile.mockResolvedValue({ text: "new\n", revision: "ra2" });

    await click("A.ttl");

    expect(!!document.querySelector("[role=alert]")).toBe(!!stored);
    expect(button("A.ttl").className.includes("text-red-text")).toBe(!!stored);
});

test("readOnlyWorkspace_undoOrSaveWorkspace_leavesTheUnsavedEditsAlone", async () => {
    const register = vi.spyOn(versionControlStore, "registerUnsavedChanges");
    unmount(mounted);
    await mountAt("/shacl");
    await click("A.ttl");
    await type("edited\n");
    workspaceStore.isReadOnly.mockResolvedValue(true);
    forceReloadTrigger.trigger();
    await settle();

    expect(await register.mock.calls[0][0].save("ws1")).toBe(false);
    expect(await saveWorkspace("ws1")).toBe("failed");

    expect(files.saveText).not.toHaveBeenCalled();
    expect(editor().value).toBe("edited\n");
    workspaceStore.isReadOnly.mockResolvedValue(false);
});

test("redo_unsavedEdits_isRefusedAndKeepsTheEdits", async () => {
    const error = vi.spyOn(toastStore, "error");
    await click("A.ttl");
    await type("edited\n");

    const result = await versionControlStore.redo("ws1");
    await settle();

    expect(files.saveText).not.toHaveBeenCalled();
    expect(result).toEqual({ error: null, skipped: true });
    expect(error).toHaveBeenCalledTimes(1);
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

test("import_turtleThatDoesNotParse_opensTheFileWithItsError", async () => {
    const error = vi.spyOn(toastStore, "error");
    const success = vi.spyOn(toastStore, "success");
    const broken = {
        ...C,
        parseError: { line: 3, column: 5, message: "Undefined prefix: dct" },
    };
    files.importFile.mockResolvedValue({ file: broken });
    files.showFileOnPage.mockImplementation((_workspace, id) =>
        navigateTo(`/shacl?file=${id}`),
    );
    await click("Import");
    files.listFiles.mockResolvedValue([A, B, broken]);
    const input = document.querySelector("[role=dialog] input[type=file]");
    Object.defineProperty(input, "files", {
        value: [new File(["dct:x"], "C.ttl")],
    });
    input.dispatchEvent(new Event("change", { bubbles: true }));
    await settle();

    await click("Import");
    await settle();

    expect(heading()).toBe("C.ttl");
    expect(document.querySelector("[role=alert]").textContent).toContain(
        "does not parse (line 3, column 5)",
    );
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

test("saveWorkspace_fileChangedElsewhere_writesNothingAndLeavesItToTheDialog", async () => {
    const error = vi.spyOn(toastStore, "error");
    files.saveText.mockResolvedValue({ stale: true });
    await click("A.ttl");
    await type("edited\n");

    const result = await saveWorkspace("ws1");
    await settle();

    expect(result).toBe("failed");
    expect(fetchWorkspaceFile).not.toHaveBeenCalled();
    expect(saveFile).not.toHaveBeenCalled();
    expect(dialogTitles()).toContain("File changed elsewhere");
    expect(error).not.toHaveBeenCalled();
});

test("saveWorkspace_fileDeletedElsewhere_writesNothingAndNamesTheFileOnce", async () => {
    const error = vi.spyOn(toastStore, "error");
    files.saveText.mockResolvedValue({
        error: "The file was deleted elsewhere.",
    });
    await click("A.ttl");
    await type("edited\n");

    const result = await saveWorkspace("ws1");

    expect(result).toBe("failed");
    expect(fetchWorkspaceFile).not.toHaveBeenCalled();
    expect(error).toHaveBeenCalledOnce();
    expect(error.mock.calls[0][1]).toContain('"A.ttl" could not be saved');
    expect(error.mock.calls[0][1]).toContain('workspace "ws1" was not saved');
    expect(error.mock.calls[0][1]).toContain("The file was deleted elsewhere.");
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

test("check_moreProblemsThanListed_listsTheFirstOnesAndTheTotal", async () => {
    const found = Array.from({ length: 501 }, (_, index) => ({
        ...UNKNOWN_CLASS,
        line: index + 1,
    }));
    files.checkFile.mockResolvedValueOnce(findings("a", "ra", found));

    await click("A.ttl");

    expect(document.querySelectorAll("[aria-label=Problems] li")).toHaveLength(
        500,
    );
    expect(problems()).toContain("first 500 of 501 problems");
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

test("open_fileChangedElsewhere_clearsOtherFilesCounts", async () => {
    files.checkAllFiles.mockResolvedValueOnce([
        findings("a", "ra"),
        findings("b", "rb", [UNKNOWN_CLASS]),
    ]);
    await click("Check all files");
    expect(buttonContaining("B.ttl").title).toContain("1 errors");
    files.readFile.mockResolvedValueOnce({ text: "new\n", revision: "ra2" });
    files.listFiles.mockResolvedValueOnce([{ ...A, revision: "ra2" }, B]);
    files.checkFile.mockResolvedValueOnce(findings("a", "ra2"));

    await click("A.ttl");

    expect(buttonContaining("B.ttl").title).toBe("B.ttl");
    expect(problems()).toContain("No problems found");
});

test.each([
    {
        name: "checkAll_filesChangedElsewhere_marksOpenFileOutdatedAndClearsOtherCounts",
        results: [findings("a", "ra2", [UNKNOWN_CLASS]), findings("b", "rb2")],
    },
    {
        name: "checkAll_filesDeletedElsewhere_marksOpenFileOutdatedAndClearsOtherCounts",
        results: [],
    },
])("$name", async ({ results }) => {
    files.checkAllFiles
        .mockResolvedValueOnce([
            findings("a", "ra"),
            findings("b", "rb", [UNKNOWN_CLASS]),
        ])
        .mockResolvedValueOnce(results);
    await click("A.ttl");
    await click("Check all files");
    expect(problems()).toContain("No problems found");
    expect(buttonContaining("B.ttl").title).toContain("1 errors");

    await click("Check all files");

    expect(problems()).toContain("has changed since it was opened here");
    expect(buttonContaining("B.ttl").title).toBe("B.ttl");
});

test("checkAll_reloadWhileItRuns_dropsItsOutdatedAnswer", async () => {
    let finishCheck;
    files.checkAllFiles.mockImplementationOnce(
        () => new Promise(resolve => (finishCheck = resolve)),
    );
    await click("Check all files");
    forceReloadTrigger.trigger();
    await settle();

    finishCheck([findings("a", "ra"), findings("b", "rb", [UNKNOWN_CLASS])]);
    await settle();

    expect(buttonContaining("B.ttl").title).toBe("B.ttl");
    expect(button("Check all files").disabled).toBe(false);
});

test("checkAll_workspaceRenamedWhileItRuns_saysItsAnswerIsOutdated", async () => {
    workspaceStore.rename = vi.fn(async () => ({ error: null }));
    const info = vi.spyOn(toastStore, "info");
    let finishCheck;
    files.checkAllFiles.mockImplementationOnce(
        () => new Promise(resolve => (finishCheck = resolve)),
    );
    await click("Check all files");
    await workspaceState.rename("ws1", "new");
    await settle();

    finishCheck([findings("a", "ra"), findings("b", "rb")]);
    await settle();

    expect(info).toHaveBeenCalledWith("Results outdated", expect.anything());
});

test("checkOpenFile_reloadWhileItRuns_keepsTheAnswerOfTheLaterCheck", async () => {
    let finishFirst;
    files.checkFile
        .mockImplementationOnce(
            () => new Promise(resolve => (finishFirst = resolve)),
        )
        .mockResolvedValueOnce(findings("a", "ra"));
    await click("A.ttl");
    forceReloadTrigger.trigger();
    await settle();

    finishFirst(findings("a", "ra", [UNKNOWN_CLASS]));
    await settle();

    expect(files.checkFile).toHaveBeenCalledTimes(2);
    expect(problems()).toContain("No problems found");
});

test("checkAll_openFileCheckedAfterItStarted_keepsTheLaterAnswer", async () => {
    let finishCheck;
    files.checkAllFiles.mockImplementationOnce(
        () => new Promise(resolve => (finishCheck = resolve)),
    );
    await click("Check all files");
    await click("A.ttl");

    finishCheck([findings("a", "ra", [UNKNOWN_CLASS]), findings("b", "rb")]);
    await settle();

    expect(problems()).toContain("No problems found");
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

test("save_clickedTwice_savesOnce", async () => {
    let finishSave;
    files.saveText.mockImplementationOnce(
        () => new Promise(resolve => (finishSave = resolve)),
    );
    await click("A.ttl");
    await type("edited\n");

    button("Save").click();
    await click("Save");
    finishSave({ file: { ...A, revision: "ra2" } });
    await settle();

    expect(files.saveText).toHaveBeenCalledOnce();
    expect(heading()).toBe("A.ttl");
    expect(dialogTitles()).not.toContain("File changed elsewhere");
});

test("save_typedWhileSaving_savesTheNewTextOverTheNewRevision", async () => {
    let finishSave;
    files.saveText.mockImplementationOnce(
        () => new Promise(resolve => (finishSave = resolve)),
    );
    await click("A.ttl");
    await type("first\n");
    await click("Save");
    await type("second\n");
    await click("Save");

    finishSave({ file: { ...A, revision: "ra2" } });
    await settle();

    expect(files.saveText).toHaveBeenNthCalledWith(
        1,
        "ws1",
        "a",
        "first\n",
        "ra",
    );
    expect(files.saveText).toHaveBeenNthCalledWith(
        2,
        "ws1",
        "a",
        "second\n",
        "ra2",
    );
    expect(dialogTitles()).not.toContain("File changed elsewhere");
});

test("ctrlS_unsavedEdits_savesTheFile", async () => {
    await click("A.ttl");
    expect(pressCtrlS()).toBe(false);
    await type("edited\n");

    expect(pressCtrlS()).toBe(true);
    await settle();

    expect(files.saveText).toHaveBeenCalledWith("ws1", "a", "edited\n", "ra");
    expect(heading()).toBe("A.ttl");
});

test("address_changedWhileShown_opensItsFileAndForgetsIt", async () => {
    await click("A.ttl");

    await navigateTo("/shacl?file=b&line=1");

    expect(heading()).toBe("B.ttl");
    expect(goto).toHaveBeenCalledWith("/shacl", { replace: true });
    expect(pageState.url.search).toBe("");
});

test("address_sameFileAgainAfterAnother_opensItAgain", async () => {
    await navigateTo("/shacl?file=b");
    await click("A.ttl");

    await navigateTo("/shacl?file=b");

    expect(heading()).toBe("B.ttl");
});

test("leave_unsavedEdits_asksFirst", async () => {
    const guard = vi.mocked(beforeNavigate).mock.calls[0][0];
    const leaving = (url, from = "/shacl") => ({
        to: { url: new URL(url, "http://localhost") },
        from: { url: new URL(from, "http://localhost") },
        willUnload: false,
        cancel: vi.fn(),
    });
    await click("A.ttl");
    await type("edited\n");

    const toEditor = leaving("/mainpage");
    guard(toEditor);
    await settle();
    const toOtherFile = leaving("/shacl?file=b");
    guard(toOtherFile);

    expect(toEditor.cancel).toHaveBeenCalled();
    expect(dialogTitles()).toContain("Unsaved changes");
    expect(toOtherFile.cancel).not.toHaveBeenCalled();
    await click("Discard");
    expect(goto).toHaveBeenCalledWith(new URL("/mainpage", "http://localhost"));
});
