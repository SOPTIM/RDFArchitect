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
    import FileSelectButton from "$lib/components/FileSelectButton.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import {
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";

    import { importFile, showFileOnPage } from "./constraintsFiles.js";

    let { showDialog = $bindable(), lockedWorkspaceName = null } = $props();

    let workspaceName = $state(null);
    let file = $state(null);
    /** The file whose name the upload has, while the user decides whether to replace it. */
    let holder = $state(null);
    let showReplaceDialog = $state(false);

    function onOpen() {
        workspaceName =
            lockedWorkspaceName ?? editorState.selectedWorkspace.getValue();
        file = null;
    }

    async function importSelected() {
        const outcome = await importFile(workspaceName, file);
        if (outcome.conflict) {
            holder = outcome.conflict;
            showReplaceDialog = true;
            return;
        }
        await report(outcome);
    }

    async function replaceHolder() {
        await report(await importFile(workspaceName, file, holder));
    }

    async function report(outcome) {
        if (outcome.file?.parseError) {
            // Stored like a saved text that does not parse: the page shows its error.
            forceReloadTrigger.trigger({ schemasUnchanged: true });
            await showFileOnPage(workspaceName, outcome.file.id);
        } else if (outcome.file) {
            toastStore.success(
                "Constraints imported",
                `"${outcome.file.name}" is in the workspace "${workspaceName}".`,
            );
            forceReloadTrigger.trigger({ schemasUnchanged: true });
        } else if (outcome.stale || outcome.conflict) {
            toastStore.error(
                "Import failed",
                `"${holder.name}" was changed meanwhile. Import the file again.`,
            );
        } else {
            toastStore.error("Import failed", outcome.error);
        }
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    primaryLabel="Import"
    disablePrimary={!file || !workspaceName}
    onPrimary={importSelected}
    title="Import Constraints File"
>
    <div class="mx-2 flex h-full flex-col space-y-4">
        <p>
            {#if workspaceName}
                Adds a constraints file to the workspace <span
                    class="font-semibold"
                >
                    {workspaceName}
                </span>
                . Turtle, RDF/XML and N-Triples are accepted. Turtle that does not
                parse is added with its error.
            {:else}
                Select a workspace first.
            {/if}
        </p>
        <FileSelectButton bind:file />
    </div>
</ActionDialog>

<ActionDialog
    bind:showDialog={showReplaceDialog}
    title={`Replace "${holder?.name}"?`}
    primaryLabel="Replace"
    primaryVariant="danger"
    onPrimary={replaceHolder}
>
    <p class="mx-2">
        The workspace already has a file with this name. Replacing it changes
        its text; undo brings the old text back.
    </p>
</ActionDialog>
