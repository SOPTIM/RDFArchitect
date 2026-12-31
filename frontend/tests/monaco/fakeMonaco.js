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
 * Enough of Monaco to run `TurtleEditor` in jsdom, where the real one does not load.
 *
 * Like Monaco, the model holds its text with `\n` line endings and without a byte order mark,
 * every edit is one undo step, `setValue` starts a new history, and undo brings back the
 * alternative version id of the text it restores.
 *
 * A test file mocks `$lib/monaco/monaco.js` with `loadMonaco: () => Promise.resolve(fake.api)` and
 * reads `fake.state` for the editor and its model.
 */
export const fake = createFakeMonaco();

function createFakeMonaco() {
    const state = {
        model: null,
        contentHeight: 100,
        sizeListeners: [],
        position: null,
        revealedLine: null,
        /** The diff editor, its models and options, and what is not disposed yet. */
        diff: null,
    };
    const api = {
        editor: {
            createModel: text => {
                const model = createModel(text);
                state.diff ??= { alive: new Set() };
                state.diff.alive.add(model);
                return {
                    ...model,
                    dispose: () => state.diff.alive.delete(model),
                };
            },
            createDiffEditor: (_container, options) =>
                createDiffEditor(state, options),
            create: (_container, options) => {
                state.sizeListeners = [];
                state.position = null;
                state.revealedLine = null;
                state.model = createModel(options.value ?? "");
                return createEditor(state);
            },
        },
    };
    return { state, api };
}

function createModel(initial) {
    const listeners = new Set();
    const normalize = text =>
        text.replace(/^\uFEFF/, "").replace(/\r\n?/g, "\n");
    let text = normalize(initial);
    let versionId = 1;
    let alternativeVersionId = 1;
    let undoStack = [];

    function changed(restoredAlternativeVersionId) {
        versionId += 1;
        alternativeVersionId = restoredAlternativeVersionId ?? versionId;
        listeners.forEach(listener => listener());
    }

    return {
        getValue: () => text,
        getLineCount: () => text.split("\n").length,
        getLineLength: line => text.split("\n")[line - 1].length,
        getEOL: () => "\n",
        getFullModelRange: () => ({}),
        getAlternativeVersionId: () => alternativeVersionId,
        setValue: next => {
            text = normalize(next);
            undoStack = [];
            changed();
        },
        pushStackElement: () => {},
        /** Replaces the whole text, which is all the editor does. */
        pushEditOperations: (_selections, [edit]) => {
            undoStack.push({ text, alternativeVersionId });
            text = normalize(edit.text);
            changed();
        },
        undo: () => {
            const previous = undoStack.pop();
            if (previous) {
                text = previous.text;
                changed(previous.alternativeVersionId);
            }
        },
        onDidChangeContent: listener => {
            listeners.add(listener);
            return { dispose: () => listeners.delete(listener) };
        },
        dispose: () => listeners.clear(),
    };
}

/** Computes no diff: a test hands one to `state.diff.finish`. */
function createDiffEditor(state, options) {
    let result = null;
    let listener = () => {};
    const editor = {
        onDidUpdateDiff: given => {
            listener = given;
        },
        getDiffComputationResult: () => result,
        setModel: models => {
            state.diff.models = models;
        },
        updateOptions: changed => Object.assign(options, changed),
        goToDiff: () => {},
        dispose: () => state.diff.alive.delete(editor),
    };
    state.diff.alive.add(editor);
    state.diff.options = options;
    state.diff.finish = finished => {
        result = finished;
        listener();
    };
    return editor;
}

function createEditor(state) {
    return {
        getModel: () => state.model,
        getValue: () => state.model.getValue(),
        onDidContentSizeChange: listener => state.sizeListeners.push(listener),
        getContentHeight: () => state.contentHeight,
        updateOptions: () => {},
        saveViewState: () => null,
        restoreViewState: () => {},
        setScrollPosition: () => {},
        setPosition: position => {
            state.position = position;
        },
        revealLineInCenter: line => {
            state.revealedLine = line;
        },
        focus: () => {},
        dispose: () => {},
    };
}
