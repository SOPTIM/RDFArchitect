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
    import { loadMonaco, TURTLE_LANGUAGE_ID } from "./monaco.js";

    import { browser } from "$app/environment";

    let { text = "" } = $props();

    const CLASSES =
        "border-border overflow-x-auto border bg-white p-2 font-mono text-[13px] leading-[19px]";

    /** Monaco's highlighted HTML of `source`; the plain text is shown until it is ready. */
    let highlighted = $state(null);

    const source = $derived((text ?? "").trimEnd());

    $effect(() => {
        const colorized = source;
        highlighted = null;
        if (!browser) {
            return;
        }
        let current = true;
        loadMonaco()
            .then(monaco =>
                monaco.editor.colorize(colorized, TURTLE_LANGUAGE_ID, {
                    tabSize: 4,
                }),
            )
            .then(html => {
                if (current) {
                    highlighted = html;
                }
            })
            .catch(error => console.warn("Failed to highlight Turtle:", error));
        return () => {
            current = false;
        };
    });
</script>

<!--
  @component
  Read-only Turtle, highlighted like `TurtleEditor` but without an editor instance, for lists
  that show many shapes at once.
-->

{#if highlighted === null}
    <pre class={CLASSES}>{source}</pre>
{:else}
    <!-- eslint-disable-next-line svelte/no-at-html-tags -- colorize escapes the text -->
    <pre class={CLASSES}>{@html highlighted}</pre>
{/if}
