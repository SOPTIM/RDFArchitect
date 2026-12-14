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
 * The highlighted row. Taking a request hands the highlight over, so only one row carries it.
 * Raw, because the rows are compared by identity and `$state` would store a proxy of them.
 */
let revealedRow = $state.raw(null);

/**
 * Creates the reveal state of one attribute/association/enum entry row.
 *
 * The row calls `sync` with the uuid it currently shows whenever the pending request changes. It
 * passes the plain uuid value (`attribute.uuid.value`), not the `ReactiveValueWrapper`.
 *
 * @param {() => (HTMLElement | null)} getRow returns the row element to scroll into view
 * @param {() => (string | null)} getOpenClassUuid returns the uuid of the class the row belongs to
 * @returns {{revealed: boolean, sync: (uuid: string | null | undefined) => void}} whether the row
 *     is highlighted, and the call that keeps that in step with the pending request
 */
export function createPropertyReveal(getRow, getOpenClassUuid) {
    let revealedUuid = null;
    let fadeTimeout = null;

    function stop() {
        clearTimeout(fadeTimeout);
        fadeTimeout = null;
        revealedUuid = null;
        if (revealedRow === reveal) {
            revealedRow = null;
        }
    }

    const reveal = {
        get revealed() {
            return revealedRow === reveal;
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
            if (!claimPropertyFocus(uuid, getOpenClassUuid())) {
                stop();
                return;
            }
            clearTimeout(fadeTimeout);
            revealedUuid = uuid;
            revealedRow = reveal;
            scrollRowIntoView(getRow());
            fadeTimeout = setTimeout(stop, PROPERTY_HIGHLIGHT_MS);
        },
    };

    return reveal;
}

/**
 * Checks whether the pending request is meant for the open class and names one of `uuids`, leaving
 * the request in place.
 *
 * @param {(string | null | undefined)[]} uuids the uuids of the rows to check
 * @param {string | null} openClassUuid the uuid of the class the rows belong to
 * @returns {boolean} whether one of them is the requested property
 */
export function containsFocusedProperty(uuids, openClassUuid) {
    const request = editorState.focusedProperty.getValue();
    return (
        isForOpenClass(request, openClassUuid) &&
        uuids.includes(request.propertyUuid)
    );
}

/**
 * Takes the pending request if it was made for the open class and names `uuid`.
 *
 * The request is consumed by the first row that claims it, so a property rendered more than once
 * highlights a single row, and a class editor opened later does not pick up a stale request.
 */
function claimPropertyFocus(uuid, openClassUuid) {
    const request = editorState.focusedProperty.getValue();
    if (!uuid || request?.propertyUuid !== uuid) {
        return false;
    }
    if (!isForOpenClass(request, openClassUuid)) {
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
function isForOpenClass(request, openClassUuid) {
    if (!request?.propertyUuid || !request.classUuid || !openClassUuid) {
        return false;
    }
    return (
        request.classUuid === openClassUuid ||
        otherUuidsOfOpenClass(openClassUuid).includes(request.classUuid)
    );
}

/**
 * The further uuids a diagram may name the open class by: the ones it has in the other schemas,
 * and the one a merged diagram shows it under.
 *
 * They are looked up on their own and already describe the class that is loading next while the
 * rows of the previous one are still on screen, so they only count while they name the open class
 * itself.
 */
function otherUuidsOfOpenClass(openClassUuid) {
    const openClass = editorState.openClassOccurrences.getValue();
    const knownUuids = [
        ...(openClass?.occurrences ?? []).map(entry => entry.classUUID),
        openClass?.mergedUuid,
    ].filter(Boolean);
    return knownUuids.includes(openClassUuid) ? knownUuids : [];
}

/** Scrolls a just-revealed row into view, after the class editor has finished laying out. */
function scrollRowIntoView(node) {
    queueMicrotask(() =>
        node?.scrollIntoView({ block: "center", behavior: "smooth" }),
    );
}
