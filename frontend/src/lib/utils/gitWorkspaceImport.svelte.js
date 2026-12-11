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

/**
 * The "Workspace from Git" tab of the new workspace dialog: its fields, their checks, and the import
 * that runs once the backend has read the files.
 */
export class GitWorkspaceImport {
    name = $state("");
    repositoryUrl = $state("");
    branch = $state("");
    path = $state("");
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

    get canStart() {
        return (
            !this.nameError &&
            isInvalidGitRepositoryUrl(this.repositoryUrl).length === 0 &&
            this.branch.trim() !== "" &&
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
        this.name = "";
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
     * Ends the dialog's part in the import and opens what it imported: a cancelled import keeps
     * the graphs it already wrote, as the RDFS import does.
     */
    async dismiss() {
        const result = await this.job.dismiss();
        if (result && result.importedSchemaNames.length > 0) {
            await workspaceStore.getWorkspaces(true);
            openImportedWorkspace(
                result.workspaceName,
                result.importedSchemaNames,
            );
        }
    }
}
