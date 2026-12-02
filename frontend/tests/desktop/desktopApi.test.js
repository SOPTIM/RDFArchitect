/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

import { beforeEach, describe, expect, test, vi } from "vitest";

import * as api from "$lib/api/generated/index.ts";
import {
    discardRecoveredWorkspace,
    fetchRecoveredWorkspace,
    fetchWorkspaceFile,
    markOpenedFrom,
    markRestoredFrom,
    markWorkspaceSaved,
    saveWorkspaceToItsFile,
    sendHeartbeat,
} from "$lib/desktop/desktopApi.js";

/** What the generated client answers: data and response, or the error body and response. */
function answer(status, { data, headers, error } = {}) {
    const response = new Response(null, { status, headers });
    return status < 400 ? { data, response } : { error, response };
}

vi.mock("$lib/api/generated/index.ts", () => ({
    discardRecoveredWorkspace: vi.fn(),
    getPendingFile: vi.fn(),
    getRecoveredWorkspace: vi.fn(),
    getWorkspaceFile: vi.fn(),
    listRecoveredWorkspaces: vi.fn(),
    markOpenedFromPendingFile: vi.fn(),
    markRestoredFromCopy: vi.fn(),
    markWorkspaceSaved: vi.fn(),
    reportWindowClosed: vi.fn(),
    reportWindowOpen: vi.fn(),
    saveWorkspaceToFile: vi.fn(),
}));

describe("desktopApi", () => {
    beforeEach(() => {
        vi.useRealTimers();
        Object.values(api).forEach(fn => fn.mockReset?.());
    });

    test("fetchWorkspaceFile_answer_returnsBlobVersionIdAndName", async () => {
        const blob = new Blob(["zip"]);
        vi.mocked(api.getWorkspaceFile).mockResolvedValue(
            answer(200, {
                data: blob,
                headers: {
                    "X-Workspace-Version": "v-1:editable",
                    "X-Workspace-Id": "id-1",
                    "Content-Disposition": `attachment; filename="A B.rdfa"`,
                },
            }),
        );

        const file = await fetchWorkspaceFile("A B");

        expect(file).toEqual({
            blob,
            version: "v-1:editable",
            workspaceId: "id-1",
            fileName: "A B.rdfa",
        });
    });

    test("fetchWorkspaceFile_noFileName_namesItAfterTheWorkspace", async () => {
        vi.mocked(api.getWorkspaceFile).mockResolvedValue(
            answer(200, { data: new Blob(["zip"]) }),
        );

        const file = await fetchWorkspaceFile("Draft");

        expect(file.fileName).toBe("Draft.rdfa");
        expect(file.version).toBeNull();
    });

    test.each([
        [
            "markWorkspaceSaved",
            "markWorkspaceSaved",
            () => markWorkspaceSaved("Draft"),
        ],
        [
            "markOpenedFrom",
            "markOpenedFromPendingFile",
            () => markOpenedFrom("Draft", "file-1"),
        ],
        [
            "markRestoredFrom",
            "markRestoredFromCopy",
            () => markRestoredFrom("Draft", "Draft-1.rdfa"),
        ],
    ])("%s_workspaceBeingWritten_retries", async (_, request, mark) => {
        vi.useFakeTimers();
        vi.mocked(api[request])
            .mockResolvedValueOnce(answer(409))
            .mockResolvedValueOnce(answer(204));

        const marked = mark();
        await vi.runAllTimersAsync();
        await marked;

        expect(api[request]).toHaveBeenCalledTimes(2);
    });

    test("saveWorkspaceToItsFile_conflict_returnsFalse", async () => {
        vi.mocked(api.saveWorkspaceToFile)
            .mockResolvedValueOnce(answer(204))
            .mockResolvedValueOnce(answer(409, { error: "none" }));

        expect(await saveWorkspaceToItsFile("Draft")).toBe(true);
        expect(await saveWorkspaceToItsFile("Draft")).toBe(false);
    });

    test("sendHeartbeat_errorAnswer_throwsWithTheStatus", async () => {
        vi.mocked(api.reportWindowOpen).mockResolvedValue(
            answer(503, { error: "busy" }),
        );

        await expect(sendHeartbeat("w")).rejects.toMatchObject({
            status: 503,
        });
    });

    test("sendHeartbeat_noBackend_throwsTheNetworkError", async () => {
        const failure = new TypeError("Failed to fetch");
        vi.mocked(api.reportWindowOpen).mockResolvedValue({ error: failure });

        await expect(sendHeartbeat("w")).rejects.toBe(failure);
    });

    test("fetchRecoveredWorkspace_gone_returnsNull", async () => {
        vi.mocked(api.getRecoveredWorkspace).mockResolvedValue(answer(404));

        expect(await fetchRecoveredWorkspace("Draft-1.rdfa")).toBeNull();
    });

    test("discardRecoveredWorkspace_goneAlready_resolves", async () => {
        vi.mocked(api.discardRecoveredWorkspace).mockResolvedValue(answer(404));

        await expect(
            discardRecoveredWorkspace("Draft-1.rdfa"),
        ).resolves.toBeUndefined();
    });
});
