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
    listGraphs,
    deleteGraph,
    replaceGraph,
    renameGraph as sdkRenameGraph,
    cancelImport as sdkCancelImport,
    getImportStatus as sdkGetImportStatus,
    importSelectedPackages as sdkImportSelectedPackages,
    resolvePrefixConflicts as sdkResolvePrefixConflicts,
    type GraphDto,
    type ImportJobStatus,
    type PrefixResolutionDto,
    type SelectedPackageDto,
} from "../api/generated";
import { PUBLIC_BACKEND_URL } from "../config/runtime";
import { toastStore } from "../eventhandling/toastStore.svelte.js";
import { crossProfileStore } from "./crossProfileStore";
import { loadSlot } from "./storeHelpers";
import { describeError } from "./storeLogging";
import {
    type AsyncListSlot,
    createEmptyListSlot,
    type Result,
} from "./storeTypes";

type WorkspaceState = {
    graphs: Map<string, AsyncListSlot<GraphDto>>;
};

const LOG_PREFIX = "[graphStore]";

export const graphStore = createGraphStore();

function createGraphStore() {
    const store = writable<WorkspaceState>({
        graphs: new Map(),
    });

    const { subscribe, update } = store;

    async function getGraphs(
        workspaceName: string,
        force = false,
    ): Promise<GraphDto[] | null> {
        if (!workspaceName) return null;
        return loadSlot(
            store,
            s => getWorkspaceState(s, workspaceName),
            (s, patch) =>
                setWorkspaceState(s, workspaceName, {
                    ...getWorkspaceState(s, workspaceName),
                    ...patch,
                }),
            () => listGraphs({ path: { workspaceName: workspaceName } }),
            LOG_PREFIX,
            `graphs for workspace="${workspaceName}"`,
            force,
        );
    }

    async function addEmptyGraph(
        workspaceName: string,
        schemaName: string,
    ): Promise<Result> {
        console.log(
            `${LOG_PREFIX} Adding empty graph "${schemaName}" to workspace "${workspaceName}"`,
        );

        const { error } = await replaceGraph({
            path: { workspaceName: workspaceName, schemaName },
        });

        if (error) {
            console.error(
                `Failed to create empty graph "${schemaName}" to workspace "${workspaceName}"`,
            );
            toastStore.error(
                "Create failed",
                `Could not create schema "${schemaName}".`,
            );
            return { error };
        }

        invalidateWorkspace(workspaceName);
        console.log(`${LOG_PREFIX} Added empty graph "${schemaName}"`);
        toastStore.success(
            "Schema created",
            `"${schemaName}" was added to "${workspaceName}".`,
        );
        return { error: null };
    }

    async function renameGraph(
        workspaceName: string,
        oldSchemaName: string,
        newSchemaName: string,
    ): Promise<Result> {
        console.log(
            `${LOG_PREFIX} Renaming graph "${oldSchemaName}" to "${newSchemaName}" in workspace "${workspaceName}"`,
        );

        const { error } = await sdkRenameGraph({
            path: { workspaceName: workspaceName, schemaName: oldSchemaName },
            query: { newSchemaName },
        });

        if (error) {
            const isConflict = (error as { status?: number })?.status === 409;
            console.error(
                `${LOG_PREFIX} Failed to rename graph "${oldSchemaName}"`,
                await describeError(error),
            );
            toastStore.error(
                "Rename failed",
                isConflict
                    ? `A schema named "${newSchemaName}" already exists.`
                    : `Could not rename schema "${oldSchemaName}".`,
            );
            return { error };
        }

        invalidateWorkspace(workspaceName);
        // The classes of the merged diagram carry the names of their schemas.
        crossProfileStore.invalidateWorkspace(workspaceName);
        console.log(
            `${LOG_PREFIX} Renamed graph "${oldSchemaName}" to "${newSchemaName}"`,
        );
        toastStore.success(
            "Schema renamed",
            `"${oldSchemaName}" is now "${newSchemaName}".`,
        );
        return { error: null };
    }

    async function removeGraph(
        workspaceName: string,
        schemaName: string,
    ): Promise<Result> {
        console.log(
            `${LOG_PREFIX} Deleting graph "${schemaName}" from workspace "${workspaceName}"`,
        );

        const { error } = await deleteGraph({
            path: { workspaceName: workspaceName, schemaName },
        });

        if (error) {
            const msg = await describeError(error);
            console.error(
                `${LOG_PREFIX} Could not delete graph "${schemaName}" from workspace "${workspaceName}":`,
                msg,
            );
            toastStore.error(
                "Delete failed",
                `Could not delete schema "${schemaName}".`,
            );
            return { error };
        }

        update(s => {
            const dsState = getWorkspaceState(s, workspaceName);
            if (!dsState) return s;
            const nextData =
                dsState.data?.filter(g => g.name !== schemaName) ?? null;

            return setWorkspaceState(s, workspaceName, {
                ...dsState,
                data: nextData,
            });
        });

        console.log(
            `${LOG_PREFIX} Deleted graph "${schemaName}" from workspace "${workspaceName}"`,
        );
        toastStore.success("Schema deleted", `"${schemaName}" was removed.`);

        return { error: null };
    }

    function invalidateWorkspace(workspaceName: string) {
        update(s => {
            const byWorkspace = new Map(s.graphs);
            byWorkspace.delete(workspaceName);
            return { ...s, graphs: byWorkspace };
        });
    }

    return {
        subscribe,
        getGraphs,
        addEmptyGraph,
        renameGraph,
        startImport,
        startXmiScan,
        importSelectedPackages,
        startWorkspaceImport,
        getImportStatus,
        resolvePrefixConflicts,
        cancelImport,
        remove: removeGraph,
        invalidateWorkspace,
    };
}

function getWorkspaceState(
    state: WorkspaceState,
    workspaceName: string,
): AsyncListSlot<GraphDto> {
    return state.graphs.get(workspaceName) ?? createEmptyListSlot();
}

function setWorkspaceState(
    state: WorkspaceState,
    workspaceName: string,
    next: AsyncListSlot<GraphDto>,
): WorkspaceState {
    const byWorkspace = new Map(state.graphs);
    byWorkspace.set(workspaceName, next);
    return { ...state, graphs: byWorkspace };
}

/**
 * Starts an import and returns the id of the job that runs it. The import itself happens in the
 * background; follow it with {@link getImportStatus} and stop it with {@link cancelImport}.
 */
async function startImport(
    workspaceName: string,
    files: File[],
    schemaNames: string[],
    options: {
        onUploadProgress?: (percent: number) => void;
        signal?: AbortSignal;
    } = {},
): Promise<Result<{ jobId: string }>> {
    console.log(
        `${LOG_PREFIX} Starting import into workspace "${workspaceName}"`,
    );

    if (!files || files.length === 0) {
        const error = new Error("At least one file is required for import.");
        console.error(`${LOG_PREFIX} ${error.message}`);
        return { error };
    }

    try {
        const jobId = await uploadImport(
            workspaceName,
            files,
            schemaNames,
            options,
        );
        console.log(`${LOG_PREFIX} Import job "${jobId}" started`);
        return { error: null, data: { jobId } };
    } catch (error) {
        console.error(`${LOG_PREFIX} Failed to start the import`, error);
        return { error };
    }
}

/**
 * Starts reading an Enterprise Architect XMI export and returns the id of the job that runs it.
 * The job reports the profiles the export holds and stores nothing; follow it with
 * {@link getImportStatus} exactly like an import.
 */
async function startXmiScan(
    workspaceName: string,
    file: File,
    options: {
        onUploadProgress?: (percent: number) => void;
        signal?: AbortSignal;
    } = {},
): Promise<Result<{ jobId: string }>> {
    console.log(`${LOG_PREFIX} Reading the export "${file?.name}"`);

    if (!file) {
        const error = new Error("A file is required.");
        console.error(`${LOG_PREFIX} ${error.message}`);
        return { error };
    }

    try {
        const formData = new FormData();
        formData.append("files", file);
        const jobId = await upload(
            `${PUBLIC_BACKEND_URL}/api/workspaces/${encodeURIComponent(workspaceName)}` +
                "/imports/xmi",
            formData,
            options,
        );
        console.log(`${LOG_PREFIX} Export job "${jobId}" started`);
        return { error: null, data: { jobId } };
    } catch (error) {
        console.error(`${LOG_PREFIX} Failed to read the export`, error);
        return { error };
    }
}

/**
 * Imports the packages chosen out of the exports a read job holds, each becoming one schema.
 * Nothing is uploaded again, and a read can be chosen from once.
 *
 * @returns the id of the import job, which is a different one from the read
 */
async function importSelectedPackages(
    workspaceName: string,
    readJobId: string,
    packages: SelectedPackageDto[],
    diagramIds: string[],
): Promise<Result<{ jobId: string }>> {
    console.log(
        `${LOG_PREFIX} Importing ${packages.length} package(s) of read job "${readJobId}"`,
    );

    const { data, error } = await sdkImportSelectedPackages({
        path: { workspaceName, jobId: readJobId },
        body: { packages, diagramIds },
    });

    if (error || !data?.jobId) {
        console.error(
            `${LOG_PREFIX} Failed to import the chosen packages of read job "${readJobId}"`,
            await describeError(error),
        );
        // Not toasted here: the dialog says why, which only the error it is handed knows.
        return { error: error ?? new Error("The import did not start.") };
    }

    return { error: null, data: { jobId: data.jobId } };
}

async function startWorkspaceImport(
    workspaceName: string,
    archive: File,
    options: {
        onUploadProgress?: (percent: number) => void;
        signal?: AbortSignal;
    } = {},
): Promise<Result<{ jobId: string }>> {
    console.log(
        `${LOG_PREFIX} Starting the import of workspace "${workspaceName}"`,
    );

    const formData = new FormData();
    formData.append("file", archive);
    try {
        const jobId = await upload(
            `${PUBLIC_BACKEND_URL}/api/workspaces/${encodeURIComponent(workspaceName)}` +
                "/import",
            formData,
            options,
        );
        console.log(`${LOG_PREFIX} Workspace import job "${jobId}" started`);
        return { error: null, data: { jobId } };
    } catch (error) {
        console.error(
            `${LOG_PREFIX} Failed to start the workspace import`,
            error,
        );
        return { error };
    }
}

async function getImportStatus(
    workspaceName: string,
    jobId: string,
): Promise<Result<ImportJobStatus>> {
    const { data, error } = await sdkGetImportStatus({
        path: { workspaceName: workspaceName, jobId },
    });

    if (error || !data) {
        console.error(
            `${LOG_PREFIX} Failed to read the status of import job "${jobId}"`,
            await describeError(error),
        );
        return { error: error ?? new Error("Import job is unknown.") };
    }

    return { error: null, data };
}

/**
 * Answers the namespace prefix conflicts an import is waiting for and lets it go on. Contested
 * namespaces left out of the answer are imported without a prefix.
 */
async function resolvePrefixConflicts(
    workspaceName: string,
    jobId: string,
    resolutions: PrefixResolutionDto[],
): Promise<Result> {
    console.log(
        `${LOG_PREFIX} Resolving ${resolutions.length} namespace prefix conflict(s) of import job "${jobId}"`,
    );

    const { error } = await sdkResolvePrefixConflicts({
        path: { workspaceName: workspaceName, jobId },
        body: resolutions,
    });

    if (error) {
        console.error(
            `${LOG_PREFIX} Failed to resolve the namespace prefix conflicts of import job "${jobId}"`,
            await describeError(error),
        );
        toastStore.error(
            "Import failed",
            "The namespace prefix decisions could not be applied.",
        );
        return { error };
    }

    return { error: null };
}

async function cancelImport(
    workspaceName: string,
    jobId: string,
): Promise<Result> {
    console.log(`${LOG_PREFIX} Cancelling import job "${jobId}"`);

    const { error } = await sdkCancelImport({
        path: { workspaceName: workspaceName, jobId },
    });

    if (error) {
        console.error(
            `${LOG_PREFIX} Failed to cancel import job "${jobId}"`,
            await describeError(error),
        );
        return { error };
    }

    return { error: null };
}

/**
 * Uploads the files of an import and resolves with the id of the job that was started.
 *
 * This is the one request that does not go through the generated client: it is built on fetch,
 * which reports nothing until the response arrives, and an upload of tens of megabytes needs a
 * progress bar. `XMLHttpRequest.upload` is still the only browser api that raises progress events
 * while a body is going out.
 *
 * @throws Error carrying the http status of the failed request in `status`
 */
function uploadImport(
    workspaceName: string,
    files: File[],
    schemaNames: string[],
    options: {
        onUploadProgress?: (percent: number) => void;
        signal?: AbortSignal;
    },
): Promise<string> {
    const query = schemaNames
        .map(
            schemaName => `schemaNames=${encodeURIComponent(schemaName ?? "")}`,
        )
        .join("&");
    const url =
        `${PUBLIC_BACKEND_URL}/api/workspaces/${encodeURIComponent(workspaceName)}` +
        `/schemas/content/imports${query ? `?${query}` : ""}`;

    const formData = new FormData();
    for (const file of files) {
        formData.append("files", file);
    }
    return upload(url, formData, options);
}

// XMLHttpRequest rather than fetch, since only it reports upload progress.
function upload(
    url: string,
    formData: FormData,
    options: {
        onUploadProgress?: (percent: number) => void;
        signal?: AbortSignal;
    },
): Promise<string> {
    return new Promise((resolve, reject) => {
        const request = new XMLHttpRequest();
        request.open("POST", url);
        request.withCredentials = true;
        request.responseType = "json";

        request.upload.onprogress = event => {
            if (event.lengthComputable) {
                options.onUploadProgress?.((event.loaded / event.total) * 100);
            }
        };
        request.onload = () => {
            const jobId = request.response?.jobId;
            if (request.status === 202 && jobId) {
                resolve(jobId);
                return;
            }
            reject(importStartError(request.status, request.response));
        };
        request.onerror = () =>
            reject(new Error("The import could not be reached."));
        request.onabort = () => reject(new Error("The upload was cancelled."));

        options.signal?.addEventListener("abort", () => request.abort(), {
            once: true,
        });
        request.send(formData);
    });
}

function importStartError(
    status: number,
    response: unknown,
): Error & { status: number } {
    const detail = (response as { detail?: string } | null)?.detail;
    const message =
        status === 409
            ? "Another import is still running. Wait for it to finish and try again."
            : (detail ?? "The import could not be started.");
    const error = new Error(message) as Error & { status: number };
    error.status = status;
    return error;
}

export { createGraphStore };
