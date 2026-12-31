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
    import { faRotateLeft, faSave } from "@fortawesome/free-solid-svg-icons";

    import LoadingSpinner from "$lib/components/LoadingSpinner.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import DiscardCancelConfirmDialog from "$lib/dialog/DiscardCancelConfirmDialog.svelte";
    import { leavesForAnotherPage } from "$lib/utils/navigation.js";

    import { beforeNavigate } from "$app/navigation";

    let {
        showDialog = $bindable(),
        onOpen = () => {},
        onClose = () => {},
        size,
        /** Returns or resolves to true once the changes are saved. */
        saveChanges = () => true,
        discardChanges = () => {},
        hasChanges = false,
        isValid = true,
        readonly,
        title,
        titleBadge,
        children,
    } = $props();

    let showDiscardSaveConfirmDialog = $state(false);
    let saving = $state(false);

    function closeDialog(triggerConfirmDialog) {
        if (saving) return false;
        if (triggerConfirmDialog && hasChanges) {
            showDiscardSaveConfirmDialog = true;
            return false;
        }
        if (hasChanges) {
            discardChanges();
        }
        showDialog = false;
        onClose();
        return true;
    }

    /** Ignores keys during a save. Unlike disabled fields, this keeps the focus where it is. */
    function ignoreKeysWhileSaving(event) {
        if (saving) {
            event.preventDefault();
            event.stopPropagation();
        }
    }

    /** Ignores picks from a suggestion list during a save. The list lies above the spinner. */
    function ignorePicksWhileSaving(event) {
        if (saving && event.target.closest('[role="listbox"]')) {
            event.stopPropagation();
        }
    }

    ///////// confirm dialog  /////////

    function discardAndClose() {
        showDialog = false;
        discardChanges();
        onClose();
    }

    /** Saves once at a time. Resolves to whether the changes are saved. */
    async function save() {
        if (saving) return false;
        saving = true;
        try {
            return await saveChanges();
        } finally {
            saving = false;
        }
    }

    async function saveAndClose() {
        if (!(await save())) return;
        showDialog = false;
        onClose();
    }

    // Another page would take the dialog with it, so it asks as closing does.
    beforeNavigate(navigation => {
        if (showDialog && hasChanges && leavesForAnotherPage(navigation)) {
            navigation.cancel();
            closeDialog(true);
        }
    });
</script>

<svelte:window onclickcapture={ignorePicksWhileSaving} />

<ActionDialog
    bind:showDialog
    {onOpen}
    onClose={() => closeDialog(true)}
    {size}
    secondaryLabel={"Discard"}
    secondaryIcon={faRotateLeft}
    secondaryVariant={"danger"}
    onSecondary={() => discardChanges()}
    disableSecondary={!hasChanges || saving}
    primaryLabel={hasChanges ? "Save" : "No Changes"}
    onPrimary={save}
    closeOnPrimary={false}
    disablePrimary={!hasChanges || !isValid}
    primaryIcon={faSave}
    {readonly}
    {title}
    {titleBadge}
>
    <div
        class="contents"
        role="presentation"
        onkeydowncapture={ignoreKeysWhileSaving}
    >
        {#if saving}
            <div
                class="absolute inset-0 z-50 flex items-center justify-center bg-white/50"
            >
                <LoadingSpinner ariaLabel="Saving" />
            </div>
        {/if}
        {@render children?.()}
    </div>
</ActionDialog>
<DiscardCancelConfirmDialog
    bind:showDialog={showDiscardSaveConfirmDialog}
    onDiscard={discardAndClose}
    onSave={saveAndClose}
    disableSave={!hasChanges || !isValid}
/>
