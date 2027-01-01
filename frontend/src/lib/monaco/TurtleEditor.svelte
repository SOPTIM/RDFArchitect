<!--
  -    Copyright (c) 2024-2026 SOPTIM AG
  -
  -    Licensed under the Apache License, Version 2.0 (the "License");
  -    you may not use this file except in compliance with the License.
  -    You may obtain a copy of the License at
  -
  -        http://www.apache.org/licenses/LICENSE-2.0
  -
  -    Unless required by applicable law or agreed to in writing, software
  -    distributed under the License is distributed on an "AS IS" BASIS,
  -    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  -    See the License for the specific language governing permissions and
  -    limitations under the License.
  -
  -->

<script>
    import { tick } from "svelte";

    import { holdsText, openText, pushExternalText } from "./externalText.js";
    import { loadMonaco, TURTLE_LANGUAGE_ID } from "./monaco.js";
    import { setLanguageContext } from "./turtleLanguageFeatures.js";

    import { browser } from "$app/environment";

    let {
        value = $bindable(""),
        readOnly = false,
        autoGrow = false,
        minHeight = 90,
        /**
         * Which document `value` belongs to. A change opens the new text with a history of its
         * own; without one, every new value is an undoable edit to the text before it. When the key
         * changes before its text arrives, the text that follows still opens the document, as long
         * as nothing was typed in between.
         */
        documentKey = undefined,
        /** What completion and hover offer, see `LanguageContext`; without one, they offer nothing. */
        languageContext = undefined,
    } = $props();

    // $state, so that the effects below run again once the container and the editor exist.
    let container = $state(null);
    let editor = $state(null);
    let failure = $state(null);

    let contentHeight = $state(0);

    /** Set while text from outside is put in, to tell it apart from a keystroke. */
    let applyingExternalChange = false;

    /** The `documentKey` whose text the editor holds. */
    let shownKey = undefined;

    /**
     * The `value` the editor's text stands for: the one last put in, or the one the last edit set.
     *
     * After an edit, `value` comes back as this same string. Comparing the two takes no time,
     * while reading the text from Monaco again to compare it takes longer the larger the text is.
     */
    let shownValue = undefined;

    /**
     * Set when `documentKey` changed without a new text: the editor shows the previous document's
     * text under the new key, and the next text from outside opens the document rather than
     * becoming an edit that undo would take back to the previous document.
     */
    let awaitingText = false;

    /**
     * The text last put in from outside, and the model version that holds it.
     *
     * Monaco holds a text with one line ending throughout and without a byte order mark, so what
     * it holds can differ from what it was given. `value` keeps the given text until the user
     * edits, and gets it back when undo returns to this version, so a document does not read as
     * changed just because it was opened.
     */
    let givenText = { version: undefined, text: undefined };

    /** The line `reveal` asked for before the editor existed. */
    let pendingLine = null;

    /** Height of the auto-growing box; ignored when the parent sizes the editor. */
    const grownHeight = $derived(Math.max(contentHeight, minHeight));

    $effect(() => {
        if (!browser || !container) {
            return;
        }
        let disposed = false;
        let created;

        loadMonaco()
            .then(api => {
                if (disposed) {
                    return;
                }
                created = api.editor.create(container, {
                    value: value ?? "",
                    language: TURTLE_LANGUAGE_ID,
                    readOnly,
                    automaticLayout: true,
                    fontSize: 13,
                    minimap: { enabled: !autoGrow },
                    lineNumbers: "on",
                    renderLineHighlight: autoGrow ? "none" : "line",
                    scrollBeyondLastLine: !autoGrow,
                    // An auto-growing editor shows all of its lines, so the page around it is
                    // the only thing that scrolls vertically.
                    scrollbar: autoGrow
                        ? {
                              vertical: "hidden",
                              verticalScrollbarSize: 0,
                              alwaysConsumeMouseWheel: false,
                          }
                        : {},
                    wordWrap: "off",
                    tabSize: 4,
                    // Spaces, as in the documents the backend writes, so that editing does not
                    // mix tabs into them.
                    insertSpaces: true,
                    // Widgets such as the suggestion list stay positioned inside the editor. With
                    // fixed positioning they would be off by the dialog's offset, because the
                    // dialogs are centred with a CSS translate.
                    fixedOverflowWidgets: false,
                    // Enter after a name typed in full starts a new line.
                    acceptSuggestionOnEnter: "smart",
                });
                givenText = {
                    version: created.getModel().getAlternativeVersionId(),
                    text: value ?? "",
                };
                editor = created;

                // The model's event, not the editor's: on undo, the editor reports the change
                // before the model has its alternative version id back.
                created.getModel().onDidChangeContent(() => {
                    // The parent already holds text put in from outside, and Monaco's spelling of
                    // it is no edit.
                    if (applyingExternalChange) {
                        return;
                    }
                    awaitingText = false;
                    shownValue =
                        created.getModel().getAlternativeVersionId() ===
                        givenText.version
                            ? givenText.text
                            : created.getValue();
                    value = shownValue;
                });
                if (autoGrow) {
                    const grow = () => {
                        contentHeight = created.getContentHeight();
                    };
                    created.onDidContentSizeChange(grow);
                    // The text it opened with was measured during create, before this listener.
                    grow();
                }
            })
            .catch(error => {
                console.warn("Failed to load the editor:", error);
                failure = "The editor could not be loaded.";
            });

        return () => {
            disposed = true;
            created?.getModel()?.dispose();
            created?.dispose();
            if (created === editor) {
                editor = null;
                shownKey = undefined;
                shownValue = undefined;
            }
        };
    });

    /**
     * Puts text from outside into the editor.
     *
     * Within one document it is an undoable edit that keeps the view, see `pushExternalText`.
     * Another document replaces the model's text and history, see `openText`.
     */
    $effect(() => {
        const next = value ?? "";
        const key = documentKey;
        if (!editor || (key === shownKey && next === shownValue)) {
            return;
        }
        applyingExternalChange = true;
        try {
            let applied;
            if (key !== shownKey) {
                awaitingText =
                    shownKey !== undefined && holdsText(editor, next);
                applied = openText(editor, next);
                shownKey = key;
            } else if (awaitingText && !holdsText(editor, next)) {
                awaitingText = false;
                applied = openText(editor, next);
            } else {
                applied = pushExternalText(editor, next);
            }
            if (applied) {
                givenText = {
                    version: editor.getModel().getAlternativeVersionId(),
                    text: next,
                };
            }
            shownValue = next;
        } finally {
            applyingExternalChange = false;
        }
        if (pendingLine) {
            showLine(editor, pendingLine);
            pendingLine = null;
        }
    });

    $effect(() => {
        editor?.updateOptions({ readOnly });
    });

    $effect(() => {
        if (editor) {
            setLanguageContext(editor.getModel(), languageContext);
        }
    });

    function showLine(target, line) {
        target.setPosition({ lineNumber: line, column: 1 });
        target.revealLineInCenter(line);
        target.focus();
    }

    /**
     * Puts the cursor at the start of a line and scrolls it into view, once the text given with
     * the latest `value` is in the editor.
     *
     * @param {number} line the 1-based line
     */
    export async function reveal(line) {
        await tick();
        if (editor) {
            showLine(editor, line);
        } else {
            pendingLine = line;
        }
    }
</script>

<!--
  @component
  A Monaco editor for Turtle, bound to `value`.

  By default it fills its parent. With `autoGrow` it is as tall as its text, at least `minHeight`,
  and leaves vertical scrolling to the page, for lists of shapes.
-->

{#if failure}
    <div
        class="text-red-text bg-red-background border-red-border rounded border p-3 text-sm"
    >
        {failure}
    </div>
{:else}
    <!--
      The border sits on the outer box, so the inner box gets the whole content height. Monaco
      draws absolutely positioned, so a flex parent could shrink an auto-growing editor to nothing.
    -->
    <div class="border-border w-full border {autoGrow ? 'shrink-0' : 'h-full'}">
        <div
            bind:this={container}
            class={autoGrow ? "w-full" : "h-full w-full"}
            style={autoGrow ? `height: ${grownHeight}px` : undefined}
        ></div>
    </div>
{/if}
