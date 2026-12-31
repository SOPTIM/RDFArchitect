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

import FileDiffDialog from "../../src/routes/changelog/FileDiffDialog.svelte";
import { fake } from "../monaco/fakeMonaco.js";

const getConstraintsFileRevision = vi.hoisted(() => vi.fn());
const monaco = vi.hoisted(() => ({ load: vi.fn() }));

const CHANGED = {
    id: "f1",
    nameBefore: "EQ.ttl",
    revisionBefore: "1",
    nameAfter: "EQ.ttl",
    revisionAfter: "2",
};
const CREATED = { ...CHANGED, nameBefore: null, revisionBefore: null };
const DELETED = { ...CHANGED, nameAfter: null, revisionAfter: null };

let mounted;

/** Opens the dialog; `texts` holds the text of each revision, a number stands for a failure. */
async function open(file, texts, loading = Promise.resolve(fake.api)) {
    monaco.load.mockReturnValue(loading);
    getConstraintsFileRevision.mockImplementation(async ({ path }) => {
        const text = texts[path.revision];
        return typeof text === "string"
            ? { data: text, response: { ok: true, status: 200 } }
            : { error: {}, response: { ok: false, status: text } };
    });
    mounted = mount(FileDiffDialog, {
        target: document.body,
        props: { file, workspaceName: "ws", onClose: () => {} },
    });
    await settle();
}

async function settle() {
    for (let i = 0; i < 5; i += 1) {
        await new Promise(resolve => setTimeout(resolve));
        flushSync();
    }
}

function change(original, modified) {
    const range = ([startLineNumber, endLineNumberExclusive]) => ({
        startLineNumber,
        endLineNumberExclusive,
    });
    return { original: range(original), modified: range(modified) };
}

vi.mock("$lib/api/generated/index.ts", () => ({ getConstraintsFileRevision }));
vi.mock("$lib/monaco/monaco.js", () => ({
    loadMonaco: () => monaco.load(),
    TURTLE_LANGUAGE_ID: "turtle",
}));
vi.mock("$lib/workspaceState.svelte.js", () => ({ workspaceState: {} }));
vi.mock("$app/navigation", () => ({ goto: vi.fn() }));

afterEach(async () => {
    if (mounted) await unmount(mounted);
    mounted = null;
    fake.state.diff = null;
});

test.each([
    {
        name: "diff_changedLines_countsThem",
        file: CHANGED,
        texts: { 1: "a\nb\n", 2: "a\nc\nd\n" },
        result: { changes2: [change([2, 3], [2, 4])] },
        shown: "+2 −1 lines",
    },
    {
        name: "diff_createdFile_countsEveryLineAsAdded",
        file: CREATED,
        texts: { 2: "a\nb\n" },
        result: { changes2: [change([1, 2], [1, 4])] },
        shown: "+2 −0 lines",
    },
    {
        name: "diff_deletedFile_countsEveryLineAsRemoved",
        file: DELETED,
        texts: { 1: "a\nb" },
        result: { changes2: [change([1, 3], [1, 2])] },
        shown: "+0 −2 lines",
    },
    {
        name: "diff_otherLineEndings_saysNoLineChanged",
        file: CHANGED,
        texts: { 1: "a\r\n", 2: "a\n" },
        result: { changes2: [] },
        shown: "differ only in line endings",
    },
    {
        name: "diff_timeLimitHit_saysTheResultIsIncomplete",
        file: CHANGED,
        texts: { 1: "a", 2: "b" },
        result: { changes2: [change([1, 2], [1, 2])], quitEarly: true },
        shown: "is incomplete",
    },
])("$name", async ({ file, texts, result, shown }) => {
    await open(file, texts);
    expect(document.body.textContent).toContain("Comparing…");

    fake.state.diff.finish(result);
    flushSync();

    expect(document.body.textContent).toContain(shown);
});

test.each([
    { name: "open_textNoLongerHeld_saysSo", status: 404, shown: "no longer" },
    { name: "open_requestFails_saysSo", status: 500, shown: "could not be" },
])("$name", async ({ status, shown }) => {
    await open(CHANGED, { 1: status, 2: "a" });

    expect(document.body.textContent).toContain(shown);
    expect(fake.state.diff).toBeNull();
});

test("open_monacoDoesNotLoad_saysSo", async () => {
    await open(CHANGED, { 1: "a", 2: "b" }, Promise.reject(new Error("x")));

    expect(document.body.textContent).toContain("could not be loaded");
    expect(document.body.textContent).not.toContain("Comparing");
});

test("inline_manyRemovedLines_isNotOffered", async () => {
    const text = "a\n".repeat(3000);
    await open(DELETED, { 1: text });
    fake.state.diff.finish({ changes2: [change([1, 3002], [1, 2])] });
    flushSync();

    expect(document.querySelector("input[type=checkbox]").disabled).toBe(true);
    expect(fake.state.diff.options.renderSideBySide).toBe(true);
});

test("open_emptyCreatedFile_saysTheFileIsEmpty", async () => {
    await open(CREATED, { 2: "" });

    expect(document.body.textContent).toContain("The file is empty.");
});

test("close_openDiff_disposesTheEditorAndItsModels", async () => {
    await open(CHANGED, { 1: "a", 2: "b" });
    expect(fake.state.diff.alive.size).toBe(3);

    await unmount(mounted);
    mounted = null;

    expect(fake.state.diff.alive.size).toBe(0);
});
