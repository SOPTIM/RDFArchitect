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

import { isInvalidGitRepositoryUrl } from "$lib/models/reactive/validity-rules/validityFunctions.js";
import { graphStore } from "$lib/stores/graphStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import {
    ImportJobRunner,
    newWorkspaceNameError,
    openImportedWorkspace,
} from "./importJob.svelte.js";
import { JobState } from "./importProgress.svelte.js";

const INVALID_NAME_CHARACTERS = /[/\\?#]/g;

const RUNNING_STATES = [
    JobState.RUNNING,
    JobState.SCANNING_PREFIXES,
    JobState.AWAITING_PREFIX_RESOLUTION,
];
const FINISH_POLL_INTERVAL_MS = 250;
const FINISH_POLL_ATTEMPTS = 120;

/**
 * Suggests the name of a workspace imported from Git: the last folder of the path, or the name of
 * the repository if the path is empty.
 *
 * @param {string} repositoryUrl the clone URL of the repository
 * @param {string} path the folder in the repository
 * @returns {string} the suggested name, empty if neither gives one
 */
export function suggestedWorkspaceName(repositoryUrl, path) {
    const folder = lastSegment(path);
    const name =
        folder || lastSegment(urlPath(repositoryUrl)).replace(/\.git$/i, "");
    return name.replace(INVALID_NAME_CHARACTERS, "_").trim();
}

function lastSegment(path) {
    return (
        (path ?? "")
            .split(/[\\/]/)
            .filter(segment => segment.trim() !== "")
            .pop() ?? ""
    );
}

function urlPath(url) {
    try {
        return new URL(url.trim()).pathname;
    } catch {
        return "";
    }
}

/** Polls a job until it no longer runs, or gives up after half a minute. */
async function waitUntilFinished(workspaceName, jobId, state) {
    let current = state;
    for (
        let attempt = 0;
        attempt < FINISH_POLL_ATTEMPTS && RUNNING_STATES.includes(current);
        attempt++
    ) {
        await new Promise(resolve =>
            setTimeout(resolve, FINISH_POLL_INTERVAL_MS),
        );
        const { data } = await graphStore.getImportStatus(workspaceName, jobId);
        current = data?.state;
    }
}

/**
 * The "Workspace from Git" tab of the new workspace dialog: its fields, their checks, and the import
 * that runs once the backend has read the files. A workspace whose import is cancelled, fails or
 * imports nothing is deleted again.
 */
export class GitWorkspaceImport {
    repositoryUrl = $state("");
    branch = $state("");
    path = $state("");
    token = $state("");
    /** Names of the existing workspaces, which the new one must not take. */
    existingNames = $state([]);
    /** Why the backend refused to start the import, empty while it did not. */
    error = $state("");
    /** Set while the backend fetches the repository, before the import job runs. */
    fetching = $state(false);

    prefixResolutions = $state([]);
    prefixResolutionsValid = $state(true);
    submittingResolutions = $state(false);

    job = new ImportJobRunner(progress => {
        if (!progress.awaitingPrefixResolution) {
            this.submittingResolutions = false;
        }
    });

    #typedName = $state("");
    #nameEdited = $state(false);

    /** The name the user typed, or the suggested one until they type one. */
    get name() {
        return this.#nameEdited
            ? this.#typedName
            : suggestedWorkspaceName(this.repositoryUrl, this.path);
    }

    set name(value) {
        this.#typedName = value;
        this.#nameEdited = true;
    }

    get nameError() {
        return newWorkspaceNameError(this.name, this.existingNames);
    }

    /** Why the URL is invalid, empty while it is valid or nothing was entered yet. */
    get repositoryUrlError() {
        if (this.repositoryUrl.trim() === "") {
            return "";
        }
        const violations = isInvalidGitRepositoryUrl(this.repositoryUrl);
        return violations.length > 0 ? `URL ${violations[0]}` : "";
    }

    /** Whether a token would be sent to the Git host without encryption. */
    get sendsTokenUnencrypted() {
        return (
            this.token.trim() !== "" &&
            this.repositoryUrl.trim().toLowerCase().startsWith("http://")
        );
    }

    get canStart() {
        return (
            !this.nameError &&
            isInvalidGitRepositoryUrl(this.repositoryUrl).length === 0 &&
            !this.fetching &&
            this.job.progress === null
        );
    }

    /**
     * Empties every field and remembers the names the new workspace must not take.
     *
     * @param {string[]} existingNames names of the existing workspaces
     */
    reset(existingNames = []) {
        this.repositoryUrl = "";
        this.branch = "";
        this.path = "";
        this.token = "";
        this.#typedName = "";
        this.#nameEdited = false;
        this.existingNames = existingNames;
        this.error = "";
        this.fetching = false;
        this.prefixResolutions = [];
        this.prefixResolutionsValid = true;
        this.submittingResolutions = false;
    }

    /** Asks the backend to read the files and follows the import job it starts. */
    async start() {
        if (!this.canStart) {
            return;
        }
        const workspaceName = this.name.trim();
        this.error = "";
        this.fetching = true;
        const result = await workspaceStore.startGitImport(workspaceName, {
            repositoryUrl: this.repositoryUrl.trim(),
            branch: this.branch.trim(),
            path: this.path.trim(),
            token: this.token.trim(),
        });
        this.fetching = false;
        if (result.error || !result.data) {
            this.error =
                result.error?.message ??
                "The workspace could not be imported from Git.";
            return;
        }
        const started = { error: null, data: result.data };
        await this.job.start(workspaceName, async () => started);
    }

    /** Hands the decisions to the import; a rejected answer leaves it waiting for a new one. */
    async submitPrefixResolutions() {
        if (
            !this.job.jobId ||
            this.submittingResolutions ||
            !this.prefixResolutionsValid
        ) {
            return;
        }
        this.submittingResolutions = true;
        const { error } = await graphStore.resolvePrefixConflicts(
            this.job.workspaceName,
            this.job.jobId,
            this.prefixResolutions,
        );
        if (error) {
            this.submittingResolutions = false;
        }
    }

    cancel() {
        this.job.cancel();
    }

    /**
     * Ends the dialog's part in the import: opens the workspace if the import completed with at
     * least one schema, and deletes it otherwise. A cancelled job may still be writing, so it is
     * waited for before its workspace is deleted.
     */
    async dismiss() {
        const cancelled = this.job.progress?.cancelling ?? false;
        const jobId = this.job.jobId;
        const result = await this.job.dismiss();
        if (!result) {
            return;
        }
        if (
            !cancelled &&
            result.state === JobState.COMPLETED &&
            result.importedSchemaNames.length > 0
        ) {
            await workspaceStore.getWorkspaces(true);
            openImportedWorkspace(
                result.workspaceName,
                result.importedSchemaNames,
            );
            return;
        }
        if (jobId) {
            await waitUntilFinished(result.workspaceName, jobId, result.state);
        }
        await workspaceStore.discard(result.workspaceName);
    }
}
