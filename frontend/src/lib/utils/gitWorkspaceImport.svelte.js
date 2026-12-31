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

import { v4 as uuidv4 } from "uuid";

import { isInvalidGitRepositoryUrl } from "$lib/models/reactive/validity-rules/validityFunctions.js";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { sendsTokenUnencrypted } from "$lib/utils/gitToken.js";

import { workspaceArchiveMediaType } from "./fileUtils";
import {
    ImportJobRunner,
    newWorkspaceNameError,
    openImportedWorkspace,
} from "./importJob.svelte.js";
import { JobState, OutcomeKind } from "./importProgress.svelte.js";
import { workspaceNameFromGit } from "./workspaceName.js";

/** The problem the backend reports for a branch with too many paths to list. */
const PREVIEW_TOO_LARGE = "PREVIEW_TOO_LARGE";

/**
 * Set from a request until its job is followed or cancelled. Unlike `starting` it survives a reset
 * and is shared by all dialogs, so that no dialog can start a second import while one is pending.
 */
const pendingRequest = $state({ active: false });

/**
 * Lists saved workspaces in a Git folder. Plain ZIP archives hold schema files.
 * @param {{files: string[]}} folder the folder in the branch preview
 * @returns {string[]} the workspace filenames
 */
export function workspaceFilesIn(folder) {
    return folder.files.filter(name =>
        name.toLowerCase().endsWith(workspaceArchiveMediaType.fileExtension),
    );
}

/**
 * Returns the full ref of a branch. The name of a branch can start with "refs/heads/" itself.
 * @param {string} branch the name of the branch, empty for the default branch
 * @returns {string} the ref, empty for the default branch
 */
export function gitBranchRef(branch) {
    return branch ? `refs/heads/${branch}` : "";
}

/**
 * Removes surrounding spaces and slashes from a folder path as entered.
 * @param {string} path - The path as entered
 * @returns {string} The path as Git lists it, empty for the repository root
 */
export function normalizeGitPath(path) {
    return path.trim().replace(/^\/+|\/+$/g, "");
}

/**
 * Lists branches, previews the selected revision and starts an import of one folder.
 * The folder and name steps share the same preview. A branch that is too large for a preview is
 * imported directly from a typed folder path.
 */
export class GitWorkspaceImport {
    branches = $state.raw([]);
    defaultBranch = $state("");
    preview = $state.raw(null);
    /** Whether the branch is too large for a preview and the folder has to be typed. */
    withoutPreview = $state(false);
    #previewId = null;
    #folderConfirmed = $state(false);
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
    job = new ImportJobRunner(progress => this.#handleStatus(progress));
    #typedName = $state(null);

    get step() {
        if (this.preview || this.withoutPreview)
            return this.#folderConfirmed ? "name" : "folder";
        return this.branches.length ? "branch" : "repository";
    }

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
        return sendsTokenUnencrypted(this.repositoryUrl, this.token);
    }

    validBranch = $derived(this.branches.includes(this.branch));

    // A short branch name can itself start with refs/heads/.
    get branchRef() {
        return gitBranchRef(this.branch);
    }

    get normalizedPath() {
        return normalizeGitPath(this.path);
    }

    selectedFolder = $derived.by(() => {
        const folders = this.preview?.folders;
        if (!folders) return undefined;
        // A selected Git folder can have leading or trailing spaces.
        const exact = this.path.replace(/^\/+|\/+$/g, "");
        const normalized = this.normalizedPath;
        return (
            folders.find(folder => folder.path === exact) ??
            folders.find(folder => folder.path === normalized) ??
            this.#onlyFolderIgnoringCase(folders, normalized)
        );
    });

    workspaceFiles = $derived(
        this.selectedFolder ? workspaceFilesIn(this.selectedFolder) : [],
    );
    folderError = $derived(
        this.workspaceFiles.length > 1
            ? "This folder contains multiple .rdfa files. Choose a folder with at most one workspace file."
            : "",
    );

    #onlyFolderIgnoringCase(folders, path) {
        const matches = folders.filter(
            folder => folder.path.toLowerCase() === path.toLowerCase(),
        );
        return matches.length === 1 ? matches[0] : undefined;
    }

    get canContinue() {
        if (this.starting) return false;
        if (this.step === "repository")
            return !!this.repositoryUrl.trim() && !this.repositoryUrlError;
        if (this.step === "branch") return this.validBranch;
        if (this.step === "folder")
            return (
                this.withoutPreview ||
                (!!this.selectedFolder?.files.length && !this.folderError)
            );
        return this.canStart;
    }

    /**
     * Reopens a completed step. Editing the repository or branch releases the preview.
     * @param {"repository" | "branch" | "folder"} step the step to edit
     */
    edit(step) {
        this.#pending?.abort();
        this.#pending = null;
        this.error = "";
        this.#folderConfirmed = false;
        if (step === "folder") return;
        this.preview = null;
        this.withoutPreview = false;
        if (this.#previewId) {
            void workspaceStore.releaseGitPreview(this.#previewId);
            this.#previewId = null;
        }
        if (step === "repository") {
            this.branches = [];
            this.defaultBranch = "";
        }
    }

    /**
     * Confirms the current step and ignores responses after cancellation.
     * @returns {Promise<void>}
     */
    async next() {
        if (!this.canContinue) return;
        if (this.step === "name") return this.start();
        if (this.step === "folder") {
            this.path = this.withoutPreview
                ? this.normalizedPath
                : this.selectedFolder.path;
            this.#folderConfirmed = true;
            return;
        }

        const { signal } = this.#beginRequest();
        const body = {
            repositoryUrl: this.repositoryUrl.trim(),
            token: this.token.trim(),
        };
        const listing = this.step === "repository";
        if (!listing) this.#previewId = uuidv4();
        const result = listing
            ? await workspaceStore.getGitBranches(body, signal)
            : await workspaceStore.getGitPreview(
                  this.#previewId,
                  { ...body, branch: this.branchRef },
                  signal,
              );
        if (signal.aborted) return;
        this.#pending = null;
        if (result.error?.problem === PREVIEW_TOO_LARGE) {
            this.#previewId = null;
            this.withoutPreview = true;
        } else if (result.error) {
            this.edit(this.step);
            this.error = result.error.message;
        } else if (listing) {
            this.#confirmRepository();
            this.#showBranches(result.data);
        } else {
            this.preview = result.data;
            if (!this.selectedFolder?.files.length) {
                const candidates = this.preview.folders.filter(
                    folder => folder.files.length,
                );
                this.path = candidates.length === 1 ? candidates[0].path : "";
            }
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
        this.defaultBranch = defaultBranch ?? "";
        this.branches = defaultBranch
            ? [...new Set([defaultBranch, ...branches])]
            : branches;
        if (!branches.includes(this.branch)) this.branch = this.defaultBranch;
    }

    get canStart() {
        return (
            !this.folderError &&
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

    /** Follows the import from the start request so cancellation can wait for the job ID. */
    async start() {
        if (!this.canStart) {
            return;
        }
        this.error = "";
        const workspaceName = this.name.trim();
        pendingRequest.active = true;
        try {
            const request = {
                repositoryUrl: this.repositoryUrl.trim(),
                branch: this.branchRef,
                path: this.path,
                previewId: this.#previewId ?? undefined,
                token: this.withoutPreview ? this.token.trim() : undefined,
            };
            await this.job.start(workspaceName, () => {
                // Git files are already on the server. There is no upload to abort.
                this.job.progress.uploaded();
                return workspaceStore.startGitImport(workspaceName, request);
            });
        } finally {
            pendingRequest.active = false;
        }
        if (this.job.progress?.jobState === JobState.FAILED) {
            this.error = this.job.progress.errorMessage;
            await this.job.dismiss();
        }
    }

    /**
     * Forgets a consumed preview or returns to the form if reading the repository failed.
     *
     * @param {import("./importProgress.svelte.js").ImportProgress} progress the polled status
     */
    #handleStatus(progress) {
        if (
            progress.files.length ||
            progress.problems.length ||
            progress.jobState === JobState.COMPLETED
        ) {
            this.#previewId = null;
            return;
        }
        if (progress.jobState !== JobState.FAILED) return;
        if (this.withoutPreview) this.edit("folder");
        else if (this.#previewId) this.edit("branch");
        this.error =
            progress.errorMessage ??
            "The workspace could not be imported from Git.";
        void this.job.dismiss();
    }

    /**
     * Opens a completed import. A saved workspace can be empty, while a schema import
     * keeps the workspace only if it imported at least one schema.
     */
    async dismiss() {
        const result = await this.job.dismiss();
        if (
            result?.state === JobState.COMPLETED &&
            (result.outcomeKind === OutcomeKind.WORKSPACE_IMPORTED ||
                result.importedSchemaNames.length > 0)
        ) {
            await workspaceStore.getWorkspaces(true);
            openImportedWorkspace(
                result.workspaceName,
                result.importedSchemaNames,
            );
        }
    }
}
