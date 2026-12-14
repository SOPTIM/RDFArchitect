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

import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { editorState } from "$lib/sharedState.svelte.js";
import {
    containsFocusedProperty,
    createPropertyReveal,
    PROPERTY_HIGHLIGHT_MS,
} from "$lib/utils/property-focus.svelte.js";

const FIRST_UUID = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f";
const SECOND_UUID = "8f7c2d7e-3f7a-4e1c-9a5e-2b6c1d0e9f4a";

const SUPER_CLASS_UUID = "3a4b5c6d-7e8f-4a9b-8c0d-1e2f3a4b5c6d";
const SUB_CLASS_UUID = "9d8c7b6a-5e4f-4a3b-8c2d-1e0f9a8b7c6d";
const MERGED_UUID = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e";

/** A row of the class editor, showing `uuid` for the class the editor has open. */
function rowFor(uuid, classUuid = SUPER_CLASS_UUID) {
    const row = createPropertyReveal(
        () => null,
        () => classUuid,
    );
    row.sync(uuid);
    return row;
}

/** What a row does when the request changes: the class editor reruns every row's effect. */
function request(classUuid, propertyUuid, ...rows) {
    editorState.focusedProperty.updateValue({ classUuid, propertyUuid });
    rows.forEach(({ row, shows }) => row.sync(shows));
}

/** What the class editor host publishes for the class it has open. */
function openClass(classUuid, mergedUuid = null) {
    editorState.openClassOccurrences.updateValue({
        workspaceName: "workspace",
        activeSchemaName: "http://example.org/schema",
        mergedUuid,
        occurrences: [
            { schemaName: "http://example.org/schema", classUUID: classUuid },
        ],
    });
}

beforeEach(() => {
    vi.useFakeTimers();
    editorState.clearFocusedProperty();
    editorState.clearOpenClassOccurrences();
});

afterEach(() => {
    vi.useRealTimers();
});

describe("createPropertyReveal", () => {
    test("sync_requestForThisRow_revealsIt", () => {
        // given
        const row = rowFor(FIRST_UUID);

        // when
        request(SUPER_CLASS_UUID, FIRST_UUID, { row, shows: FIRST_UUID });

        // then
        expect(row.revealed).toBe(true);
    });

    test("sync_claimedRequest_staysRevealedUntilItFades", () => {
        // given
        const row = rowFor(FIRST_UUID);
        request(SUPER_CLASS_UUID, FIRST_UUID, { row, shows: FIRST_UUID });

        // when
        row.sync(FIRST_UUID);

        // then
        expect(row.revealed).toBe(true);

        // when
        vi.advanceTimersByTime(PROPERTY_HIGHLIGHT_MS);

        // then
        expect(row.revealed).toBe(false);
    });

    test("sync_requestForAnotherRow_dropsTheEarlierHighlight", () => {
        // given
        const first = rowFor(FIRST_UUID);
        const second = rowFor(SECOND_UUID);
        request(SUPER_CLASS_UUID, FIRST_UUID, {
            row: first,
            shows: FIRST_UUID,
        });

        // when
        request(
            SUPER_CLASS_UUID,
            SECOND_UUID,
            { row: first, shows: FIRST_UUID },
            { row: second, shows: SECOND_UUID },
        );

        // then
        expect(first.revealed).toBe(false);
        expect(second.revealed).toBe(true);
    });

    test("sync_anotherRowTakesTheRequest_dropsTheEarlierHighlightWithoutResyncing", () => {
        // given
        const first = rowFor(FIRST_UUID);
        request(SUPER_CLASS_UUID, FIRST_UUID, {
            row: first,
            shows: FIRST_UUID,
        });

        // when: only the row of the property clicked next runs, which is what happens for every
        // row listed above the highlighted one
        const second = rowFor(SECOND_UUID);
        request(SUPER_CLASS_UUID, SECOND_UUID, {
            row: second,
            shows: SECOND_UUID,
        });

        // then
        expect(second.revealed).toBe(true);
        expect(first.revealed).toBe(false);
    });

    test("sync_rowReusedForAnotherProperty_dropsTheHighlight", () => {
        // given
        const row = rowFor(FIRST_UUID);
        request(SUPER_CLASS_UUID, FIRST_UUID, { row, shows: FIRST_UUID });

        // when
        row.sync(SECOND_UUID);

        // then
        expect(row.revealed).toBe(false);
    });

    test("sync_requestForAnotherProperty_leavesThisRowAlone", () => {
        // given
        const row = rowFor(FIRST_UUID);

        // when
        request(SUPER_CLASS_UUID, SECOND_UUID, { row, shows: FIRST_UUID });

        // then
        expect(row.revealed).toBe(false);
        expect(editorState.focusedProperty.getProperty("propertyUuid")).toBe(
            SECOND_UUID,
        );
    });

    test("sync_inheritedRowOfAnotherClass_leavesTheRequestForItsClass", () => {
        // given: the editor still shows the subclass, which inherits the property under its own
        // uuid, while the super class it was requested for is loading
        const inheritedRow = rowFor(FIRST_UUID, SUB_CLASS_UUID);

        // when
        request(SUPER_CLASS_UUID, FIRST_UUID, {
            row: inheritedRow,
            shows: FIRST_UUID,
        });

        // then
        expect(inheritedRow.revealed).toBe(false);
        expect(editorState.focusedProperty.getValue()).toEqual({
            classUuid: SUPER_CLASS_UUID,
            propertyUuid: FIRST_UUID,
        });

        // when: the super class has loaded and its own row takes the request
        const ownRow = rowFor(FIRST_UUID, SUPER_CLASS_UUID);

        // then
        expect(ownRow.revealed).toBe(true);
        expect(editorState.focusedProperty.getProperty("propertyUuid")).toBe(
            null,
        );
    });

    test("sync_requestForTheMergedUuidOfTheOpenClass_revealsTheRow", () => {
        // given: a merged diagram shows the open class under a uuid of its own
        openClass(SUPER_CLASS_UUID, MERGED_UUID);
        const row = rowFor(FIRST_UUID, SUPER_CLASS_UUID);

        // when
        request(MERGED_UUID, FIRST_UUID, { row, shows: FIRST_UUID });

        // then
        expect(row.revealed).toBe(true);
    });

    test("sync_mergedUuidOfTheClassLoadingNext_leavesTheRequestForThatClass", () => {
        // given: the class the merged uuid stands for is being opened, while the rows of the one
        // before it are still on screen
        openClass(SUB_CLASS_UUID, MERGED_UUID);
        const rowOnScreen = rowFor(FIRST_UUID, SUPER_CLASS_UUID);

        // when
        request(MERGED_UUID, FIRST_UUID, {
            row: rowOnScreen,
            shows: FIRST_UUID,
        });

        // then
        expect(rowOnScreen.revealed).toBe(false);
        expect(editorState.focusedProperty.getValue()).toEqual({
            classUuid: MERGED_UUID,
            propertyUuid: FIRST_UUID,
        });
    });

    test("sync_requestForTheClassLoadingNext_leavesItForThatClass", () => {
        // given: the user clicked the property on the subclass that inherits it, which is being
        // opened while the rows of the super class it comes from are still on screen
        openClass(SUB_CLASS_UUID);
        const rowOnScreen = rowFor(FIRST_UUID, SUPER_CLASS_UUID);

        // when
        request(SUB_CLASS_UUID, FIRST_UUID, {
            row: rowOnScreen,
            shows: FIRST_UUID,
        });

        // then
        expect(rowOnScreen.revealed).toBe(false);
        expect(editorState.focusedProperty.getValue()).toEqual({
            classUuid: SUB_CLASS_UUID,
            propertyUuid: FIRST_UUID,
        });

        // when: the subclass has loaded and shows the property as an inherited row
        const inheritedRow = rowFor(FIRST_UUID, SUB_CLASS_UUID);

        // then
        expect(inheritedRow.revealed).toBe(true);
    });
});

describe("containsFocusedProperty", () => {
    test("containsFocusedProperty_requestedPropertyInList_keepsTheRequest", () => {
        // given
        editorState.focusedProperty.updateValue({
            classUuid: SUPER_CLASS_UUID,
            propertyUuid: FIRST_UUID,
        });

        // when
        const contains = containsFocusedProperty(
            [SECOND_UUID, FIRST_UUID],
            SUPER_CLASS_UUID,
        );

        // then
        expect(contains).toBe(true);
        expect(editorState.focusedProperty.getProperty("propertyUuid")).toBe(
            FIRST_UUID,
        );
    });

    test("containsFocusedProperty_otherPropertiesOnly_returnsFalse", () => {
        // given
        editorState.focusedProperty.updateValue({
            classUuid: SUPER_CLASS_UUID,
            propertyUuid: FIRST_UUID,
        });

        // when
        const contains = containsFocusedProperty(
            [SECOND_UUID, null],
            SUPER_CLASS_UUID,
        );

        // then
        expect(contains).toBe(false);
    });

    test("containsFocusedProperty_requestForAnotherClass_returnsFalse", () => {
        // given
        editorState.focusedProperty.updateValue({
            classUuid: SUPER_CLASS_UUID,
            propertyUuid: FIRST_UUID,
        });

        // when
        const contains = containsFocusedProperty([FIRST_UUID], SUB_CLASS_UUID);

        // then
        expect(contains).toBe(false);
    });

    test("containsFocusedProperty_noRequest_returnsFalse", () => {
        // when
        const contains = containsFocusedProperty(
            [FIRST_UUID, null],
            SUPER_CLASS_UUID,
        );

        // then
        expect(contains).toBe(false);
    });
});
