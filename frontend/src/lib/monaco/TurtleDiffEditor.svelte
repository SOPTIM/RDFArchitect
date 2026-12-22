<!--
  -    Copyright (c) 2024-2026 SOPTIM AG
  -
  -    Licensed under the Apache License, Version 2.0 (the "License");
  -    you may not use this file except in compliance with the License.
  -    You may obtain a copy of the License at
  -
  -    http://www.apache.org/licenses/LICENSE-2.0
  -
  -    Unless required by applicable law or agreed to in writing, software
  -    distributed under the License is distributed on an "AS IS" BASIS,
  -    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  -    See the License for the specific language governing permissions and
  -    limitations under the License.
  -->

<script>
    import { onMount } from "svelte";

    import { loadMonaco, TURTLE_LANGUAGE_ID } from "./monaco.js";

    const {
        original,
        modified,
        /** Whether both texts are shown in one column. */
        inline = false,
        /**
         * Called with the numbers of `added` and `removed` lines, whether the result is
         * `incomplete`, and whether the diff `canBeInline`; or with a `failure` to show.
         */
        onResult = () => {},
    } = $props();

    /** Monaco draws all removed lines of an inline diff at once; more lines than this block the page. */
    const MAX_INLINE_REMOVED_LINES = 2000;

    let container = $state();
    let editor = $state.raw(null);
    let canBeInline = $state(false);

    $effect(() => {
        editor?.updateOptions({ renderSideBySide: !(inline && canBeInline) });
    });

    onMount(() => {
        let disposed = false;
        let dispose = () => {};

        loadMonaco()
            .then(api => {
                if (disposed) {
                    return;
                }
                const models = {
                    original: api.editor.createModel(
                        original,
                        TURTLE_LANGUAGE_ID,
                    ),
                    modified: api.editor.createModel(
                        modified,
                        TURTLE_LANGUAGE_ID,
                    ),
                };
                const created = api.editor.createDiffEditor(container, {
                    readOnly: true,
                    useInlineViewWhenSpaceIsLimited: false,
                    automaticLayout: true,
                    fontSize: 13,
                    scrollBeyondLastLine: false,
                    fixedOverflowWidgets: false,
                    // Faster than the default algorithm on the long lines of the official files.
                    diffAlgorithm: "legacy",
                    maxComputationTime: 10_000,
                    ignoreTrimWhitespace: false,
                    hideUnchangedRegions: { enabled: true },
                });
                dispose = () => {
                    // Without this, Monaco keeps the closed editor's view in memory.
                    created.setModel(null);
                    created.dispose();
                    models.original.dispose();
                    models.modified.dispose();
                };
                created.onDidUpdateDiff(() => {
                    // Not part of Monaco's typed API, which does not tell that the limit was hit.
                    const result = created.getDiffComputationResult();
                    if (!result) {
                        return;
                    }
                    const removed = countLines(result, models, "original");
                    canBeInline = removed <= MAX_INLINE_REMOVED_LINES;
                    onResult({
                        added: countLines(result, models, "modified"),
                        removed,
                        incomplete: result.quitEarly,
                        canBeInline,
                    });
                });
                created.setModel(models);
                editor = created;
            })
            .catch(error => {
                console.warn("Failed to load the editor:", error);
                onResult({ failure: "The editor could not be loaded." });
            });

        return () => {
            disposed = true;
            dispose();
        };
    });

    /**
     * Counts the changed lines of one side. Monaco counts an empty line after a final line break,
     * which is no line of the file.
     */
    function countLines(result, models, side) {
        const model = models[side];
        const lastLine = model.getLineCount();
        const end =
            model.getLineLength(lastLine) === 0 ? lastLine : lastLine + 1;
        return result.changes2
            .map(change => change[side])
            .reduce(
                (sum, lines) =>
                    sum +
                    Math.min(lines.endLineNumberExclusive, end) -
                    Math.min(lines.startLineNumber, end),
                0,
            );
    }

    /**
     * Shows the next or previous change, starting over at the other end.
     *
     * @param {"next" | "previous"} direction where to go
     */
    export function goToChange(direction) {
        editor?.goToDiff(direction);
    }
</script>

<!--
  @component
  A read-only line diff of two Turtle texts, which fills its parent. The texts are read once, when
  the component is mounted.
-->

<div class="border-border h-full w-full border">
    <div bind:this={container} class="h-full w-full"></div>
</div>
