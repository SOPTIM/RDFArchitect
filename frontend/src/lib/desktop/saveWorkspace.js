/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import { saveFile, workspaceArchiveMediaType } from "$lib/utils/fileUtils";

import {
    fetchWorkspaceFile,
    markOpenedFrom,
    markWorkspaceSaved,
    saveWorkspaceToItsFile,
} from "./desktopApi.js";
import {
    desktopSession,
    refreshDesktopStatus,
    saveUnappliedEdits,
} from "./desktopSession.svelte.js";
import { workspaceFiles } from "./workspaceFiles.js";

/** The `id` makes the pickers remember their directory between uses. */
const PICKER_OPTIONS = {
    id: "rdfarchitect-workspace",
    types: [
        {
            description: "RDFArchitect workspace",
            accept: {
                "application/zip": [workspaceArchiveMediaType.fileExtension],
            },
        },
    ],
};

const UNSAFE_FILE_NAME_CHARACTERS = '\\/:*?"<>|';

/** The running save; a second save, such as from a held Ctrl+S, does not start alongside. */
let saving = null;

/**
 * Returns whether the browser has the File System Access API (Chromium only). Elsewhere a save is
 * a download.
 *
 * @returns {boolean}
 */
export function canChooseFiles() {
    return (
        typeof window !== "undefined" &&
        typeof window.showSaveFilePicker === "function" &&
        typeof window.showOpenFilePicker === "function"
    );
}

/**
 * Returns the file name the backend suggests for a workspace, see
 * `WorkspaceArchiveFormat.fileNameFor`. The save picker opens before the file is fetched, so the
 * name is computed here.
 *
 * @param {string} workspaceName
 * @returns {string}
 */
export function suggestedFileName(workspaceName) {
    const safe = Array.from(workspaceName ?? "", character =>
        UNSAFE_FILE_NAME_CHARACTERS.includes(character) ||
        character < " " ||
        character === "\u007f"
            ? "_"
            : character,
    )
        .join("")
        .trim();
    return `${safe || "workspace"}${workspaceArchiveMediaType.fileExtension}`;
}

/**
 * Saves the workspace to a workspace file: to the file it was opened from or last saved to, or
 * to one the user chooses for Save As or when there is none. The backend writes a file the
 * operating system handed over; the browser can only write files it chose itself. Edits not sent
 * yet, such as those of the constraints page, are saved first; if that fails, nothing is written.
 * That includes the picker, which empties the file the user chooses.
 * One save runs at a time.
 *
 * @param {string} workspaceName
 * @param {{saveAs?: boolean}} [options]
 * @returns {Promise<"saved" | "cancelled" | "failed" | "busy">}
 */
export async function saveWorkspace(workspaceName, { saveAs = false } = {}) {
    if (!workspaceName) {
        return "failed";
    }
    if (saving) {
        return "busy";
    }
    saving = save(workspaceName, saveAs);
    try {
        return await saving;
    } finally {
        saving = null;
    }
}

async function save(workspaceName, saveAs) {
    try {
        if (!(await saveEditsFirst(workspaceName))) {
            return "failed";
        }
        const workspaceId = desktopSession.workspaceIds[workspaceName] ?? null;
        let handle = saveAs ? null : (workspaceFiles.get(workspaceId) ?? null);
        const toItsFile =
            !saveAs &&
            !handle &&
            desktopSession.workspacesWithFile.includes(workspaceName);
        if (toItsFile && (await saveWorkspaceToItsFile(workspaceName))) {
            await refreshDesktopStatus();
            toastStore.success(
                "Workspace saved",
                `"${workspaceName}" was saved to the file it was opened from.`,
            );
            return "saved";
        }
        if (canChooseFiles() && !handle) {
            handle = await chooseTargetFile(workspaceName);
        }
        const file = await fetchWorkspaceFile(workspaceName);
        if (handle && !saveAs && file.workspaceId !== workspaceId) {
            // Deleted and created again under the same name since the last heartbeat.
            throw new Error(
                "The workspace was replaced by another of the same name. Save it again.",
            );
        }
        if (handle) {
            await writeTo(handle, file.blob);
            workspaceFiles.remember(file.workspaceId, handle);
        } else {
            saveFile(file.blob, file.fileName, workspaceArchiveMediaType);
        }
        await markWorkspaceSaved(workspaceName, file.version);
        await refreshDesktopStatus();
        toastStore.success(
            "Workspace saved",
            handle
                ? `"${workspaceName}" was saved to ${handle.name}.`
                : `"${workspaceName}" was downloaded as ${file.fileName}.`,
        );
        return "saved";
    } catch (error) {
        if (error?.name === "AbortError") {
            return "cancelled";
        }
        console.error(
            `[saveWorkspace] Could not save "${workspaceName}"`,
            error,
        );
        toastStore.error(
            "Save failed",
            `Could not save workspace "${workspaceName}".${error?.message ? ` ${error.message}` : ""}`,
        );
        return "failed";
    }
}

/** Lets the user choose the file to write. The browser empties an existing file right away. */
async function chooseTargetFile(workspaceName) {
    try {
        return await window.showSaveFilePicker({
            ...PICKER_OPTIONS,
            suggestedName: suggestedFileName(workspaceName),
        });
    } catch (error) {
        if (error?.name === "SecurityError") {
            // Saving the edits took longer than the few seconds for which a click counts. They are
            // saved now, so the next try asks at once.
            throw new Error(
                "The browser asks for a file only right after a click or key press. Save the workspace again.",
                { cause: error },
            );
        }
        throw error;
    }
}

/**
 * Saves the edits not sent yet, such as those of the constraints page, and tells why it could not,
 * unless the editor already does, as its dialog for a file changed elsewhere does.
 *
 * @returns {Promise<boolean>} whether nothing is left unsaved
 */
async function saveEditsFirst(workspaceName) {
    const unsaved = await saveUnappliedEdits(workspaceName);
    if (!unsaved) {
        return true;
    }
    if (unsaved.error) {
        toastStore.error(
            "Save failed",
            `"${unsaved.name}" could not be saved, so workspace "${workspaceName}" was not saved either. ${unsaved.error}`,
        );
    }
    return false;
}

/**
 * Lets the user choose a workspace file to open. The handle lets Save write to it later.
 *
 * @returns {Promise<{file: File, handle: FileSystemFileHandle} | null>} `null` if cancelled
 */
export async function chooseWorkspaceFile() {
    try {
        const [handle] = await window.showOpenFilePicker({
            ...PICKER_OPTIONS,
            multiple: false,
        });
        return { file: await handle.getFile(), handle };
    } catch (error) {
        if (error?.name === "AbortError") {
            return null;
        }
        throw error;
    }
}

/**
 * Marks a workspace just opened from a file as saved and remembers the file for Save.
 *
 * @param {string} workspaceName
 * @param {FileSystemFileHandle | null} handle
 * @returns {Promise<void>}
 */
export async function workspaceOpenedFromFile(workspaceName, handle) {
    try {
        await markWorkspaceSaved(workspaceName);
    } catch (error) {
        console.warn(
            `[saveWorkspace] Could not mark "${workspaceName}" as saved`,
            error,
        );
    }
    await refreshDesktopStatus();
    workspaceFiles.remember(desktopSession.workspaceIds[workspaceName], handle);
}

/**
 * Marks a workspace just opened from a file the operating system handed over as saved, so that
 * Save writes back to that file.
 *
 * @param {string} workspaceName
 * @param {string} fileId the pending file
 * @returns {Promise<void>}
 */
export async function workspaceOpenedFromPendingFile(workspaceName, fileId) {
    try {
        await markOpenedFrom(workspaceName, fileId);
    } catch (error) {
        console.warn(
            `[saveWorkspace] Could not record where "${workspaceName}" came from`,
            error,
        );
    }
    await refreshDesktopStatus();
}

async function writeTo(handle, blob) {
    if (
        typeof handle.queryPermission === "function" &&
        (await handle.queryPermission({ mode: "readwrite" })) !== "granted" &&
        (await handle.requestPermission({ mode: "readwrite" })) !== "granted"
    ) {
        throw new DOMException(
            "Writing to the file was not allowed.",
            "NotAllowedError",
        );
    }
    const writable = await handle.createWritable();
    try {
        await writable.write(blob);
        await writable.close();
    } catch (error) {
        await writable.abort?.().catch(() => {});
        throw error;
    }
}
