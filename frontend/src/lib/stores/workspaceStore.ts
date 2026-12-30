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

import { writable } from "svelte/store";

import {
    listDatasets,
    listAvailableNamespaces,
    type AvailableNamespaceDto,
    deleteDataset,
    type NamespaceDto,
    replaceNamespaces,
    enableEditing,
    disableEditing,
    createDataset,
    renameDataset,
    importWorkspaceFromGit,
    exportWorkspaceToGit,
    listGitBranches,
    previewGitBranch,
    discardGitPreview,
    type GitBrowseRequestDto,
    type GitPreviewRequestDto,
    type GitImportRequestDto,
    type GitExportRequestDto,
    type GitExportResultDto,
    type GitLinkDto,
} from "../api/generated";
import { toastStore } from "../eventhandling/toastStore.svelte.js";
import { loadSlot } from "./storeHelpers";
import { describeError } from "./storeLogging";
import { type AsyncSlot, type Result, createEmptySlot } from "./storeTypes";

export type WorkspaceInfo = {
    label: string;
    readOnly: boolean | null;
    namespaces: NamespaceDto[];
    /** Where the workspace was last imported from or exported to in Git, if it was. */
    git?: GitLinkDto;
};

type WorkspacesState = AsyncSlot<WorkspaceInfo[]>;

const LOG_PREFIX = "[workspaceStore]";
const GIT_IMPORT_FAILED = "The workspace could not be imported from Git.";
export const workspaceStore = createWorkspaceStore();

function createWorkspaceStore() {
    const store = writable<WorkspacesState>(createEmptySlot<WorkspaceInfo[]>());
    const { subscribe, update } = store;

    // ----- Load -----

    async function getWorkspaces(
        force = false,
    ): Promise<WorkspaceInfo[] | null> {
        return loadSlot(
            store,
            s => s,
            (s, patch) => ({ ...s, ...patch }),
            async () => {
                const { data, error } = await listDatasets();
                if (error) return { error };
                const mapped: WorkspaceInfo[] = (data ?? []).map(workspace => ({
                    label: workspace.name ?? "",
                    readOnly: workspace.readOnly ?? null,
                    namespaces: workspace.namespaces ?? [],
                    git: workspace.git,
                }));
                return { data: mapped };
            },
            LOG_PREFIX,
            "workspaces",
            force,
        );
    }

    // ----- Getters -----

    async function isReadOnly(workspaceName: string): Promise<boolean | null> {
        const workspaces = await getWorkspaces();
        const workspace = (workspaces ?? []).find(
            d => d.label === workspaceName,
        );
        if (!workspace) return null;
        return workspace.readOnly;
    }

    /**
     * Returns where a workspace was last imported from or exported to in Git.
     * @param {string} workspaceName - The workspace to look up
     * @returns {Promise<GitLinkDto | null>} The Git link, or null if the workspace was neither imported from nor exported to Git
     */
    async function getGitLink(
        workspaceName: string,
    ): Promise<GitLinkDto | null> {
        const workspaces = await getWorkspaces();
        const workspace = (workspaces ?? []).find(
            d => d.label === workspaceName,
        );
        return workspace?.git ?? null;
    }

    async function getNamespaces(
        workspaceName: string,
    ): Promise<NamespaceDto[]> {
        const workspaces = await getWorkspaces();
        const workspace = (workspaces ?? []).find(
            d => d.label === workspaceName,
        );
        if (!workspace) return [];
        return workspace.namespaces;
    }

    /**
     * Fetches the namespaces the schemas of a workspace use or the application configures,
     * with or without a defined prefix. Not cached, because every schema change can change them.
     * @param {string} workspaceName - The workspace to inspect
     * @param {string} [schemaName] - The schema to inspect, all schemas of the workspace if left out
     * @returns {Promise<AvailableNamespaceDto[]>} The namespaces sorted by IRI, or an empty list if the request fails
     */
    async function getAvailableNamespaces(
        workspaceName: string,
        schemaName?: string,
    ): Promise<AvailableNamespaceDto[]> {
        const { data, error } = await listAvailableNamespaces({
            path: { workspaceName },
            ...(schemaName ? { query: { schemaName } } : {}),
        });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not load available namespaces for "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                "Loading failed",
                `Could not load the namespaces used in "${workspaceName}".`,
            );
            return [];
        }

        return data ?? [];
    }

    /**
     * Fetches the namespaces a namespace selection offers: those with a prefix, followed by the
     * namespaces the schemas use without one, with an empty prefix.
     * @param {string} workspaceName - The workspace to inspect
     * @returns {Promise<NamespaceDto[]>} The namespaces with a prefix, then those without, or an empty list without a workspace
     */
    async function getSelectableNamespaces(
        workspaceName: string | null,
    ): Promise<NamespaceDto[]> {
        if (!workspaceName) {
            return [];
        }
        const [withPrefix, available] = await Promise.all([
            getNamespaces(workspaceName),
            getAvailableNamespaces(workspaceName),
        ]);
        const prefixedUris = new Set(
            withPrefix.map(namespace => namespace.uri),
        );
        const withoutPrefix = available
            .filter(
                namespace => namespace.iri && !prefixedUris.has(namespace.iri),
            )
            .map(namespace => ({ prefix: "", uri: namespace.iri }));
        return [...withPrefix, ...withoutPrefix];
    }

    // ----- Mutations -----

    async function create(workspaceName: string): Promise<Result> {
        console.log(`${LOG_PREFIX} Creating workspace "${workspaceName}"`);

        const { error } = await createDataset({
            path: { workspaceName: workspaceName },
        });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not create workspace "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                "Create failed",
                `Could not create workspace "${workspaceName}".`,
            );
            return { error };
        }

        update(s => ({
            ...s,
            data: [
                ...(s.data ?? []),
                { label: workspaceName, readOnly: false, namespaces: [] },
            ],
        }));

        console.log(`${LOG_PREFIX} Created workspace "${workspaceName}"`);
        toastStore.success(
            "Workspace created",
            `"${workspaceName}" was created.`,
        );

        return { error: null };
    }

    async function rename(
        workspaceName: string,
        newWorkspaceName: string,
    ): Promise<Result> {
        console.log(`${LOG_PREFIX} Renaming workspace "${workspaceName}"`);

        const { error } = await renameDataset({
            path: { workspaceName: workspaceName },
            query: { newWorkspaceName: newWorkspaceName },
        });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not rename workspace "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                "Rename failed",
                `Could not rename workspace "${workspaceName}".`,
            );
            return { error };
        }

        update(s => ({
            ...s,
            data:
                s.data?.map(d =>
                    d.label === workspaceName
                        ? { ...d, label: newWorkspaceName }
                        : d,
                ) ?? null,
        }));

        console.log(`${LOG_PREFIX} Renamed workspace "${workspaceName}"`);
        toastStore.success(
            "Workspace renamed",
            `"${workspaceName}" is now "${newWorkspaceName}".`,
        );

        return { error: null };
    }

    async function remove(workspaceName: string): Promise<Result> {
        console.log(`${LOG_PREFIX} Deleting workspace "${workspaceName}"`);

        const { error } = await deleteDataset({
            path: { workspaceName: workspaceName },
        });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not delete workspace "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                "Delete failed",
                `Could not delete workspace "${workspaceName}".`,
            );
            return { error };
        }

        update(s => ({
            ...s,
            data: s.data?.filter(d => d.label !== workspaceName) ?? null,
        }));

        console.log(`${LOG_PREFIX} Deleted workspace "${workspaceName}"`);
        toastStore.success(
            "Workspace deleted",
            `"${workspaceName}" was deleted.`,
        );

        return { error: null };
    }

    async function saveNamespaces(
        workspaceName: string,
        namespaces: NamespaceDto[],
    ): Promise<Result> {
        console.log(
            `${LOG_PREFIX} Saving ${namespaces.length} namespace(s) for "${workspaceName}"`,
        );

        const { error } = await replaceNamespaces({
            path: { workspaceName: workspaceName },
            body: namespaces,
        });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not save namespaces for "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                "Save failed",
                `Could not save namespaces for "${workspaceName}".`,
            );
            return { error };
        }

        update(s => ({
            ...s,
            data:
                s.data?.map(d =>
                    d.label === workspaceName ? { ...d, namespaces } : d,
                ) ?? null,
        }));

        console.log(`${LOG_PREFIX} Saved namespaces for "${workspaceName}"`);
        toastStore.success(
            "Namespaces saved",
            `Namespaces for "${workspaceName}" were updated.`,
        );

        return { error: null };
    }

    async function updateReadonly(
        workspaceName: string,
        readOnly: boolean,
    ): Promise<Result> {
        console.log(
            `${LOG_PREFIX} Setting readOnly=${readOnly} for "${workspaceName}"`,
        );

        const { error } = readOnly
            ? await disableEditing({ path: { workspaceName: workspaceName } })
            : await enableEditing({ path: { workspaceName: workspaceName } });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not update readOnly flag for "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                readOnly
                    ? "Could not disable editing"
                    : "Could not enable editing",
                readOnly
                    ? `Workspace "${workspaceName}" remains editable.`
                    : `Workspace "${workspaceName}" remains read-only.`,
            );
            return { error };
        }

        update(s => ({
            ...s,
            data:
                s.data?.map(d =>
                    d.label === workspaceName ? { ...d, readOnly } : d,
                ) ?? null,
        }));

        console.log(
            `${LOG_PREFIX} Updated readOnly=${readOnly} for "${workspaceName}"`,
        );
        toastStore.success(
            readOnly ? "Editing disabled" : "Editing enabled",
            `"${workspaceName}" is now ${readOnly ? "read-only" : "editable"}.`,
        );

        return { error: null };
    }

    // ----- Invalidation -----

    function invalidate() {
        update(s => ({
            ...s,
            data: null,
            fetchedAt: null,
            pending: null,
        }));
    }

    async function gitResult<T>(
        request: Promise<{ data?: T; error?: unknown; response?: Response }>,
        fallbackMessage: string,
    ): Promise<Result<T>> {
        try {
            const { data, error, response } = await request;
            if (data && !error) return { data, error: null };
            const details = error as {
                problem?: string;
                divergedFiles?: string[];
                reformattedFiles?: string[];
                reformattedUnchangedFiles?: string[];
                licenseTextFound?: boolean;
            };
            return {
                error: Object.assign(
                    new Error(
                        gitErrorMessage(
                            error,
                            response?.status,
                            fallbackMessage,
                        ),
                    ),
                    {
                        problem: details?.problem,
                        divergedFiles: details?.divergedFiles,
                        reformattedFiles: details?.reformattedFiles,
                        reformattedUnchangedFiles:
                            details?.reformattedUnchangedFiles,
                        licenseTextFound: details?.licenseTextFound,
                    },
                ),
            };
        } catch {
            return {
                error: new Error("The RDFArchitect backend cannot be reached."),
            };
        }
    }

    function getGitBranches(body: GitBrowseRequestDto, signal: AbortSignal) {
        return gitResult(
            listGitBranches({ body, signal }),
            "The branches could not be loaded.",
        );
    }

    function getGitPreview(
        previewId: string,
        body: GitPreviewRequestDto,
        signal: AbortSignal,
    ) {
        return gitResult(
            previewGitBranch({ path: { previewId }, body, signal }),
            "The folders could not be loaded.",
        );
    }

    async function releaseGitPreview(previewId: string) {
        try {
            await discardGitPreview({ path: { previewId } });
        } catch {
            // The server expires abandoned previews even if the connection is lost.
        }
    }

    /**
     * Starts importing a saved workspace or schema files from a Git folder.
     * A preview identifies the fetched revision. The dialog displays returned errors
     * next to its fields.
     * @param {string} workspaceName - The name of the new workspace
     * @param {GitImportRequestDto} request - Repository URL, branch, folder and preview ID or token
     * @returns {Promise<Result<{jobId: string}>>} The id of the import job, or the error with a message for the user
     */
    async function startGitImport(
        workspaceName: string,
        request: GitImportRequestDto,
    ): Promise<Result<{ jobId: string }>> {
        console.log(
            `${LOG_PREFIX} Starting the import of workspace "${workspaceName}" from Git`,
        );
        const { data, error } = await gitResult(
            importWorkspaceFromGit({ path: { workspaceName }, body: request }),
            GIT_IMPORT_FAILED,
        );
        if (data?.jobId) return { error: null, data: { jobId: data.jobId } };
        const failure = error ?? new Error(GIT_IMPORT_FAILED);
        console.error(
            `${LOG_PREFIX} Could not import "${workspaceName}" from Git:`,
            failure,
        );
        return { error: failure };
    }

    /**
     * Commits a workspace as workspace file and RDFS files to a branch of a Git repository and pushes it. Errors
     * are returned, not shown as a toast, so that the dialog can show them next to its fields.
     * @param {string} workspaceName - The workspace to export
     * @param {GitExportRequestDto} request - Repository URL, branch, folder, file name, commit message, author and token
     * @returns {Promise<Result<GitExportResultDto>>} The commit, the written RDFS files and notices, or the error with a message for the user
     */
    async function exportToGit(
        workspaceName: string,
        request: GitExportRequestDto,
    ): Promise<Result<GitExportResultDto>> {
        const result = await gitResult(
            exportWorkspaceToGit({ path: { workspaceName }, body: request }),
            "The workspace could not be exported to Git.",
        );
        if (!result.error) await getWorkspaces(true);
        return result;
    }

    return {
        subscribe,
        getWorkspaces,
        create,
        rename,
        remove,
        isReadOnly,
        getGitLink,
        updateReadonly,
        invalidate,
        getNamespaces,
        getAvailableNamespaces,
        getSelectableNamespaces,
        saveNamespaces,
        getGitBranches,
        getGitPreview,
        releaseGitPreview,
        startGitImport,
        exportToGit,
    };
}

/**
 * The message of a refused Git request. Problems of the Git import and conflicts carry a message for
 * the user in `detail`; other answers, e.g. a 404 from a server without the Git import, do not.
 */
function gitErrorMessage(
    error: unknown,
    status: number | undefined,
    fallbackMessage: string,
): string {
    const body = error as { detail?: string; problem?: string } | undefined;
    if (body?.detail && (body.problem || status === 409)) {
        return body.detail;
    }
    if (status === 409) {
        return "A workspace with this name exists, or another import is still running.";
    }
    if (status === 404) {
        return "The server does not offer the import from Git or the export to Git.";
    }
    return fallbackMessage;
}

export { createWorkspaceStore };
