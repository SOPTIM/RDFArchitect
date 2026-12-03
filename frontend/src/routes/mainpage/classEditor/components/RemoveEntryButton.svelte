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
<script module>
    /** Classes of a row whose entry is marked for removal: dimmed, struck through, buttons greyed out like read-only fields. */
    export const REMOVED_ROW_CLASS =
        "opacity-60 [&_input]:line-through [&_button:disabled]:bg-default-background! [&_button:disabled]:border-default-background!";
</script>

<script>
    import { faMinus, faRotateLeft } from "@fortawesome/free-solid-svg-icons";

    import FaIconButton from "$lib/components/FaIconButton.svelte";

    /**
     * Marks an entry of a class editor list for removal, or restores it if it is marked.
     */
    let {
        /** The list the entry belongs to, a `ReactiveObjectsArrayWrapper`. */
        entries,
        entry,
        /** What the entry is, used in the button title, e.g. "attribute". */
        kind,
        variant = undefined,
    } = $props();

    let marked = $derived(entries.isMarkedForRemoval(entry));
</script>

{#if marked}
    <FaIconButton
        callOnClick={() => entries.restore(entry)}
        icon={faRotateLeft}
        title="Restore {kind}"
        {variant}
    />
{:else}
    <FaIconButton
        callOnClick={() => entries.markForRemoval(entry)}
        icon={faMinus}
        title="Remove {kind}"
        {variant}
    />
{/if}
