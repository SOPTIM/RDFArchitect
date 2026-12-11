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
    import {
        faDiagramProject,
        faEye,
        faGear,
    } from "@fortawesome/free-solid-svg-icons";
    import { getContext, onMount } from "svelte";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import ResourceSelect from "$lib/components/ResourceSelect.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { editorState } from "$lib/sharedState.svelte.js";
    import { createPropertyReveal } from "$lib/utils/property-focus.svelte.js";

    import RemoveEntryButton, {
        REMOVED_ROW_CLASS,
    } from "../RemoveEntryButton.svelte";

    let {
        attributes,
        attribute,
        openAttributeEditor,
        openPropertySHACLRulesDialog,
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
    let markedForRemoval = $derived(attributes.isMarkedForRemoval(attribute));
    let locked = $derived(readonly || inherited || markedForRemoval);

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
    });

    $effect(() => {
        reveal.sync(attribute?.uuid?.value);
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
    <td class="w-1/3">
        <TextEditControl
            placeholder="attribute label..."
            bind:value={attribute.label.value}
            highlight={attribute.label.isModified}
            warn={!attribute.label.isValid}
            readonly={locked}
            buttons={getControlButtonsForReactiveObject(
                attribute.label,
                locked,
            )}
        />
    </td>
    <td class="w-fit">
        <ResourceSelect
            placeholder="type label..."
            value={attribute.datatype.value}
            resources={classEditorContext.datatypes}
            namespaces={classEditorContext.namespaces}
            getValue={datatype => datatype.prefix + datatype.label}
            getIri={datatype => datatype.prefix + datatype.label}
            findByValue={classEditorContext.getDatatypeByUri}
            callOnChange={newDatatype =>
                (attribute.datatype.value = newDatatype)}
            highlight={attribute.datatype.isModified}
            warn={!attribute.datatype.isValid}
            readonly={locked}
            buttons={getControlButtonsForReactiveObject(
                attribute.datatype,
                locked,
            )}
        />
    </td>
    <td>
        <FaIconButton
            disabled={markedForRemoval}
            callOnClick={() =>
                openPropertySHACLRulesDialog(
                    attribute,
                    inherited ? targetClass?.uuid : null,
                )}
            title={(readonly ? "View" : "Edit") + " Constraints (SHACL)"}
            icon={faDiagramProject}
        />
    </td>
    <td>
        <FaIconButton
            disabled={markedForRemoval}
            callOnClick={() =>
                openAttributeEditor(attribute, inherited ? targetClass : null)}
            icon={readonly ? faEye : faGear}
            title={readonly ? "View" : "Edit" + " attribute"}
        />
    </td>
    {#if !classEditorContext.readOnly}
        <td>
            {#if !inherited}
                <RemoveEntryButton
                    entries={attributes}
                    entry={attribute}
                    kind="attribute"
                />
            {/if}
        </td>
    {/if}
</tr>
{#if !markedForRemoval && (!attribute.label.isValid || !attribute.datatype.isValid)}
    <tr>
        <td class="align-top">
            <ViolationMessages violations={attribute.label.violations} />
        </td>
        <td class="align-top">
            <ViolationMessages violations={attribute.datatype.violations} />
        </td>
    </tr>
{/if}
