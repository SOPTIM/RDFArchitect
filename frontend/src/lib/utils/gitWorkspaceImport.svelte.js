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
import { workspaceNameFromGit } from "./workspaceName.js";

/**
 * Set from a request until its job is followed or cancelled. Unlike `starting` it survives a reset
 * and is shared by all dialogs, so that no dialog can start a second import while one is pending.
 */
const pendingRequest = $state({ active: false });

/**
 * The "Workspace from Git" tab of the new workspace dialog: its fields, their checks, and the import
 * job, which reads the repository first and then imports the files. The backend deletes the
 * workspace again if its import is cancelled, fails or imports nothing.
 */
export class GitWorkspaceImport {
    repositoryUrl = $state("");
    branch = $state("");
    path = $state("");
    token = $state("");
    /** Names of the existing workspaces, which the new one must not take. */
    existingNames = $state([]);
    /** Why the import could not start or could not read the repository, empty otherwise. */
    error = $state("");
    /** Set while the request that starts the import job is on its way. */
    starting = $state(false);

    job = new ImportJobRunner(progress => this.#showReadError(progress));

    /** Counts the resets, so that a start can tell that the dialog was closed while it fetched. */
    #resets = 0;

    #typedName = $state("");
    #nameEdited = $state(false);

    /** The name the user typed, or the suggested one until they type one. */
    get name() {
        return this.#nameEdited
            ? this.#typedName
            : workspaceNameFromGit(this.repositoryUrl, this.path);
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
            !this.starting &&
            !pendingRequest.active &&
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
        this.#typedName = "";
        this.#nameEdited = false;
        this.existingNames = existingNames;
        this.error = "";
        this.starting = false;
    }

    /**
     * Starts the import job, which reads the repository, and follows it. A job that starts after
     * the dialog was closed or reset is cancelled, since nobody follows it any more.
     */
    async start() {
        if (!this.canStart) {
            return;
        }
        const resets = this.#resets;
        const workspaceName = this.name.trim();
        this.error = "";
        this.starting = true;
        pendingRequest.active = true;
        let result;
        try {
            result = await workspaceStore.startGitImport(workspaceName, {
                repositoryUrl: this.repositoryUrl.trim(),
                branch: this.branch.trim(),
                path: this.path.trim(),
                token: this.token.trim(),
            });
            if (resets !== this.#resets) {
                if (result.data) {
                    await graphStore.cancelImport(
                        workspaceName,
                        result.data.jobId,
                    );
                }
                return;
            }
        } finally {
            pendingRequest.active = false;
        }
        this.starting = false;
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
     * Goes back to the form with the error when the job failed before it planned any file, i.e.
     * while it read the repository, so that the fields can be corrected.
     *
     * @param {import("./importProgress.svelte.js").ImportProgress} progress the polled status
     */
    #showReadError(progress) {
        if (
            progress.jobState !== JobState.FAILED ||
            progress.files.length > 0
        ) {
            return;
        }
        this.error =
            progress.errorMessage ??
            "The workspace could not be imported from Git.";
        void this.job.dismiss();
    }

    /**
     * Ends the dialog's part in the import and opens the workspace if the import completed with at
     * least one schema or constraints file. Otherwise the backend has deleted it.
     */
    async dismiss() {
        const result = await this.job.dismiss();
        if (
            result?.state === JobState.COMPLETED &&
            (result.importedSchemaNames.length > 0 ||
                result.importedConstraintsFileNames.length > 0)
        ) {
            await workspaceStore.getWorkspaces(true);
            openImportedWorkspace(
                result.workspaceName,
                result.importedSchemaNames,
            );
        }
    }
}
