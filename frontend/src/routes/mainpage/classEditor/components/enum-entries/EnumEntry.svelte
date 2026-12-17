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
    import { faEye, faGear } from "@fortawesome/free-solid-svg-icons";
    import { getContext, onMount } from "svelte";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { editorState } from "$lib/sharedState.svelte.js";
    import { createPropertyReveal } from "$lib/utils/property-focus.svelte.js";

    import RemoveEntryButton, {
        REMOVED_ROW_CLASS,
    } from "../RemoveEntryButton.svelte";

    const {
        enumEntries,
        enumEntry,
        openEnumEntryEditor,
        inherited = false,
        targetClass = null,
    } = $props();

    const classEditorContext = getContext("classEditor");

    const reveal = createPropertyReveal(
        () => row,
        () => classEditorContext.openClassUuid,
    );

    let row = $state(null);
    let readonly = $derived(classEditorContext.readOnly);
    let markedForRemoval = $derived(enumEntries.isMarkedForRemoval(enumEntry));
    let locked = $derived(readonly || inherited || markedForRemoval);

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
    });

    $effect(() => {
        reveal.sync(enumEntry?.uuid?.value);
    });

    onMount(() => (readonly = classEditorContext.readOnly));
</script>

<tr
    bind:this={row}
    class={[
        reveal.revealed && "bg-background-select ring-border-select ring-2",
        markedForRemoval && REMOVED_ROW_CLASS,
    ]}
>
    <td>
        <TextEditControl
            bind:value={enumEntry.label.value}
            highlight={enumEntry.label.isModified}
            warn={!enumEntry.label.isValid}
            buttons={getControlButtonsForReactiveObject(
                enumEntry.label,
                locked,
            )}
            readonly={locked}
        />
    </td>
    <td class="size-8">
        <FaIconButton
            disabled={markedForRemoval}
            callOnClick={() =>
                openEnumEntryEditor(enumEntry, inherited ? targetClass : null)}
            icon={readonly ? faEye : faGear}
            title={readonly ? "View" : "Edit" + " enum entry"}
        />
    </td>
    {#if !readonly}
        <td class="size-8">
            {#if !inherited}
                <RemoveEntryButton
                    entries={enumEntries}
                    entry={enumEntry}
                    kind="enum entry"
                />
            {/if}
        </td>
    {/if}
</tr>

{#if !markedForRemoval && !enumEntry.label.isValid}
    <tr>
        <td class="align-top">
            <ViolationMessages violations={enumEntry.label.violations} />
        </td>
    </tr>
{/if}
