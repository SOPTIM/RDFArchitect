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
    import { v4 as uuidv4 } from "uuid";

    import ImportJobPanel from "$lib/components/ImportJobPanel.svelte";
    import { PUBLIC_GIT_IMPORT_ENABLED } from "$lib/config/runtime";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { GitWorkspaceImport } from "$lib/utils/gitWorkspaceImport.svelte.js";
    import { importJobButtons } from "$lib/utils/importJob.svelte.js";
    import { workspaceState } from "$lib/workspaceState.svelte.js";

    import GitWorkspaceFields from "./GitWorkspaceFields.svelte";
    import XmiImportDialog from "./XmiImportDialog.svelte";

    let { showDialog = $bindable(), existingNames = [] } = $props();

    const Tab = { EMPTY: "empty", GIT: "git" };

    const workspaceInputId = `workspaceName-${uuidv4()}`;
    const invalidCharacters = /[/\\?#]/;
    const gitImport = new GitWorkspaceImport();

    let activeTab = $state(Tab.EMPTY);
    let workspaceNameUserInput = $state("");
    let showXmiImportDialog = $state(false);
    let handedOverName = $state("");

    const trimmedName = $derived(workspaceNameUserInput.trim());
    const nameExists = $derived(
        existingNames.some(workspace => workspace.label === trimmedName),
    );
    const nameHasInvalidCharacters = $derived(
        invalidCharacters.test(trimmedName),
    );
    const disableSubmit = $derived(
        !trimmedName || nameExists || nameHasInvalidCharacters,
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
            disablePrimary: disableSubmit,
            closeOnPrimary: true,
            secondaryLabel: "From XMI…",
            onSecondary: importFromXmi,
            disableSecondary: nameHasInvalidCharacters,
            size: undefined,
        };
    }

    function gitDialogProps() {
        const jobButtons = importJobButtons(gitImport.job, {
            busyLabel: "Create Workspace",
            onClose: closeAfterGitImport,
        });
        if (jobButtons) {
            return {
                ...jobButtons,
                size: gitResolvingPrefixes ? "w-1/2" : undefined,
            };
        }
        return {
            primaryLabel: gitImport.starting
                ? "Starting..."
                : "Create Workspace",
            onPrimary: () => gitImport.start(),
            disablePrimary: !gitImport.canStart,
            closeOnPrimary: false,
            secondaryLabel: undefined,
            size: undefined,
        };
    }

    async function onOpen() {
        workspaceNameUserInput = "";
        activeTab = Tab.EMPTY;
        gitImport.reset();
        const workspaces = (await workspaceStore.getWorkspaces()) ?? [];
        gitImport.existingNames = workspaces.map(workspace => workspace.label);
    }

    function onClose() {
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
        showDialog = false;
        showXmiImportDialog = true;
    }

    async function createWorkspace() {
        if (!(await workspaceState.create(trimmedName))) {
            return;
        }
        forceReloadTrigger.trigger();
    }

    function closeAfterGitImport() {
        showDialog = false;
        onClose();
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    {...dialogProps}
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
            {#if nameExists}
                <div class="mt-1 mb-1 h-6 text-sm">
                    Workspace already exists
                </div>
            {:else if nameHasInvalidCharacters}
                <div class="mt-1 mb-1 h-6 text-sm">
                    Name must not contain / \ ? or #
                </div>
            {/if}
        </div>
    {/if}
</ActionDialog>

<XmiImportDialog
    bind:showDialog={showXmiImportDialog}
    initialWorkspaceName={handedOverName}
/>
