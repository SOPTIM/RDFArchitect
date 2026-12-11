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

/**
 * The "Workspace from Git" tab of the new workspace dialog: its fields, their checks, and the import
 * that runs once the backend has read the files. The backend deletes the workspace again if its
 * import is cancelled, fails or imports nothing.
 */
export class GitWorkspaceImport {
    name = $state("");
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

    job = new ImportJobRunner();

    /** Counts the resets, so that a start can tell that the dialog was closed while it fetched. */
    #resets = 0;
    /**
     * Set from the request until its job is followed or cancelled. Unlike `fetching` it survives a
     * reset, so that a reopened dialog cannot start a second import while the first is pending.
     */
    #requestPending = $state(false);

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
            !this.#requestPending &&
            this.job.progress === null
        );
    }

    /**
     * Empties every field and remembers the names the new workspace must not take.
     *
     * @param {string[]} existingNames names of the existing workspaces
     */
    reset(existingNames = []) {
        this.#resets++;
        this.repositoryUrl = "";
        this.branch = "";
        this.path = "";
        this.token = "";
        this.name = "";
        this.existingNames = existingNames;
        this.error = "";
        this.fetching = false;
    }

    /**
     * Asks the backend to read the files and follows the import job it starts. A job that starts
     * after the dialog was closed or reset is cancelled, since nobody follows it any more.
     */
    async start() {
        if (!this.canStart) {
            return;
        }
        const resets = this.#resets;
        const workspaceName = this.name.trim();
        this.error = "";
        this.fetching = true;
        this.#requestPending = true;
        const result = await workspaceStore.startGitImport(workspaceName, {
            repositoryUrl: this.repositoryUrl.trim(),
            branch: this.branch.trim(),
            path: this.path.trim(),
            token: this.token.trim(),
        });
        if (resets !== this.#resets) {
            if (result.data) {
                await graphStore.cancelImport(workspaceName, result.data.jobId);
            }
            this.#requestPending = false;
            return;
        }
        this.fetching = false;
        this.#requestPending = false;
        if (result.error || !result.data) {
            this.error =
                result.error?.message ??
                "The workspace could not be imported from Git.";
            return;
        }
        const started = { error: null, data: result.data };
        await this.job.start(workspaceName, async () => started);
    }

    /**
     * Ends the dialog's part in the import and opens the workspace if the import completed with at
     * least one schema. Otherwise the backend has deleted it.
     */
    async dismiss() {
        const result = await this.job.dismiss();
        if (
            result?.state === JobState.COMPLETED &&
            result.importedSchemaNames.length > 0
        ) {
            await workspaceStore.getWorkspaces(true);
            openImportedWorkspace(
                result.workspaceName,
                result.importedSchemaNames,
            );
        }
    }
}
