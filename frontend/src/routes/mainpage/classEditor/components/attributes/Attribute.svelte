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
        faMinus,
    } from "@fortawesome/free-solid-svg-icons";
    import { getContext, onMount } from "svelte";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import ResourceSelect from "$lib/components/ResourceSelect.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { editorState } from "$lib/sharedState.svelte.js";
    import {
        claimPropertyFocus,
        PROPERTY_HIGHLIGHT_MS,
        scrollRowIntoView,
    } from "$lib/utils/property-focus.js";

    let {
        attributes,
        attribute,
        openAttributeEditor,
        openPropertySHACLRulesDialog,
        inherited = false,
        targetClass = null,
    } = $props();

    const classEditorContext = getContext("classEditor");

    let row = $state(null);
    let revealed = $state(false);
    let readonly = $derived(classEditorContext.readOnly);

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
    });

    // A deep link or search hit on this attribute reveals the declaring class, never the inheriting
    // one, so an inherited row never claims the request (its section may even be collapsed).
    $effect(() => {
        editorState.focusedPropertyUUID.subscribe();
        if (inherited || !claimPropertyFocus(attribute?.uuid?.value)) {
            return;
        }
        revealed = true;
        scrollRowIntoView(row);
        const timeout = setTimeout(
            () => (revealed = false),
            PROPERTY_HIGHLIGHT_MS,
        );
        return () => clearTimeout(timeout);
    });

    onMount(() => (readonly = classEditorContext.readOnly));
</script>

<tr
    bind:this={row}
    class={revealed ? "bg-background-select ring-border-select ring-2" : ""}
>
    <td class="w-1/3">
        <TextEditControl
            placeholder="attribute label..."
            bind:value={attribute.label.value}
            highlight={attribute.label.isModified}
            warn={!attribute.label.isValid}
            readonly={readonly || inherited}
            buttons={getControlButtonsForReactiveObject(
                attribute.label,
                readonly || inherited,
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
            readonly={readonly || inherited}
            buttons={getControlButtonsForReactiveObject(
                attribute.datatype,
                readonly || inherited,
            )}
        />
    </td>
    <td>
        <FaIconButton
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
            callOnClick={() =>
                openAttributeEditor(attribute, inherited ? targetClass : null)}
            icon={readonly ? faEye : faGear}
            title={readonly ? "View" : "Edit" + " attribute"}
        />
    </td>
    {#if !classEditorContext.readOnly}
        <td>
            {#if !inherited}
                <FaIconButton
                    callOnClick={() => attributes.remove(attribute, true)}
                    icon={faMinus}
                    title="Remove attribute"
                />
            {/if}
        </td>
    {/if}
</tr>
{#if !attribute.label.isValid || !attribute.datatype.isValid}
    <tr>
        <td class="align-top">
            <ViolationMessages violations={attribute.label.violations} />
        </td>
        <td class="align-top">
            <ViolationMessages violations={attribute.datatype.violations} />
        </td>
    </tr>
{/if}
