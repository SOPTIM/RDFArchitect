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

/**
 * Calls of the desktop-only API (tag `desktop`) through the generated client. Each function
 * throws on failure: a `TypeError` when the backend cannot be reached, a {@link DesktopApiError}
 * when it answers with an error status.
 */

import {
    discardRecoveredWorkspace as requestDiscardRecoveredWorkspace,
    getPendingFile,
    getRecoveredWorkspace,
    getWorkspaceFile,
    listRecoveredWorkspaces as requestRecoveredWorkspaces,
    markOpenedFromPendingFile,
    markRestoredFromCopy,
    markWorkspaceSaved as requestMarkWorkspaceSaved,
    reportWindowClosed,
    reportWindowOpen,
    saveWorkspaceToFile,
} from "$lib/api/generated/index.ts";
import { filenameFromContentDisposition } from "$lib/utils/fileUtils";

const WORKSPACE_VERSION_HEADER = "X-Workspace-Version";
const WORKSPACE_ID_HEADER = "X-Workspace-Id";

/** Retries while the backend answers 409 because the workspace is being written to. */
const BUSY_RETRIES = 10;
const BUSY_RETRY_DELAY_MS = 200;

async function call(request) {
    const { data, error, response } = await request;
    if (response?.ok) {
        return { data, response };
    }
    if (!response) {
        throw error;
    }
    throw new DesktopApiError(response, error);
}

async function retryWhileBusy(send) {
    for (let attempt = 0; ; attempt++) {
        try {
            return await send();
        } catch (error) {
            if (error?.status !== 409 || attempt >= BUSY_RETRIES) {
                throw error;
            }
            await new Promise(resolve =>
                setTimeout(resolve, BUSY_RETRY_DELAY_MS),
            );
        }
    }
}

function fileNameOf(response, fallback) {
    return (
        filenameFromContentDisposition(
            response.headers.get("Content-Disposition"),
        ) ?? fallback
    );
}

/**
 * Tells the backend that the window is still open.
 *
 * @param {string} windowId
 * @returns {Promise<{instanceId?: string, unsavedWorkspaces?: string[], workspacesWithFile?: string[], workspaceIds?: Record<string, string>}>}
 *     the backend's desktop status
 */
export async function sendHeartbeat(windowId) {
    const { data } = await call(reportWindowOpen({ path: { windowId } }));
    return data;
}

/**
 * Tells the backend that the window is closing. Uses `keepalive`, so the request outlives the page.
 *
 * @param {string} windowId
 */
export function sendGoodbye(windowId) {
    reportWindowClosed({ path: { windowId }, keepalive: true }).catch(() => {});
}

/**
 * Reads the workspace as a workspace file.
 *
 * @param {string} workspaceName
 * @returns {Promise<{blob: Blob, version: string | null, workspaceId: string | null, fileName: string}>}
 */
export async function fetchWorkspaceFile(workspaceName) {
    const { data, response } = await call(
        getWorkspaceFile({ path: { workspaceName }, parseAs: "blob" }),
    );
    return {
        blob: data,
        version: response.headers.get(WORKSPACE_VERSION_HEADER),
        workspaceId: response.headers.get(WORKSPACE_ID_HEADER),
        fileName: fileNameOf(response, `${workspaceName}.rdfa`),
    };
}

/**
 * Records that the workspace was written to a file. Retries while the workspace is being written to.
 *
 * @param {string} workspaceName
 * @param {string | null} [version] the version the file holds, `null` for the current one
 * @returns {Promise<void>}
 */
export async function markWorkspaceSaved(workspaceName, version = null) {
    await retryWhileBusy(() =>
        call(
            requestMarkWorkspaceSaved({
                path: { workspaceName },
                query: version ? { version } : undefined,
            }),
        ),
    );
}

/**
 * Lets the backend save the workspace to the file the operating system handed over for it.
 *
 * @param {string} workspaceName
 * @returns {Promise<boolean>} whether the backend knows such a file
 */
export async function saveWorkspaceToItsFile(workspaceName) {
    try {
        await call(saveWorkspaceToFile({ path: { workspaceName } }));
        return true;
    } catch (error) {
        if (error?.status === 409) {
            return false;
        }
        throw error;
    }
}

/**
 * Reads a pending file: a workspace file the operating system asked the app to open.
 *
 * @param {string} fileId
 * @returns {Promise<File>}
 */
export async function fetchPendingFile(fileId) {
    const { data, response } = await call(
        getPendingFile({ path: { fileId }, parseAs: "blob" }),
    );
    return new File([data], fileNameOf(response, "workspace.rdfa"), {
        type: "application/zip",
    });
}

/**
 * Records that the workspace was opened from a pending file. Retries while the
 * workspace is being written to.
 *
 * @param {string} workspaceName
 * @param {string} fileId
 * @returns {Promise<void>}
 */
export async function markOpenedFrom(workspaceName, fileId) {
    await retryWhileBusy(() =>
        call(markOpenedFromPendingFile({ path: { workspaceName, fileId } })),
    );
}

/**
 * Lists the workspaces kept from the previous run, newest first.
 *
 * @returns {Promise<{id: string, workspaceName: string, savedAt: string}[]>}
 */
export async function listRecoveredWorkspaces() {
    const { data } = await call(requestRecoveredWorkspaces());
    return data;
}

/**
 * Reads the workspace file of a workspace kept from the previous run.
 *
 * @param {string} id
 * @returns {Promise<Blob | null>} `null` if the copy is gone
 */
export async function fetchRecoveredWorkspace(id) {
    try {
        const { data } = await call(
            getRecoveredWorkspace({ path: { id }, parseAs: "blob" }),
        );
        return data;
    } catch (error) {
        if (error?.status === 404) {
            return null;
        }
        throw error;
    }
}

/**
 * Records that the workspace was restored from a kept copy, so the backend removes the copy.
 * Retries while the backend does not hold the restored workspace yet.
 *
 * @param {string} workspaceName
 * @param {string} id the id of the copy
 * @returns {Promise<void>}
 */
export async function markRestoredFrom(workspaceName, id) {
    await retryWhileBusy(() =>
        call(markRestoredFromCopy({ path: { workspaceName, id } })),
    );
}

/**
 * Deletes a workspace kept from the previous run. A copy that is already gone counts as deleted.
 *
 * @param {string} id
 * @returns {Promise<void>}
 */
export async function discardRecoveredWorkspace(id) {
    try {
        await call(requestDiscardRecoveredWorkspace({ path: { id } }));
    } catch (error) {
        if (error?.status !== 404) {
            throw error;
        }
    }
}

/** An error status from the desktop backend. */
export class DesktopApiError extends Error {
    /**
     * @param {Response | undefined} response
     * @param {unknown} detail the response body
     */
    constructor(response, detail) {
        const text =
            typeof detail === "string"
                ? detail
                : (detail?.message ?? detail?.error ?? "");
        super(
            `${response?.status ?? ""} ${response?.statusText ?? ""}${text ? `: ${text}` : ""}`.trim(),
        );
        this.name = "DesktopApiError";
        /** @type {number | undefined} */
        this.status = response?.status;
    }
}
