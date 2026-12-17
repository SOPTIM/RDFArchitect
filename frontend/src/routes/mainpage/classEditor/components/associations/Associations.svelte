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
    import { faPlus } from "@fortawesome/free-solid-svg-icons";
    import { getContext, onDestroy, onMount } from "svelte";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import List from "$lib/components/List.svelte";
    import { editorState } from "$lib/sharedState.svelte.js";

    import InheritedSection from "../InheritedSection.svelte";
    import Association from "./Association.svelte";
    import AssociationEditorDialog from "./associationEditorDialog/AssociationEditorDialog.svelte";

    const {
        associations,
        inheritedAssociations = [],
        openPropertySHACLRulesDialog,
    } = $props();

    const MIN_W = 7;
    const MAX_W = 20;
    const REM_PER_W = 0.25;

    const classEditorContext = getContext("classEditor");

    const associationEditorDialog = $state({
        showDialog: false,
        association: null,
        targetClass: null,
    });

    let expandStereotypes = $state(true);

    let container;
    let w = $state(MIN_W);
    let resizeObserver;
    let readonly = $derived(classEditorContext.readOnly);

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
    });

    onMount(() => {
        updateWidth();
        resizeObserver = new ResizeObserver(updateWidth);
        resizeObserver.observe(container);
        readonly = classEditorContext.readOnly;
    });

    onDestroy(() => {
        resizeObserver?.disconnect();
    });

    function openAssociationEditor(association, targetClass = null) {
        associationEditorDialog.association = association;
        associationEditorDialog.targetClass = targetClass;
        associationEditorDialog.showDialog = true;
    }

    function updateWidth() {
        // container.clientWidth / 40 because each w unit is 0.25rem and 1rem = 16px, so 40px = 1w
        const calculated = Math.floor(container.clientWidth / 40);
        w = Math.min(MAX_W, Math.max(MIN_W, calculated));
    }
</script>

<div bind:this={container} class="h-full w-full">
    <List
        legend="Associations"
        bind:isExpanded={expandStereotypes}
        highlight={associations.isModified}
        warn={!associations.isValid}
        isEmpty={associations.entries.length === 0 &&
            inheritedAssociations.length === 0}
    >
        {#snippet actions()}
            {#if !readonly}
                <div class="size-8">
                    <FaIconButton
                        callOnClick={() => {
                            openAssociationEditor(null);
                            expandStereotypes = true;
                        }}
                        icon={faPlus}
                    />
                </div>
            {/if}
        {/snippet}

        {#snippet contents()}
            <thead>
                <tr>
                    <th
                        style="width:{w * REM_PER_W}rem"
                        class="text-blue pl-1 text-left font-normal"
                    >
                        Multiplicity
                    </th>
                    <th
                        style="width:{w * REM_PER_W}rem"
                        class="pl-1 text-left font-normal"
                    ></th>

                    <th class="text-blue pl-1 text-left font-normal">Label</th>
                    <th class="size-8"></th>
                    <th class="size-8"></th>
                    {#if !readonly}
                        <th class="size-8"></th>
                    {/if}
                </tr>
            </thead>

            <tbody>
                <InheritedSection
                    groups={inheritedAssociations}
                    label="Inherited associations"
                    colspan={readonly ? 5 : 6}
                    propertiesOf={group => group.associations}
                >
                    {#snippet rows(group)}
                        {#each group.associations as association}
                            <Association
                                {associations}
                                {association}
                                {openAssociationEditor}
                                {openPropertySHACLRulesDialog}
                                {w}
                                inherited={true}
                                targetClass={{
                                    uuid: group.sourceClassUuid,
                                    prefix: group.sourceClassPrefix,
                                    label: group.sourceClassLabel,
                                }}
                            />
                        {/each}
                    {/snippet}
                </InheritedSection>
                {#each associations.entries as association}
                    <Association
                        {associations}
                        {association}
                        {openAssociationEditor}
                        {openPropertySHACLRulesDialog}
                        {w}
                    />
                {/each}
            </tbody>
        {/snippet}
    </List>
</div>

<AssociationEditorDialog
    bind:showDialog={associationEditorDialog.showDialog}
    {associations}
    bind:association={associationEditorDialog.association}
    targetClass={associationEditorDialog.targetClass}
/>
