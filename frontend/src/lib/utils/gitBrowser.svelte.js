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

import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { gitBranchRef } from "$lib/utils/gitWorkspaceImport.svelte.js";

/**
 * Loads the branches and folders to choose an export target from. A list is only offered for the
 * repository and branch it was loaded for.
 */
export class GitBrowser {
    /** The field a list is being loaded for, empty otherwise. */
    loading = $state("");
    #target;
    #pending = null;
    #branchList = $state.raw(null);
    #folderList = $state.raw(null);
    #failure = $state.raw(null);

    branches = $derived.by(() =>
        this.#branchList?.url === this.#url ? this.#branchList.branches : [],
    );
    /** The default branch, empty until the branches are loaded or if there is none. */
    defaultBranch = $derived.by(() =>
        this.#branchList?.url === this.#url
            ? this.#branchList.defaultBranch
            : "",
    );
    /** The folders of the branch, undefined until they are loaded. */
    folders = $derived.by(() =>
        this.#folderList?.url === this.#url &&
        this.#folderList.branch === this.#branch
            ? this.#folderList.folders
            : undefined,
    );

    /** Why a list could not be loaded and the field it is for, undefined without an error. */
    error = $derived.by(() =>
        this.#failure?.url === this.#url &&
        this.#failure.branch === this.#branch
            ? this.#failure
            : undefined,
    );

    /**
     * @param {() => {repositoryUrl: string, token: string, branch: string}} target returns the
     *     target as entered
     */
    constructor(target) {
        this.#target = target;
    }

    get #url() {
        return this.#target().repositoryUrl.trim();
    }

    get #branch() {
        return this.#target().branch.trim();
    }

    /**
     * Loads the branches.
     * @returns {Promise<boolean>} Whether there are branches to choose from
     */
    async loadBranches() {
        const url = this.#url;
        const listing = await this.#load("branch", (body, signal) =>
            workspaceStore.getGitBranches(body, signal),
        );
        if (!listing) return false;
        const { branches, defaultBranch } = listing;
        this.#branchList = {
            url,
            branches,
            defaultBranch: defaultBranch ?? "",
        };
        // The URL can be edited while the branches load.
        return this.branches.length > 0;
    }

    /**
     * Loads the folders of the branch, or of the default branch if there is no branch yet.
     * @returns {Promise<boolean>} Whether the folders were loaded
     */
    async loadFolders() {
        const url = this.#url;
        const branch = this.#branch;
        const previewId = uuidv4();
        const preview = await this.#load("path", (body, signal) =>
            workspaceStore.getGitPreview(
                previewId,
                { ...body, branch: gitBranchRef(branch) },
                signal,
            ),
        );
        // The export fetches the branch itself, so the server does not have to keep this one.
        void workspaceStore.releaseGitPreview(previewId);
        if (!preview) return false;
        this.#folderList = { url, branch, folders: preview.folders };
        // The URL and the branch can be edited while the folders load.
        return this.folders !== undefined;
    }

    /** Stops loading and ignores the answer. */
    stop() {
        this.#pending?.abort();
        this.#pending = null;
        this.loading = "";
        this.#failure = null;
    }

    async #load(field, request) {
        this.stop();
        this.#pending = new AbortController();
        const { signal } = this.#pending;
        this.loading = field;
        const url = this.#url;
        const branch = this.#branch;
        const body = {
            repositoryUrl: url,
            token: this.#target().token.trim(),
        };
        const { data, error } = await request(body, signal);
        if (signal.aborted) return undefined;
        this.loading = "";
        const message =
            error?.message ??
            (data.branches?.length === 0 && "This repository has no branches.");
        if (message) {
            this.#failure = { field, message, url, branch };
            return undefined;
        }
        return data;
    }
}
