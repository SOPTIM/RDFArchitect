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

import { onBackendWrite } from "$lib/api/backendConnectionMonitor.svelte.js";
import {
    PUBLIC_DESKTOP,
    PUBLIC_DESKTOP_HEARTBEAT_SECONDS,
} from "$lib/config/runtime";

import { sendGoodbye, sendHeartbeat } from "./desktopApi.js";

/** Heartbeats that may fail in a row before the backend counts as stopped. */
const MISSED_HEARTBEATS_UNTIL_STOPPED = 2;

/** Delay after a write before the next heartbeat, so a burst of writes causes one. */
const REFRESH_DELAY_MS = 200;

/**
 * What could not be saved before a workspace file was written: the name of the file, and the error
 * to show, `null` where the component already shows why.
 *
 * @typedef {{name: string, error: string | null}} UnsavedEdits
 */

/** @type {Set<{check: () => boolean, save: ((workspaceName: string) => Promise<UnsavedEdits | null>) | null}>} */
const unappliedEditChecks = new Set();

/**
 * The desktop backend's status as of the last heartbeat. The backend stops when its last window
 * closes (see `ClientPresence`), so each window sends heartbeats and learns which workspaces have
 * unsaved changes.
 */
export const desktopSession = $state({
    /** Whether the session runs, i.e. this is the desktop app. */
    active: false,
    /** The workspaces with changes that no file holds. */
    unsavedWorkspaces: [],
    /** The workspaces whose file the backend writes on Save. */
    workspacesWithFile: [],
    /**
     * The id of each workspace by name. An id stays through renames and is never reused.
     *
     * @type {Record<string, string>}
     */
    workspaceIds: {},
    /**
     * The backend run this window started with, see `DesktopStatusDTO.instanceId`. `null` until
     * the first heartbeat is answered.
     *
     * @type {string | null}
     */
    instanceId: null,
    /** Whether the backend stopped or was restarted, which leaves this window without its data. */
    stopped: false,
});

let windowId = null;
let timer = null;
let inFlight = null;
let queued = null;
let missedHeartbeats = 0;
let refreshTimer = null;
let stopListeningToWrites = () => {};
let releaseWindowLock = () => {};

/**
 * Registers a check for edits not sent to the backend yet, such as those of an open class editor.
 * Closing the window asks first while a check returns true. With `save`, saving a workspace to a
 * file sends the edits first, see `saveUnappliedEdits`.
 *
 * @param {() => boolean} check
 * @param {((workspaceName: string) => Promise<UnsavedEdits | null>) | null} [save] sends the edits
 *     that belong to the workspace, if any; resolves to `null` once nothing is left unsent
 * @returns {() => void} removes the check
 */
export function registerUnappliedEdits(check, save = null) {
    const entry = { check, save };
    unappliedEditChecks.add(entry);
    return () => unappliedEditChecks.delete(entry);
}

function holdsUnappliedEdits() {
    return [...unappliedEditChecks].some(({ check }) => check());
}

/**
 * Sends the unapplied edits of a workspace that can be sent, one after another, before the
 * workspace is saved to a file. Stops at the first that fails.
 *
 * @param {string} workspaceName the workspace about to be saved
 * @returns {Promise<UnsavedEdits | null>} `null` once every one was sent, otherwise what was not
 */
export async function saveUnappliedEdits(workspaceName) {
    for (const { save } of [...unappliedEditChecks]) {
        const unsaved = save ? await save(workspaceName) : null;
        if (unsaved) {
            return unsaved;
        }
    }
    return null;
}

/**
 * Starts sending heartbeats to the desktop backend. Does nothing outside the desktop app.
 *
 * @returns {() => void} stops the session
 */
export function startDesktopSession() {
    if (!PUBLIC_DESKTOP || desktopSession.active) {
        return () => {};
    }
    desktopSession.active = true;
    windowId = crypto.randomUUID();
    window.addEventListener("beforeunload", warnBeforeUnload);
    window.addEventListener("pagehide", sayGoodbye);
    document.addEventListener("visibilitychange", heartbeatWhenShown);
    stopListeningToWrites = onBackendWrite(url => {
        if (!url.includes("/api/desktop/")) {
            scheduleRefresh();
        }
    });
    releaseWindowLock = holdWindowLock(windowId);
    void heartbeat();
    timer = setInterval(heartbeat, PUBLIC_DESKTOP_HEARTBEAT_SECONDS * 1000);
    return stopDesktopSession;
}

/**
 * Holds a Web Lock while the session runs. Browsers do not freeze a hidden page that holds one,
 * and a frozen page sends no heartbeats.
 */
function holdWindowLock(id) {
    if (!navigator.locks) {
        return () => {};
    }
    let release;
    const released = new Promise(resolve => {
        release = resolve;
    });
    navigator.locks
        .request(`rdfarchitect-window-${id}`, () => released)
        .catch(error =>
            console.warn("[desktopSession] No lock for this window", error),
        );
    return release;
}

/** Stops the heartbeats and tells the backend that the window closed. */
export function stopDesktopSession() {
    if (!desktopSession.active) {
        return;
    }
    clearInterval(timer);
    timer = null;
    clearTimeout(refreshTimer);
    refreshTimer = null;
    stopListeningToWrites();
    releaseWindowLock();
    window.removeEventListener("beforeunload", warnBeforeUnload);
    window.removeEventListener("pagehide", sayGoodbye);
    document.removeEventListener("visibilitychange", heartbeatWhenShown);
    sayGoodbye();
    desktopSession.active = false;
    desktopSession.unsavedWorkspaces = [];
    desktopSession.workspacesWithFile = [];
    desktopSession.workspaceIds = {};
    desktopSession.stopped = false;
    desktopSession.instanceId = null;
    missedHeartbeats = 0;
}

/**
 * Sends a heartbeat now, to learn which workspaces are unsaved after a change. Calls during a
 * running heartbeat are folded into one more after it and resolve with its answer.
 *
 * @returns {Promise<void>}
 */
export function refreshDesktopStatus() {
    if (!desktopSession.active) {
        return Promise.resolve();
    }
    return heartbeat();
}

function scheduleRefresh() {
    clearTimeout(refreshTimer);
    refreshTimer = setTimeout(() => {
        refreshTimer = null;
        void refreshDesktopStatus();
    }, REFRESH_DELAY_MS);
}

function heartbeat() {
    if (!inFlight) {
        inFlight = sendOneHeartbeat().finally(() => {
            inFlight = null;
        });
        return inFlight;
    }
    queued ??= inFlight.then(() => {
        queued = null;
        return desktopSession.active ? heartbeat() : undefined;
    });
    return queued;
}

async function sendOneHeartbeat() {
    try {
        const status = await sendHeartbeat(windowId);
        missedHeartbeats = 0;
        desktopSession.instanceId ??= status?.instanceId ?? null;
        if (
            status?.instanceId &&
            status.instanceId !== desktopSession.instanceId
        ) {
            // Restarted: nothing this window shows exists there.
            desktopSession.stopped = true;
            return;
        }
        desktopSession.stopped = false;
        desktopSession.unsavedWorkspaces = status?.unsavedWorkspaces ?? [];
        desktopSession.workspacesWithFile = status?.workspacesWithFile ?? [];
        desktopSession.workspaceIds = status?.workspaceIds ?? {};
    } catch (error) {
        // A network error means the backend is gone; 401 means a restarted backend that does
        // not know this window's access token.
        if (error?.status === 401) {
            desktopSession.stopped = true;
        } else if (error instanceof TypeError) {
            missedHeartbeats += 1;
            if (missedHeartbeats >= MISSED_HEARTBEATS_UNTIL_STOPPED) {
                desktopSession.stopped = true;
            }
        } else {
            console.warn("[desktopSession] Heartbeat failed", error);
        }
    }
}

function heartbeatWhenShown() {
    if (document.visibilityState === "visible") {
        void heartbeat();
    }
}

function sayGoodbye() {
    if (windowId && !desktopSession.stopped) {
        sendGoodbye(windowId);
    }
}

function warnBeforeUnload(event) {
    if (
        desktopSession.stopped ||
        (desktopSession.unsavedWorkspaces.length === 0 &&
            !holdsUnappliedEdits())
    ) {
        return;
    }
    event.preventDefault();
    // Some browsers only ask when returnValue is set.
    event.returnValue = "";
}

export { holdsUnappliedEdits };
