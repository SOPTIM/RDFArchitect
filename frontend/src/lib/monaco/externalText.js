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

/**
 * Puts text from outside into a Monaco editor.
 *
 * Separate from the component so it can be tested without Monaco, which does not load in a test
 * environment.
 */

/**
 * Replaces the editor's text with `next` as one undoable step, keeping the cursor and the scroll
 * position.
 *
 * The replacement is an edit operation over the whole model, because `setValue` would discard the
 * undo stack and scroll to the top. The stack elements around it keep it apart from what was typed
 * before. Replacing every line moves the view, so the view state is put back afterwards.
 *
 * Text the editor already holds is left alone, so a keystroke, which sets the bound value from the
 * editor itself, does not come back as an edit that moves the cursor. See `holdsText`.
 *
 * @param {object | null} editor the Monaco editor
 * @param {string} next the new text
 * @returns {boolean} whether the text was changed
 */
export function pushExternalText(editor, next) {
    const model = editor?.getModel?.();
    if (!editor || !model || holdsText(editor, next)) {
        return false;
    }
    const viewState = editor.saveViewState();
    model.pushStackElement();
    model.pushEditOperations(
        [],
        [{ range: model.getFullModelRange(), text: next }],
        () => null,
    );
    model.pushStackElement();
    if (viewState) {
        editor.restoreViewState(viewState);
    }
    return true;
}

/**
 * Puts another document into the editor: its text, a history of its own, and the view at its top.
 *
 * Unlike `pushExternalText`, undo does not step back into the previous document's text.
 *
 * @param {object | null} editor the Monaco editor
 * @param {string} next the text of the document
 * @returns {boolean} whether there was an editor to put it in
 */
export function openText(editor, next) {
    const model = editor?.getModel?.();
    if (!editor || !model) {
        return false;
    }
    // Unlike an edit operation, setValue starts a new undo stack.
    model.setValue(next);
    editor.setScrollPosition({ scrollTop: 0, scrollLeft: 0 });
    editor.setPosition({ lineNumber: 1, column: 1 });
    return true;
}

/**
 * Whether the editor holds `text`, as Monaco would hold it.
 *
 * A model has one line ending throughout and keeps a leading byte order mark out of its text, so a
 * text with mixed line endings or a mark is held differently from how it was given. Putting it in
 * again would change nothing but add a step to undo.
 *
 * @param {object | null} editor the Monaco editor
 * @param {string} text the text to compare with
 * @returns {boolean} whether the editor's model holds `text`
 */
export function holdsText(editor, text) {
    const model = editor?.getModel?.();
    if (!model) {
        return false;
    }
    const held = model.getValue();
    return (
        held === text ||
        held ===
            text.replace(/^\uFEFF/, "").replace(/\r\n|\r|\n/g, model.getEOL())
    );
}
