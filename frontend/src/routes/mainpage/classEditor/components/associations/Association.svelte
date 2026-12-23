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
    import NumberInputControl from "$lib/components/NumberInputControl.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { editorState } from "$lib/sharedState.svelte.js";
    import { createPropertyReveal } from "$lib/utils/property-focus.svelte.js";

    import RemoveEntryButton, {
        REMOVED_ROW_CLASS,
    } from "../RemoveEntryButton.svelte";

    const {
        associations,
        association,
        openAssociationEditor,
        openPropertySHACLRulesDialog,
        w,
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
    let markedForRemoval = $derived(
        associations.isMarkedForRemoval(association),
    );
    let locked = $derived(readonly || inherited || markedForRemoval);

    let lowerButtons = $derived(getButtons(association.multiplicityLowerBound));
    let upperButtons = $derived(getButtons(association.multiplicityUpperBound));

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
    });

    $effect(() => {
        reveal.sync(association?.uuid?.value);
    });

    onMount(() => {
        readonly = classEditorContext.readOnly;
    });

    function getButtons(multiplicityObject) {
        const buttons = getControlButtonsForReactiveObject(
            multiplicityObject,
            locked,
        );
        if (!buttons?.length) return [];
        if (w < 13) return [];
        if (w >= 20) return buttons;
        return buttons[1] ? [buttons[1]] : [];
    }
</script>

<tr
    bind:this={row}
    class={[
        reveal.revealed && "bg-background-select ring-border-select ring-2",
        markedForRemoval && REMOVED_ROW_CLASS,
    ]}
>
    <td>
        <NumberInputControl
            bind:value={association.multiplicityLowerBound.value}
            highlight={association.multiplicityLowerBound.isModified}
            warn={!association.multiplicityLowerBound.isValid}
            readonly={locked}
            buttons={lowerButtons}
        />
    </td>

    <td>
        <NumberInputControl
            placeholder="*"
            bind:value={association.multiplicityUpperBound.value}
            highlight={association.multiplicityUpperBound.isModified}
            warn={!association.multiplicityUpperBound.isValid}
            readonly={locked}
            buttons={upperButtons}
        />
    </td>

    <td>
        <TextEditControl
            placeholder="association label..."
            bind:value={association.label.value}
            highlight={association.label.isModified}
            warn={!association.label.isValid}
            readonly={locked}
            buttons={getControlButtonsForReactiveObject(
                association.label,
                locked,
            )}
        />
    </td>

    <td>
        <FaIconButton
            disabled={markedForRemoval}
            callOnClick={() =>
                openPropertySHACLRulesDialog(
                    association,
                    inherited ? targetClass?.uuid : null,
                )}
            title={(readonly ? "View" : "Edit") + " Constraints (SHACL)"}
            icon={faDiagramProject}
        />
    </td>

    <td>
        <FaIconButton
            disabled={markedForRemoval}
            icon={readonly ? faEye : faGear}
            callOnClick={() =>
                openAssociationEditor(
                    association,
                    inherited ? targetClass : null,
                )}
            title={readonly ? "View" : "Edit" + " association"}
        />
    </td>

    {#if !readonly}
        <td>
            {#if !inherited}
                <RemoveEntryButton
                    entries={associations}
                    entry={association}
                    kind="association"
                />
            {/if}
        </td>
    {/if}
</tr>

{#if !markedForRemoval && (!association.multiplicityUpperBound.isValid || !association.multiplicityLowerBound.isValid || !association.label.isValid || !association.target.isValid)}
    <tr>
        <td class="align-top">
            <ViolationMessages
                violations={association.multiplicityLowerBound.violations}
            />
        </td>
        <td class="align-top">
            <ViolationMessages
                violations={association.multiplicityUpperBound.violations}
            />
        </td>
        <td class="align-top">
            <ViolationMessages violations={association.label.violations} />
        </td>
        <td class="align-top">
            <ViolationMessages violations={association.target.violations} />
        </td>
    </tr>
{/if}
