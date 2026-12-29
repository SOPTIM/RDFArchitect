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

import { afterEach, describe, expect, test, vi } from "vitest";

import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
import { workspaceState } from "$lib/workspaceState.svelte.js";

import {
    createFile,
    importFile,
    readFile,
    renameFile,
    saveText,
    showFileOnPage,
} from "../../src/routes/shacl/constraintsFiles.js";

import { goto } from "$app/navigation";

const api = vi.hoisted(() => ({
    createConstraintsFile: vi.fn(),
    getConstraintsFileText: vi.fn(),
    importConstraintsFile: vi.fn(),
    renameConstraintsFile: vi.fn(),
    replaceConstraintsFileText: vi.fn(),
}));

const STORED = { id: "f1", name: "EQ.ttl", revision: "new" };
const HOLDER = { id: "f2", name: "EQ.ttl", revision: "r2" };
const UPLOAD = new File(["text"], "EQ.ttl");

function answer(status, body) {
    return status < 400
        ? { data: body, error: undefined, response: { status } }
        : { data: undefined, error: body, response: { status } };
}

vi.mock("$lib/api/generated/index.ts", () => api);
vi.mock("$lib/workspaceState.svelte.js", () => ({
    workspaceState: { activate: vi.fn() },
}));
vi.mock("$app/navigation", () => ({ goto: vi.fn() }));

afterEach(() => vi.clearAllMocks());

describe("constraintsFiles", () => {
    test("showFileOnPage_unsavedClassEdits_waitsForTheAnswer", async () => {
        let discard;
        const ask = action => {
            discard = action;
        };
        eventStack.registerActionGuard(ask);

        await showFileOnPage("ws", "f1");
        eventStack.unregisterActionGuard(ask);
        expect(workspaceState.activate).not.toHaveBeenCalled();
        expect(goto).not.toHaveBeenCalled();

        await discard();
        expect(workspaceState.activate).toHaveBeenCalledWith("ws");
        expect(goto).toHaveBeenCalledWith("/shacl?workspace=ws&file=f1");
    });

    test.each([
        {
            name: "readFile_weakEtagFromNginxGzip_returnsTheRevision",
            etag: 'W/"abc"',
        },
        {
            name: "readFile_etagFromApacheModDeflate_returnsTheRevision",
            etag: '"abc-gzip"',
        },
    ])("$name", async ({ etag }) => {
        api.getConstraintsFileText.mockResolvedValue({
            data: "text",
            response: {
                status: 200,
                headers: new Headers({
                    ETag: etag,
                    "X-Constraints-File-Revision": "abc",
                }),
            },
        });

        expect(await readFile("ws", "f1")).toEqual({
            text: "text",
            revision: "abc",
        });
    });

    test.each([
        {
            name: "saveText_currentRevision_sendsQuotedIfMatch",
            call: () => saveText("ws", "f1", "text", "abc"),
            sdk: "replaceConstraintsFileText",
            reply: answer(200, STORED),
            request: { headers: { "If-Match": '"abc"' }, body: "text" },
            outcome: { file: STORED },
        },
        {
            name: "saveText_overwrite_sendsWildcardIfMatch",
            call: () => saveText("ws", "f1", "text", "*"),
            sdk: "replaceConstraintsFileText",
            reply: answer(200, STORED),
            request: { headers: { "If-Match": "*" } },
            outcome: { file: STORED },
        },
        {
            name: "saveText_staleRevision_returnsStale",
            call: () => saveText("ws", "f1", "text", "old"),
            sdk: "replaceConstraintsFileText",
            reply: answer(412, { detail: "stale" }),
            request: { headers: { "If-Match": '"old"' } },
            outcome: { stale: true },
        },
        {
            name: "saveText_fileDeleted_saysSoWithoutId",
            call: () => saveText("ws", "f1", "text", "abc"),
            sdk: "replaceConstraintsFileText",
            reply: answer(404, {
                detail: "The constraints file f1 does not exist.",
            }),
            request: { headers: { "If-Match": '"abc"' } },
            outcome: { error: "The file was deleted elsewhere." },
        },
        {
            name: "renameFile_fileDeleted_saysSoWithoutId",
            call: () => renameFile("ws", "f1", "EQ.ttl"),
            sdk: "renameConstraintsFile",
            reply: answer(404, {
                detail: "The constraints file f1 does not exist.",
            }),
            request: { body: { name: "EQ.ttl" } },
            outcome: { error: "The file was deleted elsewhere." },
        },
        {
            name: "createFile_nameTaken_returnsHolder",
            call: () => createFile("ws", "EQ.ttl"),
            sdk: "createConstraintsFile",
            reply: answer(409, HOLDER),
            request: { body: { name: "EQ.ttl", text: "" } },
            outcome: { conflict: HOLDER },
        },
        {
            name: "renameFile_nameTaken_returnsHolder",
            call: () => renameFile("ws", "f1", "EQ.ttl"),
            sdk: "renameConstraintsFile",
            reply: answer(409, HOLDER),
            request: { body: { name: "EQ.ttl" } },
            outcome: { conflict: HOLDER },
        },
        {
            name: "importFile_replace_sendsFileAndRevision",
            call: () => importFile("ws", UPLOAD, HOLDER),
            sdk: "importConstraintsFile",
            reply: answer(200, STORED),
            request: {
                body: {
                    file: UPLOAD,
                    replaceFileId: "f2",
                    replaceRevision: "r2",
                },
            },
            outcome: { file: STORED },
        },
        {
            name: "importFile_doesNotParse_returnsBackendMessage",
            call: () => importFile("ws", UPLOAD),
            sdk: "importConstraintsFile",
            reply: answer(400, { detail: "Line 3: bad token" }),
            request: { body: { file: UPLOAD } },
            outcome: { error: "Line 3: bad token" },
        },
    ])("$name", async ({ call, sdk, reply, request, outcome }) => {
        api[sdk].mockResolvedValue(reply);

        expect(await call()).toEqual(outcome);
        expect(api[sdk]).toHaveBeenCalledWith(expect.objectContaining(request));
    });
});
