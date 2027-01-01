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
        faArrowsRotate,
        faForward,
        faXmark,
    } from "@fortawesome/free-solid-svg-icons";

    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import FilePickerZone from "$lib/components/FilePickerZone.svelte";
    import SelectedFileRow from "$lib/components/SelectedFileRow.svelte";
    import SkippedFilesNotice from "$lib/components/SkippedFilesNotice.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import AlertDialog from "$lib/dialog/AlertDialog.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import {
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";
    import { counted } from "$lib/utils/plural.js";

    import { importFiles, showFileOnPage } from "./constraintsFiles.js";

    let { showDialog = $bindable(), lockedWorkspaceName = null } = $props();

    let workspaceName = $state(null);
    /** The selected files; no two have the same name. */
    let files = $state.raw([]);
    /** What the last selection held that is not imported. */
    let skipped = $state([]);
    /** The `RefusedUploadDTO`s of the last import. */
    let refused = $state([]);
    let importing = $state(false);

    /** The files of the last import and the `ConstraintsFileDTO`s it could replace. */
    let attempt = $state.raw({ files: [], replaced: [] });
    /** The `TakenNameDTO`s of the last import, while the user decides about them. */
    let taken = $state([]);
    let showTakenDialog = $state(false);

    function onOpen() {
        workspaceName =
            lockedWorkspaceName ?? editorState.selectedWorkspace.getValue();
        files = [];
        skipped = [];
        refused = [];
    }

    function addFiles(selected, folderNames = []) {
        const names = new Set(files.map(file => file.name));
        const added = [];
        skipped = folderNames.map(name => `${name} (folder)`);
        for (const file of selected) {
            if (names.has(file.name)) {
                skipped.push(`${file.name} (already in the list)`);
            } else {
                names.add(file.name);
                added.push(file);
            }
        }
        files = [...files, ...added];
    }

    function removeFiles(names) {
        files = files.filter(file => !names.includes(file.name));
        refused = refused.filter(({ fileName }) => !names.includes(fileName));
    }

    async function importSelected(selected, replaced = []) {
        attempt = { files: selected, replaced };
        importing = true;
        const outcome = await importFiles(workspaceName, selected, replaced);
        importing = false;
        refused = outcome.refused ?? [];
        if (outcome.taken) {
            taken = outcome.taken;
            showTakenDialog = true;
        } else if (outcome.files) {
            showDialog = false;
            await report(outcome.files);
        } else if (outcome.stale) {
            toastStore.error(
                "Nothing imported",
                "A file to replace was changed, renamed or deleted meanwhile. Import again to use the files as they are now.",
            );
        } else if (outcome.error) {
            toastStore.error("Import failed", outcome.error);
        }
    }

    function replaceTaken() {
        showTakenDialog = false;
        importSelected(attempt.files, [
            ...attempt.replaced,
            ...taken.map(({ holder }) => holder),
        ]);
    }

    function skipTaken() {
        showTakenDialog = false;
        const names = taken.map(({ fileName }) => fileName);
        importSelected(
            attempt.files.filter(file => !names.includes(file.name)),
            attempt.replaced,
        );
    }

    async function report(imported) {
        forceReloadTrigger.trigger();
        const broken = imported.filter(file => file.parseError).length;
        if (imported.length === 1 && broken) {
            // Stored like a saved text that does not parse: the page shows its error.
            await showFileOnPage(workspaceName, imported[0].id);
            return;
        }
        const what =
            imported.length === 1
                ? `"${imported[0].name}" is`
                : `${imported.length} files are`;
        toastStore.success(
            "Constraints imported",
            `${what} in the workspace "${workspaceName}".` +
                (broken ? ` Files that do not parse: ${broken}.` : ""),
        );
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    onClose={() => (importing ? false : undefined)}
    primaryLabel={importing ? "Importing…" : "Import"}
    disablePrimary={!files.length || !workspaceName || importing}
    closeOnPrimary={false}
    onPrimary={() => importSelected(files)}
    title="Import Constraints Files"
>
    <div class="mx-2 flex h-full max-h-[80vh] flex-col space-y-3">
        <p>
            {#if workspaceName}
                Workspace:
                <span class="font-semibold">{workspaceName}</span>
            {:else}
                Select a workspace first.
            {/if}
        </p>
        <FilePickerZone
            multiple
            accept=".ttl,.rdf,.xml,.owl,.nt"
            prompt="or drag and drop files"
            onFiles={addFiles}
        >
            <p class="text-font-secondary mt-2 text-xs">
                Turtle, RDF/XML and N-Triples are accepted, from several folders
                one after another. Turtle that does not parse is added with its
                error.
            </p>
            <SkippedFilesNotice
                heading="Skipped, these are not added to the list:"
                names={skipped}
            />
        </FilePickerZone>
        <SkippedFilesNotice
            heading="Nothing was imported, because of these files:"
            names={refused.map(
                ({ fileName, reason }) => `${fileName}: ${reason}`,
            )}
            placement="max-h-48 shrink-0 overflow-y-auto"
        >
            <div class="mt-2 h-7 w-48">
                <ButtonControl
                    height={7}
                    callOnClick={() =>
                        removeFiles(refused.map(({ fileName }) => fileName))}
                >
                    Remove from the list
                </ButtonControl>
            </div>
        </SkippedFilesNotice>
        {#if files.length}
            <p class="text-font-secondary text-sm">
                {counted(files.length, "file")} selected
            </p>
            <div class="min-h-0 space-y-2 overflow-y-auto">
                {#each files as file (file.name)}
                    <SelectedFileRow
                        value={file.name}
                        disabled
                        onRemove={() => removeFiles([file.name])}
                    />
                {/each}
            </div>
        {/if}
    </div>
</ActionDialog>

<AlertDialog bind:showDialog={showTakenDialog} data-dialog-layer>
    {#snippet title()}
        <span class="text-default-text text-lg leading-9 font-semibold">
            {taken.length === 1
                ? `Replace "${taken[0].holder.name}"?`
                : `Replace ${taken.length} files?`}
        </span>
    {/snippet}
    {#snippet description()}
        <span class="text-text-subtle text-sm">
            The workspace already has {taken.length === 1
                ? "a file with this name"
                : "files with these names"}. Replacing changes the text; undo
            brings the old text back.
        </span>
    {/snippet}
    {#if taken.length > 1}
        <ul class="mx-2 mb-3 max-h-60 list-disc overflow-y-auto pl-5 text-sm">
            {#each taken as { fileName, holder } (fileName)}
                <li class="break-all">{holder.name}</li>
            {/each}
        </ul>
    {/if}
    <div class="flex flex-row justify-end gap-2 px-2 pb-2">
        <div>
            <FaIconButton
                callOnClick={() => (showTakenDialog = false)}
                icon={faXmark}
                text="Cancel"
            />
        </div>
        {#if taken.length < attempt.files.length}
            <div>
                <FaIconButton
                    callOnClick={skipTaken}
                    icon={faForward}
                    text="Skip"
                    title="Import the other files only"
                />
            </div>
        {/if}
        <div>
            <FaIconButton
                callOnClick={replaceTaken}
                icon={faArrowsRotate}
                variant="danger"
                text="Replace"
            />
        </div>
    </div>
</AlertDialog>
