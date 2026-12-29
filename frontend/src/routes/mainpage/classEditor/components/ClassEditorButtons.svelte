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
        faFloppyDisk,
        faRotateLeft,
        faTrash,
        faXmark,
    } from "@fortawesome/free-solid-svg-icons";
    import { getContext, onDestroy, onMount } from "svelte";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import DiscardCancelConfirmDialog from "$lib/dialog/DiscardCancelConfirmDialog.svelte";
    import { isDialogOpen } from "$lib/dialog/openDialogs.js";
    import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
    import { mapReactiveClassToClassDto } from "$lib/models/reactive/mapper/map-reactive-object-to-dto.js";
    import { rememberSentValues } from "$lib/models/reactive/utils/remember-sent-values.js";
    import {
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";
    import { classStore } from "$lib/stores/classStore.ts";
    import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";
    import { datatypesStore } from "$lib/stores/datatypesStore.ts";

    import DeleteDependenciesDialog from "../../../delete-relations-dialog/DeleteDependenciesDialog.svelte";
    import SHACLClassSpecificPopUp from "../../../shacl/shaclclassspecific/SHACLClassSpecificPopUp.svelte";

    let {
        reactiveClass,
        showDiscardSaveConfirmDialog = $bindable(),
        pendingAction = $bindable(),
        workspaceOfClassToOpenNext,
        graphOfClassToOpenNext,
        classToOpenNext,
        classTypeOfClassToOpenNext,
        closeClassEditor,
    } = $props();

    const classEditorContext = getContext("classEditor");

    const shortcutsUnregister = [];

    let showDeleteDependenciesDialog = $state(false);
    let showSHACLClassDialog = $state(false);
    let leavingCancelled = false;
    let readonly = $derived(classEditorContext.readOnly);

    // Hide the button labels (icon-only) once this row gets too narrow to fit
    // them. Readonly mode only shows Constraints + Close, so it can keep the
    // label far longer; edit mode has four labels and collapses earlier.
    // Both branches must be complete literals so Tailwind's scanner emits them.
    let labelHideClass = $derived(
        readonly ? "@max-[12rem]:hidden" : "@max-[30rem]:hidden",
    );
    let workspaceName = $derived(classEditorContext.workspaceName);
    let schemaName = $derived(classEditorContext.schemaName);

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
        workspaceName = classEditorContext.workspaceName;
        schemaName = classEditorContext.schemaName;
    });

    onMount(() => {
        readonly = classEditorContext.readOnly;
        workspaceName = classEditorContext.workspaceName;
        schemaName = classEditorContext.schemaName;
    });

    onMount(() => {
        shortcutsUnregister.push(
            shortcutStore.register(
                "saveClass",
                ["ctrl", "s"],
                () => saveFromShortcut(),
                {
                    isActive: () =>
                        !readonly &&
                        !!(reactiveClass?.isValid && reactiveClass?.isModified),
                    // A dialog on top, such as the attribute editor, holds edits of its own.
                    whileTyping: () => !isDialogOpen(),
                    keepsEdits: true,
                },
            ),
        );
    });

    onDestroy(() => {
        shortcutsUnregister.forEach(unregister => unregister());
    });

    /** Resolves to whether the backend accepted the save. */
    function saveChanges() {
        const saved = saveChangesToBackend(reactiveClass);
        datatypesStore.invalidateGraph(workspaceName, schemaName);
        if (reactiveClass.associations.isModified)
            classStore.invalidateGraph(workspaceName, schemaName);
        return saved;
    }

    async function saveChangesToBackend(savedClass) {
        // The editor may show another schema by the time the save ends.
        const savedWorkspace = workspaceName;
        const savedSchema = schemaName;
        const classDto = mapReactiveClassToClassDto(
            savedClass,
            classEditorContext.getClassByUuid,
            classEditorContext.getDatatypeByUri,
            classEditorContext.getPackageByUuid,
        );
        const markSentValuesAsSaved = rememberSentValues(savedClass);
        const { error } = await classStore.replaceClass(
            savedWorkspace,
            savedSchema,
            classDto.uuid,
            classDto,
        );
        if (!error) {
            markSentValuesAsSaved();
            // A dialog that saved a member meanwhile has reloaded the class. The class sent here lacks
            // that member, so it must not stay in the cache.
            if (reactiveClass !== savedClass) {
                classStore.invalidateGraph(savedWorkspace, savedSchema);
            }
            crossProfileStore.invalidateWorkspace(savedWorkspace);
            editorState.selectedClass.trigger();
            editorState.selectedDiagram.trigger();
            forceReloadTrigger.trigger();
        }
        return !error;
    }

    export function saveFromShortcut() {
        if (!readonly && reactiveClass?.isValid && reactiveClass?.isModified) {
            saveChanges();
        }
    }

    function handleCancel() {
        leavingCancelled = true;
        pendingAction = null;
    }

    function handleDiscard() {
        reactiveClass.reset();
        if (pendingAction) {
            pendingAction();
            pendingAction = null;
        } else {
            editorState.selectedClassWorkspace.updateValue(
                workspaceOfClassToOpenNext,
            );
            editorState.selectedClassGraph.updateValue(graphOfClassToOpenNext);
            editorState.selectedClass.updateValue({
                type: classTypeOfClassToOpenNext,
                id: classToOpenNext,
            });
        }
    }

    function openClass() {
        return JSON.stringify([
            editorState.selectedClassWorkspace.getValue(),
            editorState.selectedClassGraph.getValue(),
            editorState.classEditorSchema.getProperty("schemaName"),
            editorState.selectedClass.getProperty("id"),
        ]);
    }

    /** Goes on after the save, unless the user has moved on or made new edits meanwhile. */
    async function handleSave() {
        const openBefore = openClass();
        leavingCancelled = false;
        if (!(await saveChanges())) return;
        if (
            pendingAction ||
            (leavingCancelled && !showDiscardSaveConfirmDialog) ||
            reactiveClass?.isModified ||
            openClass() !== openBefore
        ) {
            return;
        }
        // Asked again if the user clicked another class during the save.
        showDiscardSaveConfirmDialog = false;
        editorState.selectedClassWorkspace.updateValue(
            workspaceOfClassToOpenNext,
        );
        editorState.selectedClassGraph.updateValue(graphOfClassToOpenNext);
        editorState.selectedClass.updateValue({
            type: classTypeOfClassToOpenNext,
            id: classToOpenNext,
        });
    }
</script>

<!--
  - @container lets the labels collapse based on this row's own width (the
  - class editor lives in a resizable split pane), not the viewport. Once the
  - row is too narrow, {labelHideClass} hides the labels so the buttons stay
  - readable as icon-only instead of clipping their text.
-->
<div class="@container flex items-center gap-1">
    <!--
      - grid-flow-col + auto-cols-fr makes every action button equal width
      - (matching the widest), while the grid stays content-sized so the row
      - is left-aligned instead of stretching to full width.
    -->
    <div class="grid auto-cols-fr grid-flow-col gap-1">
        <FaIconButton
            callOnClick={() => (showSHACLClassDialog = true)}
            icon={faDiagramProject}
            text="Constraints"
            labelClass={labelHideClass}
            title="View Constraints (SHACL)"
        />
        {#if !readonly}
            <FaIconButton
                callOnClick={() => saveChanges(reactiveClass)}
                icon={faFloppyDisk}
                text="Save"
                labelClass={labelHideClass}
                disabled={!reactiveClass.isValid || !reactiveClass.isModified}
                title="Save class"
            />
            <FaIconButton
                callOnClick={() => reactiveClass.reset()}
                icon={faRotateLeft}
                disabled={!reactiveClass.isModified}
                text="Reset"
                labelClass={labelHideClass}
                title="Reset changes"
            />
            <FaIconButton
                callOnClick={() => (showDeleteDependenciesDialog = true)}
                icon={faTrash}
                variant="danger"
                text="Delete"
                labelClass={labelHideClass}
                title="Delete class"
            />
        {/if}
    </div>
    <FaIconButton
        callOnClick={closeClassEditor}
        icon={faXmark}
        variant="contrast"
        containerClass="ml-auto w-auto"
        title="Close class editor"
    />
</div>

<SHACLClassSpecificPopUp
    {workspaceName}
    {schemaName}
    {reactiveClass}
    bind:showDialog={showSHACLClassDialog}
    class={reactiveClass}
/>
<DeleteDependenciesDialog
    {workspaceName}
    {schemaName}
    resourceUuid={reactiveClass.uuid.value}
    bind:showDialog={showDeleteDependenciesDialog}
/>

<DiscardCancelConfirmDialog
    bind:showDialog={showDiscardSaveConfirmDialog}
    onDiscard={handleDiscard}
    onSave={handleSave}
    onCancel={handleCancel}
    onOpenChange={open => !open && handleCancel()}
    disableSave={!reactiveClass?.isValid}
    hideSave={!!pendingAction}
/>
