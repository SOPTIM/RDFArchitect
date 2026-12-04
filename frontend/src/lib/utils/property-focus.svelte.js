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
 * @param {() => string[]} getOpenClassUuids returns the uuids the class the row belongs to is
 *     known by
 * @returns {{revealed: boolean, sync: (uuid: string | null | undefined) => void}} whether the row
 *     is highlighted, and the call that keeps that in step with the pending request
 */
export function createPropertyReveal(getRow, getOpenClassUuids) {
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
            editorState.focusedProperty.subscribe();
            const request = editorState.focusedProperty.getValue();
            if (revealedUuid && revealedUuid !== uuid) {
                stop();
            }
            if (!request?.propertyUuid) {
                return;
            }
            if (!claimPropertyFocus(uuid, getOpenClassUuids())) {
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
 * Checks whether the pending request is meant for the open class and names one of `uuids`, leaving
 * the request in place.
 *
 * @param {(string | null | undefined)[]} uuids the uuids of the rows to check
 * @param {string[]} openClassUuids the uuids the class the rows belong to is known by
 * @returns {boolean} whether one of them is the requested property
 */
export function containsFocusedProperty(uuids, openClassUuids) {
    const request = editorState.focusedProperty.getValue();
    return (
        isForOpenClass(request, openClassUuids) &&
        uuids.includes(request.propertyUuid)
    );
}

/**
 * Takes the pending request if it was made for the open class and names `uuid`.
 *
 * The request is consumed by the first row that claims it, so a property rendered more than once
 * highlights a single row, and a class editor opened later does not pick up a stale request.
 */
function claimPropertyFocus(uuid, openClassUuids) {
    const request = editorState.focusedProperty.getValue();
    if (!uuid || request?.propertyUuid !== uuid) {
        return false;
    }
    if (!isForOpenClass(request, openClassUuids)) {
        return false;
    }
    editorState.clearFocusedProperty();
    return true;
}

/**
 * Whether a request was made for the class whose rows are on screen.
 *
 * The class editor keeps the rows of the class it shows while the next one loads, and an inherited
 * row carries the uuid the property has on the class it comes from. Both would otherwise take a
 * request meant for another class.
 */
function isForOpenClass(request, openClassUuids) {
    return (
        !!request?.propertyUuid &&
        !!request.classUuid &&
        (openClassUuids ?? []).includes(request.classUuid)
    );
}

/** Scrolls a just-revealed row into view, after the class editor has finished laying out. */
function scrollRowIntoView(node) {
    queueMicrotask(() =>
        node?.scrollIntoView({ block: "center", behavior: "smooth" }),
    );
}
