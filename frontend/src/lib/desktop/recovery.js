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

import { graphStore } from "$lib/stores/graphStore.ts";
import { workspaceArchiveMediaType } from "$lib/utils/fileUtils";
import { openImportedWorkspace } from "$lib/utils/importJob.svelte.js";
import { JobState } from "$lib/utils/importProgress.svelte.js";
import { ImportStatusPoller } from "$lib/utils/importStatusPoller.js";

import { fetchRecoveredWorkspace, markRestoredFrom } from "./desktopApi.js";

const FINISHED = new Set([
    JobState.COMPLETED,
    JobState.CANCELLED,
    JobState.FAILED,
]);

/**
 * Returns a name for the restored workspace that no existing workspace has.
 *
 * @param {string} workspaceName the name the workspace had
 * @param {string[]} existingNames the names of the existing workspaces
 * @returns {string}
 */
export function restoredName(workspaceName, existingNames) {
    const taken = new Set(existingNames);
    if (!taken.has(workspaceName)) {
        return workspaceName;
    }
    for (let n = 1; ; n++) {
        const candidate =
            n === 1
                ? `${workspaceName} (recovered)`
                : `${workspaceName} (recovered ${n})`;
        if (!taken.has(candidate)) {
            return candidate;
        }
    }
}

/**
 * Imports a workspace kept from the previous run as a new, unsaved workspace and lets the backend
 * remove the copy. A copy that cannot be removed is offered again at the next start.
 *
 * @param {{id: string, workspaceName: string}} recovered
 * @param {string[]} existingNames the names of the existing workspaces
 * @returns {Promise<string>} the name of the restored workspace
 * @throws {RecoveredWorkspaceGoneError} if the copy was restored or discarded in another window
 */
export async function restoreRecoveredWorkspace(recovered, existingNames) {
    const content = await fetchRecoveredWorkspace(recovered.id);
    if (!content) {
        throw new RecoveredWorkspaceGoneError();
    }
    const name = restoredName(recovered.workspaceName, existingNames);
    const file = new File(
        [content],
        `${name}${workspaceArchiveMediaType.fileExtension}`,
        { type: workspaceArchiveMediaType.mimeType },
    );

    const started = await graphStore.startWorkspaceImport(name, file);
    if (started.error || !started.data) {
        throw started.error ?? new Error("The import could not be started.");
    }
    const status = await awaitImport(name, started.data.jobId);
    if (status.state !== JobState.COMPLETED) {
        throw new Error(
            status.errorMessage ??
                status.problems?.join(" ") ??
                `The import ended as ${status.state.toLowerCase()}.`,
        );
    }
    openImportedWorkspace(name, status.importedSchemaNames ?? []);
    try {
        await markRestoredFrom(name, recovered.id);
    } catch (error) {
        console.warn(
            `[recovery] Restored "${name}", but could not remove its copy`,
            error,
        );
    }
    return name;
}

/**
 * Follows the import job until it ends. Cancels a job that waits for a prefix decision: nobody is
 * there to answer it.
 */
function awaitImport(workspaceName, jobId) {
    return new Promise((resolve, reject) => {
        const failWith = message => {
            void graphStore.cancelImport(workspaceName, jobId);
            reject(new Error(message));
        };
        const tracker = {
            finished: false,
            apply(status) {
                if (status.state === JobState.AWAITING_PREFIX_RESOLUTION) {
                    this.finished = true;
                    failWith("The import asked about namespace prefixes.");
                } else if (FINISHED.has(status.state)) {
                    this.finished = true;
                    resolve(status);
                }
            },
            fail: failWith,
        };
        new ImportStatusPoller().follow(
            () => graphStore.getImportStatus(workspaceName, jobId),
            tracker,
        );
    });
}

/** Thrown when a kept workspace was restored or discarded in another window. */
export class RecoveredWorkspaceGoneError extends Error {
    constructor() {
        super("The kept workspace is gone.");
        this.name = "RecoveredWorkspaceGoneError";
    }
}
