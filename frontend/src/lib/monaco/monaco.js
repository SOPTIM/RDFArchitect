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
 * Loads Monaco and teaches it Turtle.
 *
 * The import paths look short because monaco-editor's `exports` map rewrites `./x.js` to
 * `./esm/vs/x.js`. The full path, `monaco-editor/esm/vs/editor/editor.api.js`, goes through that
 * map a second time and fails.
 *
 * Monaco touches `self`, `document` and `window` while it is imported, so it cannot run during
 * server-side rendering. It is also the largest dependency of the app. Both are reasons to load it
 * only when a page shows Turtle.
 *
 * The editor is assembled from `editor.api` and the contributions below. `editor.main` would also
 * register Monarch grammars for about eighty other languages.
 */

import { THEME, THEME_NAME } from "./theme.js";
import { registerTurtleLanguageFeatures } from "./turtleLanguageFeatures.js";

export const TURTLE_LANGUAGE_ID = "turtle";

let monacoPromise;

/**
 * Loads Monaco once, with the Turtle language and the editor theme registered.
 *
 * Every caller gets the same promise. A failed load is not kept, so the next call tries again.
 *
 * @returns {Promise<object>} the Monaco namespace
 */
export function loadMonaco() {
    monacoPromise ??= initialise().catch(error => {
        monacoPromise = undefined;
        throw error;
    });
    return monacoPromise;
}

async function initialise() {
    // Imported here, so that the TextMate engine and the grammars load with Monaco and not with
    // every page that uses the editor component.
    const [monaco, { createTurtleTokensProvider }] = await Promise.all([
        import("monaco-editor/editor/editor.api.js"),
        import("./textmate.js"),
    ]);
    await Promise.all([importContributions(), configureWorkers()]);

    monaco.languages.register({
        id: TURTLE_LANGUAGE_ID,
        extensions: [".ttl", ".shacl"],
        aliases: ["Turtle", "SHACL", "turtle"],
        mimetypes: ["text/turtle"],
    });
    monaco.languages.setLanguageConfiguration(TURTLE_LANGUAGE_ID, {
        comments: { lineComment: "#" },
        brackets: [
            ["[", "]"],
            ["(", ")"],
        ],
        autoClosingPairs: [
            { open: "[", close: "]" },
            { open: "(", close: ")" },
            { open: "<", close: ">" },
            { open: '"', close: '"', notIn: ["string"] },
            { open: "'", close: "'", notIn: ["string"] },
        ],
        surroundingPairs: [
            { open: "[", close: "]" },
            { open: "(", close: ")" },
            { open: "<", close: ">" },
            { open: '"', close: '"' },
        ],
        // A Turtle statement runs until its ".", so indenting after "[" or "(" is the only
        // structure there is to follow.
        indentationRules: {
            increaseIndentPattern: /[[(]\s*$/,
            decreaseIndentPattern: /^\s*[\])]/,
        },
    });
    monaco.languages.setTokensProvider(
        TURTLE_LANGUAGE_ID,
        await createTurtleTokensProvider(),
    );
    registerTurtleLanguageFeatures(monaco, TURTLE_LANGUAGE_ID);

    // Monaco's theme is global, so it is set once here for every editor.
    monaco.editor.defineTheme(THEME_NAME, THEME);
    monaco.editor.setTheme(THEME_NAME);
    return monaco;
}

/** The editor features on top of `editor.api`, which has none of them. */
function importContributions() {
    return Promise.all([
        import("monaco-editor/editor/contrib/bracketMatching/browser/bracketMatching.js"),
        import("monaco-editor/editor/contrib/clipboard/browser/clipboard.js"),
        import("monaco-editor/editor/contrib/comment/browser/comment.js"),
        import("monaco-editor/editor/contrib/contextmenu/browser/contextmenu.js"),
        import("monaco-editor/editor/contrib/cursorUndo/browser/cursorUndo.js"),
        import("monaco-editor/editor/contrib/find/browser/findController.js"),
        import("monaco-editor/editor/contrib/folding/browser/folding.js"),
        import("monaco-editor/editor/contrib/hover/browser/hoverContribution.js"),
        import("monaco-editor/editor/contrib/indentation/browser/indentation.js"),
        import("monaco-editor/editor/contrib/lineSelection/browser/lineSelection.js"),
        import("monaco-editor/editor/contrib/linesOperations/browser/linesOperations.js"),
        import("monaco-editor/editor/contrib/multicursor/browser/multicursor.js"),
        import("monaco-editor/editor/contrib/smartSelect/browser/smartSelect.js"),
        import("monaco-editor/editor/contrib/suggest/browser/suggestController.js"),
        import("monaco-editor/editor/contrib/tokenization/browser/tokenization.js"),
        import("monaco-editor/editor/contrib/wordHighlighter/browser/wordHighlighter.js"),
        import("monaco-editor/editor/contrib/wordOperations/browser/wordOperations.js"),
    ]);
}

/**
 * Points Monaco at its base editor worker, which computes the word-based suggestions. Without a
 * worker, Monaco runs on the main thread and warns for every editor it creates.
 */
async function configureWorkers() {
    if (self.MonacoEnvironment?.getWorker) {
        return;
    }
    const { default: EditorWorker } =
        await import("monaco-editor/editor/editor.worker.js?worker");
    self.MonacoEnvironment = { getWorker: () => new EditorWorker() };
}
