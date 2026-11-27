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

import { describe, expect, test } from "vitest";

import {
    holdsText,
    openText,
    pushExternalText,
} from "../../src/lib/monaco/externalText.js";
import { fake } from "./fakeMonaco.js";

/** An editor holding `text`, as the fake Monaco creates it. */
function editorWith(text) {
    return fake.api.editor.create(null, { value: text });
}

/** Typing, as far as undo is concerned: an edit that the next one may still join. */
function type(editor, text) {
    const model = editor.getModel();
    const end = model.getFullModelRange();
    model.pushEditOperations(
        [],
        [
            {
                range: {
                    startLineNumber: end.endLineNumber,
                    startColumn: end.endColumn,
                    endLineNumber: end.endLineNumber,
                    endColumn: end.endColumn,
                },
                text,
            },
        ],
        () => null,
    );
}

describe("pushExternalText", () => {
    test("pushExternalText_newText_replacesItAsOneUndoStep", () => {
        const editor = editorWith("before");

        expect(pushExternalText(editor, "after")).toBe(true);
        expect(editor.getValue()).toBe("after");

        editor.trigger("test", "undo");
        expect(editor.getValue()).toBe("before");
    });

    test("pushExternalText_afterTyping_keepsTypingOutOfItsUndoStep", () => {
        const editor = editorWith("typed");
        type(editor, " more");

        pushExternalText(editor, "replaced");
        editor.trigger("test", "undo");

        expect(editor.getValue()).toBe("typed more");
    });

    test("pushExternalText_scrolledEditor_keepsScrollPositionAndCursor", () => {
        const editor = editorWith("one\ntwo\nthree");
        editor.setPosition({ lineNumber: 3, column: 2 });
        editor.setScrollPosition({ scrollTop: 40 });

        pushExternalText(editor, "one\ntwo\nthree, changed");

        expect(editor.getPosition()).toEqual({ lineNumber: 3, column: 2 });
        expect(editor.getScrollTop()).toBe(40);
    });

    test("pushExternalText_heldText_changesNothing", () => {
        // A keystroke sets the bound value from the editor itself; pushing it back would move the
        // cursor on every character typed.
        const editor = editorWith("same");
        const version = editor.getModel().getAlternativeVersionId();

        expect(pushExternalText(editor, "same")).toBe(false);

        expect(editor.getModel().getAlternativeVersionId()).toBe(version);
    });

    test("pushExternalText_heldTextWithOtherLineEndings_changesNothing", () => {
        const editor = editorWith("a\r\nb\nc\n");
        const version = editor.getModel().getAlternativeVersionId();

        expect(pushExternalText(editor, "a\r\nb\nc\n")).toBe(false);

        expect(editor.getModel().getAlternativeVersionId()).toBe(version);
    });

    test("pushExternalText_noEditor_returnsFalse", () => {
        expect(pushExternalText(null, "anything")).toBe(false);
        expect(pushExternalText({ getModel: () => null }, "anything")).toBe(
            false,
        );
    });
});

describe("openText", () => {
    test("openText_editedDocument_startsANewUndoHistory", () => {
        const editor = editorWith("the previous document");
        type(editor, ", edited");

        expect(openText(editor, "the next document")).toBe(true);
        expect(editor.getValue()).toBe("the next document");

        // Undo after opening must not bring the previous document's text back.
        editor.trigger("test", "undo");
        expect(editor.getValue()).toBe("the next document");
    });

    test("openText_scrolledEditor_movesViewToTop", () => {
        const editor = editorWith("one\ntwo\nthree");
        editor.setPosition({ lineNumber: 3, column: 2 });
        editor.setScrollPosition({ scrollTop: 40 });

        openText(editor, "after");

        expect(editor.getPosition()).toEqual({ lineNumber: 1, column: 1 });
        expect(editor.getScrollTop()).toBe(0);
    });

    test("openText_noEditor_returnsFalse", () => {
        expect(openText(null, "anything")).toBe(false);
    });
});

describe("holdsText", () => {
    test("holdsText_textWithByteOrderMarkAndMixedLineEndings_comparesAsMonacoHoldsIt", () => {
        const editor = editorWith("\uFEFFa\r\nb\nc\n");

        expect(editor.getValue()).toBe("a\nb\nc\n");
        expect(holdsText(editor, "\uFEFFa\r\nb\nc\n")).toBe(true);
        expect(holdsText(editor, "a\nb\nc\n")).toBe(true);
        expect(holdsText(editor, "a\nb\nc")).toBe(false);
    });

    test("holdsText_noEditor_returnsFalse", () => {
        expect(holdsText(null, "")).toBe(false);
    });
});
