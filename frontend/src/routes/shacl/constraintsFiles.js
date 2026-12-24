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

import { tick } from "svelte";

import {
    createConstraintsFile,
    deleteConstraintsFile,
    getConstraintsFileFindings,
    getConstraintsFileText,
    importConstraintsFile,
    listConstraintsFileFindings,
    listConstraintsFiles,
    renameConstraintsFile,
    replaceConstraintsFileText,
} from "$lib/api/generated/index.ts";
import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
import { workspaceState } from "$lib/workspaceState.svelte.js";

import { goto } from "$app/navigation";

/** The response header that names the revision of a file's text, see `ConstraintsFilesRESTController`. */
const REVISION_HEADER = "X-Constraints-File-Revision";

/**
 * What a write to a constraints file came to. Exactly one field is set:
 * - `file`: the stored file's `ConstraintsFileDTO`;
 * - `conflict`: the `ConstraintsFileDTO` of the file that holds the name (409);
 * - `stale`: the file has another revision than the one the request named (412);
 * - `error`: a message for the user.
 *
 * @typedef {{file?: object, conflict?: object, stale?: boolean, error?: string}} WriteOutcome
 */

function outcomeOf({ data, error, response }) {
    if (!error) {
        return { file: data };
    }
    if (response?.status === 409) {
        return { conflict: error };
    }
    if (response?.status === 412) {
        return { stale: true };
    }
    return {
        error: error?.detail ?? `The request failed (${response?.status}).`,
    };
}

/** As `outcomeOf`, for a request to one file: the backend names a missing file by its id only. */
function fileOutcomeOf(result) {
    return result.response?.status === 404
        ? { error: "The file was deleted elsewhere." }
        : outcomeOf(result);
}

/**
 * Returns the link to a constraints file on the constraints page.
 *
 * @param {string} fileId the file's id
 * @param {number | null | undefined} line the line to show, or nothing for the top of the file
 * @returns {string} the link
 */
export function constraintsFileHref(fileId, line) {
    const params = new URLSearchParams({ file: fileId });
    if (line) {
        params.set("line", String(line));
    }
    return `/shacl?${params}`;
}

/**
 * Follows a click on a link made with `constraintsFileHref` inside a dialog: closes the dialog and
 * opens the file in the given workspace. Other clicks are left alone.
 *
 * @param {MouseEvent} event the click
 * @param {string} workspaceName the workspace the file belongs to
 * @param {() => void} closeDialog closes the dialog the link is in
 */
export async function followFileLink(event, workspaceName, closeDialog) {
    const link = event.target.closest?.("a[data-constraints-file]");
    if (!link) {
        return;
    }
    // Dialogs render outside the element whose links the router follows.
    event.preventDefault();
    closeDialog();
    await tick();
    await goToConstraintsPage(workspaceName, link.getAttribute("href"));
}

/**
 * Opens a constraints file on the constraints page, in the given workspace.
 *
 * @param {string} workspaceName the workspace the file belongs to
 * @param {string} fileId the file's id
 */
export async function showFileOnPage(workspaceName, fileId) {
    await goToConstraintsPage(workspaceName, constraintsFileHref(fileId));
}

async function goToConstraintsPage(workspaceName, href) {
    // Asks about unsaved class edits first: selecting another workspace closes the class editor.
    await eventStack.guardAction(async () => {
        workspaceState.activate(workspaceName);
        await goto(href);
    });
}

/**
 * Lists the constraints files of a workspace, ordered by name.
 *
 * @param {string} workspaceName the workspace
 * @returns {Promise<object[] | null>} the files, or null if they could not be read
 */
export async function listFiles(workspaceName) {
    const { data, error } = await listConstraintsFiles({
        path: { workspaceName },
    });
    return error ? null : data;
}

/**
 * Reads the stored text of a constraints file and the revision it has.
 *
 * @param {string} workspaceName the workspace
 * @param {string} fileId the file's id
 * @returns {Promise<{text: string, revision: string} | null>} the text, or null if the file could not be read
 */
export async function readFile(workspaceName, fileId) {
    const { data, error, response } = await getConstraintsFileText({
        path: { workspaceName, fileId },
        parseAs: "text",
    });
    if (error) {
        return null;
    }
    return {
        text: data,
        // Not the ETag, which a proxy that compresses responses changes.
        revision: response.headers.get(REVISION_HEADER) ?? "",
    };
}

/**
 * Replaces the text of a constraints file, provided it still has the given revision.
 *
 * @param {string} workspaceName the workspace
 * @param {string} fileId the file's id
 * @param {string} text the new text
 * @param {string} revision the revision the text was based on, or `*` to overwrite any revision
 * @returns {Promise<WriteOutcome>} the outcome
 */
export async function saveText(workspaceName, fileId, text, revision) {
    return fileOutcomeOf(
        await replaceConstraintsFileText({
            path: { workspaceName, fileId },
            headers: { "If-Match": revision === "*" ? "*" : `"${revision}"` },
            body: text,
        }),
    );
}

/**
 * Creates an empty constraints file.
 *
 * @param {string} workspaceName the workspace
 * @param {string} name the file's name
 * @returns {Promise<WriteOutcome>} the outcome
 */
export async function createFile(workspaceName, name) {
    return outcomeOf(
        await createConstraintsFile({
            path: { workspaceName },
            body: { name, text: "" },
        }),
    );
}

/**
 * Renames a constraints file.
 *
 * @param {string} workspaceName the workspace
 * @param {string} fileId the file's id
 * @param {string} name the new name
 * @returns {Promise<WriteOutcome>} the outcome
 */
export async function renameFile(workspaceName, fileId, name) {
    return fileOutcomeOf(
        await renameConstraintsFile({
            path: { workspaceName, fileId },
            body: { name },
        }),
    );
}

/**
 * Imports a file as a new constraints file, or as the new text of the file it replaces.
 *
 * @param {string} workspaceName the workspace
 * @param {File} file the uploaded file
 * @param {{id: string, revision: string} | null} replaced the file to replace, or null for a new one
 * @returns {Promise<WriteOutcome>} the outcome
 */
export async function importFile(workspaceName, file, replaced = null) {
    const body = replaced
        ? {
              file,
              replaceFileId: replaced.id,
              replaceRevision: replaced.revision,
          }
        : { file };
    return outcomeOf(
        await importConstraintsFile({ path: { workspaceName }, body }),
    );
}

/**
 * Checks the stored text of a constraints file.
 *
 * @param {string} workspaceName the workspace
 * @param {string} fileId the file's id
 * @returns {Promise<object | null>} the `ConstraintsFileFindingsDTO`, or null if the check failed
 */
export async function checkFile(workspaceName, fileId) {
    const { data, error } = await getConstraintsFileFindings({
        path: { workspaceName, fileId },
    });
    return error ? null : data;
}

/**
 * Checks the stored text of every constraints file of a workspace.
 *
 * @param {string} workspaceName the workspace
 * @returns {Promise<object[] | null>} a `ConstraintsFileFindingsDTO` per file, or null if the check failed
 */
export async function checkAllFiles(workspaceName) {
    const { data, error } = await listConstraintsFileFindings({
        path: { workspaceName },
    });
    return error ? null : data;
}

/**
 * Deletes a constraints file.
 *
 * @param {string} workspaceName the workspace
 * @param {string} fileId the file's id
 * @returns {Promise<boolean>} whether the file was deleted
 */
export async function deleteFile(workspaceName, fileId) {
    const { error } = await deleteConstraintsFile({
        path: { workspaceName, fileId },
    });
    return !error;
}
