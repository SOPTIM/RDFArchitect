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
    /** The tabs of the dialog, by the value `initialTab` takes. */
    export const Tab = { EMPTY: "empty", GIT: "git" };
</script>

<script>
    import { v4 as uuidv4 } from "uuid";

    import ImportJobPanel from "$lib/components/ImportJobPanel.svelte";
    import { PUBLIC_GIT_IMPORT_ENABLED } from "$lib/config/runtime";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { GitWorkspaceImport } from "$lib/utils/gitWorkspaceImport.svelte.js";
    import {
        importJobButtons,
        newWorkspaceNameError,
    } from "$lib/utils/importJob.svelte.js";
    import { hasInvalidCharacters } from "$lib/utils/workspaceName.js";
    import { workspaceState } from "$lib/workspaceState.svelte.js";

    import GitWorkspaceFields from "./GitWorkspaceFields.svelte";
    import XmiImportDialog from "./XmiImportDialog.svelte";

    let { showDialog = $bindable(), initialTab = Tab.EMPTY } = $props();

    const workspaceInputId = `workspaceName-${uuidv4()}`;
    const gitImport = new GitWorkspaceImport();

    let activeTab = $state(Tab.EMPTY);
    let workspaceNameUserInput = $state("");
    let showXmiImportDialog = $state(false);
    let handedOverName = $state("");

    const trimmedName = $derived(workspaceNameUserInput.trim());
    const nameError = $derived(
        newWorkspaceNameError(workspaceNameUserInput, gitImport.existingNames),
    );

    const gitProgress = $derived(gitImport.job.progress);
    const gitResolvingPrefixes = $derived(
        gitProgress?.awaitingPrefixResolution ?? false,
    );
    const showsGitTab = $derived(
        PUBLIC_GIT_IMPORT_ENABLED && activeTab === Tab.GIT,
    );

    const dialogProps = $derived(
        showsGitTab ? gitDialogProps() : emptyDialogProps(),
    );

    function emptyDialogProps() {
        return {
            primaryLabel: "Create Workspace",
            onPrimary: createWorkspace,
            disablePrimary: nameError !== "",
            closeOnPrimary: true,
            secondaryLabel: "From XMI…",
            onSecondary: importFromXmi,
            disableSecondary: hasInvalidCharacters(trimmedName),
            size: undefined,
        };
    }

    function gitDialogProps() {
        const jobButtons = importJobButtons(gitImport.job, {
            busyLabel: "Create Workspace",
            onClose: closeDialog,
        });
        if (jobButtons) {
            return {
                ...jobButtons,
                size: gitResolvingPrefixes ? "w-1/2" : undefined,
            };
        }
        const previousStep = {
            branch: "repository",
            folder: "branch",
            name: "folder",
        }[gitImport.step];
        const canGoBack = previousStep && !gitImport.starting;
        return {
            primaryLabel: gitImport.starting
                ? {
                      repository: "Loading branches…",
                      branch: "Reading repository…",
                      name: "Starting…",
                  }[gitImport.step]
                : gitImport.step === "name"
                  ? "Create Workspace"
                  : "Next",
            onPrimary: () => gitImport.next(),
            disablePrimary: !gitImport.canContinue,
            closeOnPrimary: false,
            secondaryLabel: canGoBack ? "Back" : "Cancel",
            onSecondary: canGoBack
                ? () => gitImport.edit(previousStep)
                : closeDialog,
            size: "w-[36rem] max-w-[95vw] max-h-[95vh]",
        };
    }

    async function onOpen() {
        workspaceNameUserInput = "";
        activeTab = initialTab;
        gitImport.reset();
        const workspaces = (await workspaceStore.getWorkspaces()) ?? [];
        gitImport.existingNames = workspaces.map(workspace => workspace.label);
    }

    function onClose() {
        if (gitProgress && !gitProgress.finished) {
            if (!gitProgress.cancelling) gitImport.job.cancel();
            return false;
        }
        workspaceNameUserInput = "";
        void gitImport.dismiss();
        gitImport.reset();
    }

    /**
     * Hands the name over to the export import, which creates the workspace from a model. This
     * dialog closes as it does so: two open at once stack their backdrops, and the name has to be
     * held on to because closing resets the input it came from.
     */
    function importFromXmi() {
        handedOverName = trimmedName;
        closeDialog();
        showXmiImportDialog = true;
    }

    async function createWorkspace() {
        const name = trimmedName;
        onClose();
        if (!(await workspaceState.create(name))) {
            return;
        }
        forceReloadTrigger.trigger();
    }

    /**
     * Ignores the second click of a double click on a button. The first click can change the step,
     * which puts another button under the pointer.
     *
     * @param {MouseEvent} event
     */
    function ignoreRepeatedClick(event) {
        if (event.detail > 1 && event.target.closest("button")) {
            event.stopPropagation();
        }
    }

    function closeDialog() {
        showDialog = false;
        onClose();
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    {...dialogProps}
    closeOnInteractOutside={false}
    onclickcapture={ignoreRepeatedClick}
    title="New Workspace"
>
    {#if PUBLIC_GIT_IMPORT_ENABLED && gitProgress === null}
        <div
            class="border-border mx-2 mb-3 flex gap-1 border-b"
            role="tablist"
            aria-label="Kind of workspace"
        >
            {#each [{ tab: Tab.EMPTY, label: "Empty Workspace" }, { tab: Tab.GIT, label: "Workspace from Git" }] as { tab, label }}
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === tab}
                    class={`-mb-px cursor-pointer border-b-2 px-3 py-1 ${activeTab === tab ? "border-blue text-default-text font-medium" : "text-nav-secondary-text hover:text-default-text border-transparent"}`}
                    disabled={gitImport.starting}
                    onclick={() => (activeTab = tab)}
                >
                    {label}
                </button>
            {/each}
        </div>
    {/if}
    {#if showsGitTab}
        {#if gitProgress}
            <ImportJobPanel job={gitImport.job} />
        {:else}
            <GitWorkspaceFields {gitImport} />
        {/if}
    {:else}
        <div class="mx-2 flex h-full flex-col">
            <label for={workspaceInputId} class="mb-1">Name</label>
            <input
                class="border-border bg-window-background focus:border-blue ring-none h-9 w-full rounded border-2 p-2 outline-none"
                type="text"
                id={workspaceInputId}
                placeholder="Workspace name"
                autocomplete="off"
                bind:value={workspaceNameUserInput}
            />
            {#if trimmedName && nameError}
                <div class="mt-1 mb-1 h-6 text-sm">{nameError}</div>
            {/if}
        </div>
    {/if}
</ActionDialog>

<XmiImportDialog
    bind:showDialog={showXmiImportDialog}
    initialWorkspaceName={handedOverName}
/>
