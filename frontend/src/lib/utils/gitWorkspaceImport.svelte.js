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
 * Collects the repository, branch, folder and workspace name before starting the import job.
 */
export class GitWorkspaceImport {
    step = $state("repository");
    branches = $state.raw([]);
    defaultBranch = $state("");
    #pending = $state.raw(null);
    starting = $derived(this.#pending !== null);
    repositoryUrl = $state("");
    /** The repository the branch and the folder were entered for. */
    #confirmedUrl = "";
    branch = $state("");
    path = $state("");
    token = $state("");
    /** Names of the existing workspaces, which the new one must not take. */
    existingNames = $state([]);
    /** Why the import could not start or could not read the repository, empty otherwise. */
    error = $state("");
    job = new ImportJobRunner(progress => this.#showReadError(progress));
    #typedName = $state(null);

    /** The name the user typed, or the suggested one until they type one. */
    get name() {
        return (
            this.#typedName ??
            workspaceNameFromGit(this.repositoryUrl, this.path)
        );
    }

    set name(value) {
        this.#typedName = value;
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

    validBranch = $derived(this.branches.includes(this.branch));

    // A short branch name can itself start with refs/heads/.
    get branchRef() {
        return this.branch ? `refs/heads/${this.branch}` : "";
    }

    get normalizedPath() {
        return this.path.trim().replace(/^\/+|\/+$/g, "");
    }

    get canContinue() {
        if (this.starting) return false;
        if (this.step === "repository")
            return !!this.repositoryUrl.trim() && !this.repositoryUrlError;
        if (this.step === "branch") return this.validBranch;
        return this.step !== "name" || this.canStart;
    }

    /**
     * Reopens a completed step.
     * @param {"repository" | "branch" | "folder"} step the step to edit
     */
    edit(step) {
        this.#pending?.abort();
        this.#pending = null;
        this.error = "";
        this.step = step;
        if (step === "repository") {
            this.branches = [];
            this.defaultBranch = "";
        }
    }

    /**
     * Confirms the current step.
     * @returns {Promise<void>}
     */
    async next() {
        if (!this.canContinue) return;
        if (this.step === "name") return this.start();
        if (this.step === "folder") {
            this.step = "name";
            return;
        }
        if (this.step === "branch") {
            this.step = "folder";
            return;
        }
        const { signal } = this.#beginRequest();
        const body = {
            repositoryUrl: this.repositoryUrl.trim(),
            token: this.token.trim(),
        };
        const result = await workspaceStore.getGitBranches(body, signal);
        if (signal.aborted) return;
        this.#pending = null;
        if (result.error) {
            this.error = result.error.message;
        } else {
            this.#confirmRepository();
            this.#showBranches(result.data);
        }
    }

    /** Clears the branch and the folder if they were entered for another repository. */
    #confirmRepository() {
        const url = this.repositoryUrl.trim();
        if (url !== this.#confirmedUrl) {
            this.branch = "";
            this.path = "";
            this.#confirmedUrl = url;
        }
    }

    #beginRequest() {
        this.error = "";
        this.#pending = new AbortController();
        return this.#pending;
    }

    #showBranches({ branches, defaultBranch }) {
        if (!branches.length) {
            this.error = "This repository has no branches.";
            return;
        }
        this.step = "branch";
        this.defaultBranch = defaultBranch ?? "";
        this.branches = defaultBranch
            ? [...new Set([defaultBranch, ...branches])]
            : branches;
        if (!branches.includes(this.branch)) this.branch = this.defaultBranch;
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
        this.edit("repository");
        this.repositoryUrl = "";
        this.#confirmedUrl = "";
        this.branch = "";
        this.path = "";
        this.token = "";
        this.#typedName = null;
        this.existingNames = existingNames;
    }

    /**
     * Starts the import job, which reads the repository, and follows it. A job that starts after
     * the dialog was closed or reset is cancelled, since nobody follows it any more.
     */
    async start() {
        if (!this.canStart) {
            return;
        }
        const { signal } = this.#beginRequest();
        const workspaceName = this.name.trim();
        pendingRequest.active = true;
        let result;
        try {
            result = await workspaceStore.startGitImport(workspaceName, {
                repositoryUrl: this.repositoryUrl.trim(),
                branch: this.branchRef,
                path: this.path.trim(),
                token: this.token.trim(),
            });
            if (signal.aborted) {
                if (result.data) {
                    await graphStore.cancelImport(
                        workspaceName,
                        result.data.jobId,
                    );
                }
                return;
            }
        } finally {
            if (!signal.aborted) this.#pending = null;
            pendingRequest.active = false;
        }
        if (result.error || !result.data) {
            this.error =
                result.error?.message ??
                "The workspace could not be imported from Git.";
            return;
        }
        await this.job.start(workspaceName, async () => result);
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
