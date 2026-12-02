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

import { editorState } from "$lib/sharedState.svelte.js";

/** How long a revealed attribute/association/enum entry row stays highlighted, in ms. */
export const PROPERTY_HIGHLIGHT_MS = 2500;

/**
 * Creates the reveal state of one attribute/association/enum entry row.
 *
 * The row calls `sync` with the uuid it currently shows whenever the pending request changes. It
 * passes the plain uuid value (`attribute.uuid.value`), not the `ReactiveValueWrapper`.
 *
 * @param {() => (HTMLElement | null)} getRow returns the row element to scroll into view
 * @returns {{revealed: boolean, sync: (uuid: string | null | undefined) => void}} whether the row
 *     is highlighted, and the call that keeps that in step with the pending request
 */
export function createPropertyReveal(getRow) {
    let revealed = $state(false);
    let revealedUuid = null;
    let fadeTimeout = null;

    function stop() {
        clearTimeout(fadeTimeout);
        fadeTimeout = null;
        revealedUuid = null;
        revealed = false;
    }

    return {
        get revealed() {
            return revealed;
        },

        sync(uuid) {
            editorState.focusedPropertyUUID.subscribe();
            const requested = editorState.focusedPropertyUUID.getValue();
            if (revealedUuid && revealedUuid !== uuid) {
                stop();
            }
            if (!requested) {
                return;
            }
            if (!claimPropertyFocus(uuid)) {
                stop();
                return;
            }
            clearTimeout(fadeTimeout);
            revealed = true;
            revealedUuid = uuid;
            scrollRowIntoView(getRow());
            fadeTimeout = setTimeout(stop, PROPERTY_HIGHLIGHT_MS);
        },
    };
}

/**
 * Checks whether the pending request names one of `uuids`, leaving the request in place.
 *
 * @param {(string | null | undefined)[]} uuids the uuids of the rows to check
 * @returns {boolean} whether one of them is the requested property
 */
export function containsFocusedProperty(uuids) {
    const focused = editorState.focusedPropertyUUID.getValue();
    return !!focused && uuids.includes(focused);
}

/**
 * Takes the pending request if it names `uuid`.
 *
 * The request is consumed by the first row that claims it, so a property rendered more than once
 * highlights a single row, and a class editor opened later does not pick up a stale request.
 */
function claimPropertyFocus(uuid) {
    if (!uuid || editorState.focusedPropertyUUID.getValue() !== uuid) {
        return false;
    }
    editorState.focusedPropertyUUID.updateValue(null);
    return true;
}

/** Scrolls a just-revealed row into view, after the class editor has finished laying out. */
function scrollRowIntoView(node) {
    queueMicrotask(() =>
        node?.scrollIntoView({ block: "center", behavior: "smooth" }),
    );
}
