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
        faDownload,
        faFileCirclePlus,
        faFloppyDisk,
        faPen,
        faRotateLeft,
        faTrash,
        faUpload,
    } from "@fortawesome/free-solid-svg-icons";
    import { onMount, tick, untrack } from "svelte";
    import { Pane, Splitpanes } from "svelte-splitpanes";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import { registerUnappliedEdits } from "$lib/desktop/desktopSession.svelte.js";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import DiscardCancelConfirmDialog from "$lib/dialog/DiscardCancelConfirmDialog.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import TurtleEditor from "$lib/monaco/TurtleEditor.svelte";
    import {
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";
    import { versionControlStore } from "$lib/stores/versionControlStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { saveFile } from "$lib/utils/fileUtils.ts";
    import { workspaceState } from "$lib/workspaceState.svelte.js";

    import ConstraintsFileNameDialog from "./ConstraintsFileNameDialog.svelte";
    import {
        createFile,
        deleteFile,
        listFiles,
        readFile,
        renameFile,
        saveText,
    } from "./constraintsFiles.js";
    import SHACLUploadDialog from "./SHACLUploadDialog.svelte";

    import { beforeNavigate, goto } from "$app/navigation";
    import { page } from "$app/state";

    /** The workspace whose files are listed. */
    let workspace = $state(null);
    let files = $state([]);
    let readOnly = $state(false);
    let filter = $state("");

    /** The `ConstraintsFileDTO` of the file in the editor. */
    let openFile = $state(null);
    /** The text and revision the editor's text is based on. */
    let loaded = $state({ text: "", revision: "" });
    let text = $state("");
    let editor = $state();

    let pendingAction = null;
    let showUnsavedDialog = $state(false);
    let showStaleDialog = $state(false);
    let showDeleteDialog = $state(false);
    let showImportDialog = $state(false);
    let nameDialog = $state({ show: false, file: null });

    /** Counts the loads, so that only the latest one changes what is shown. */
    let latestLoad = 0;
    /** Set while a file is being opened, which a load then leaves alone. */
    let opening = false;

    /** The file and line the address asks for, opened once the list is there. */
    let requested = page.url.searchParams.get("file")
        ? {
              fileId: page.url.searchParams.get("file"),
              line: Number(page.url.searchParams.get("line")) || null,
          }
        : null;

    const dirty = $derived(openFile !== null && text !== loaded.text);
    const shownFiles = $derived(
        files.filter(file =>
            file.name.toLowerCase().includes(filter.trim().toLowerCase()),
        ),
    );

    // The open file stays while it has unsaved edits, even if another workspace is selected.
    $effect(() => {
        forceReloadTrigger.subscribe();
        const target = dirty
            ? workspace
            : editorState.selectedWorkspace.getValue();
        untrack(() => load(target));
    });

    onMount(() => {
        const stopSavingOnMoves = versionControlStore.registerUnsavedChanges({
            isBusy: () => false,
            save: () => (dirty ? save() : Promise.resolve(true)),
        });
        const stopWarningOnClose = registerUnappliedEdits(() => dirty);
        return () => {
            stopSavingOnMoves();
            stopWarningOnClose();
        };
    });

    async function load(target) {
        const run = ++latestLoad;
        if (target !== workspace) {
            workspace = target;
            close();
        }
        if (!target) {
            files = [];
            // Opened by its address, the page activates a workspace as the editor does.
            await workspaceState.load();
            return;
        }
        const [list, isReadOnly] = await Promise.all([
            listFiles(target),
            workspaceStore.isReadOnly(target),
        ]);
        if (run !== latestLoad) {
            return;
        }
        files = list ?? [];
        readOnly = !!isReadOnly;
        if (requested) {
            const { fileId, line } = requested;
            requested = null;
            await open(fileId, line);
            return;
        }
        if (opening) {
            return;
        }
        const current = files.find(file => file.id === openFile?.id);
        if (!current) {
            close();
        } else if (!dirty && current.revision !== loaded.revision) {
            await open(current.id);
        } else {
            openFile = current;
        }
    }

    function close() {
        openFile = null;
        loaded = { text: "", revision: "" };
        text = "";
    }

    async function open(fileId, line = null) {
        opening = true;
        try {
            const read = await readFile(workspace, fileId);
            if (!read) {
                toastStore.error("Could not open the file");
                return;
            }
            openFile = files.find(file => file.id === fileId) ?? null;
            loaded = read;
            text = read.text;
            if (line) {
                await tick();
                editor?.reveal(line);
            }
        } finally {
            opening = false;
        }
    }

    /** Runs an action now, or after the user saved or discarded the unsaved edits. */
    function whenSaved(action) {
        if (!dirty) {
            action();
            return;
        }
        pendingAction = action;
        showUnsavedDialog = true;
    }

    function runPendingAction() {
        const action = pendingAction;
        pendingAction = null;
        action?.();
    }

    /**
     * Saves the editor's text over the revision it was based on, or over any revision with `*`.
     *
     * @returns {Promise<boolean>} whether the text was saved
     */
    async function save(revision = loaded.revision) {
        const sent = text;
        const outcome = await saveText(workspace, openFile.id, sent, revision);
        if (outcome.stale) {
            showStaleDialog = true;
            return false;
        }
        if (!outcome.file) {
            toastStore.error("Save failed", outcome.error);
            return false;
        }
        loaded = { text: sent, revision: outcome.file.revision };
        replaceInList(outcome.file);
        if (!outcome.file.parseError) {
            toastStore.success("Saved", `"${outcome.file.name}" was saved.`);
        }
        return true;
    }

    function replaceInList(file) {
        openFile = openFile?.id === file.id ? file : openFile;
        files = files.map(other => (other.id === file.id ? file : other));
    }

    async function submitName(name) {
        const renamed = nameDialog.file;
        const outcome = renamed
            ? await renameFile(workspace, renamed.id, name)
            : await createFile(workspace, name);
        if (outcome.conflict) {
            toastStore.error(
                "Name taken",
                `The workspace already has a file named "${outcome.conflict.name}".`,
            );
        } else if (outcome.error) {
            toastStore.error("Could not save the name", outcome.error);
        } else {
            await load(workspace);
            if (!renamed) {
                await open(outcome.file.id);
            }
        }
    }

    async function deleteOpenFile() {
        if (await deleteFile(workspace, openFile.id)) {
            files = files.filter(file => file.id !== openFile.id);
            close();
        } else {
            toastStore.error("Could not delete the file");
        }
    }

    async function download(file) {
        const read = await readFile(workspace, file.id);
        if (read) {
            saveFile(new Blob([read.text], { type: "text/turtle" }), file.name);
        }
    }

    beforeNavigate(navigation => {
        if (!dirty) {
            return;
        }
        navigation.cancel();
        const target = navigation.to?.url;
        if (!navigation.willUnload && target) {
            whenSaved(() => goto(target));
        }
    });
</script>

<Splitpanes theme="opencgmes-theme" class="flex h-full">
    <Pane size={25} maxSize={40} class="bg-window-background">
        <div class="flex h-full flex-col gap-2 p-2">
            <div class="flex gap-2">
                <FaIconButton
                    icon={faFileCirclePlus}
                    text="New"
                    disabled={!workspace || readOnly}
                    callOnClick={() =>
                        whenSaved(
                            () => (nameDialog = { show: true, file: null }),
                        )}
                />
                <FaIconButton
                    icon={faUpload}
                    text="Import"
                    disabled={!workspace || readOnly}
                    callOnClick={() => (showImportDialog = true)}
                />
            </div>
            <input
                class="border-border bg-window-background h-8 rounded border px-2"
                type="search"
                placeholder="Filter files"
                aria-label="Filter files"
                bind:value={filter}
            />
            <ul
                class="min-h-0 flex-1 overflow-x-hidden overflow-y-auto"
                aria-label="Files"
            >
                {#each shownFiles as file (file.id)}
                    <li>
                        <button
                            class="hover:bg-button-hover-background w-full cursor-pointer justify-start rounded px-2 py-1 text-left {file.id ===
                            openFile?.id
                                ? 'bg-button-hover-background font-semibold'
                                : ''} {file.parseError ? 'text-red-text' : ''}"
                            title={file.parseError
                                ? `${file.name}: does not parse`
                                : file.name}
                            onclick={() =>
                                file.id !== openFile?.id &&
                                whenSaved(() => open(file.id))}
                        >
                            <span class="min-w-0 truncate">{file.name}</span>
                        </button>
                    </li>
                {:else}
                    <li class="text-text-subtle px-2 text-sm">
                        {workspace
                            ? "No constraints files."
                            : "Select a workspace in the editor first."}
                    </li>
                {/each}
            </ul>
        </div>
    </Pane>
    <Pane size={75} class="bg-window-background h-full">
        {#if openFile}
            <div class="flex h-full flex-col gap-2 p-2">
                <div class="flex items-center gap-2">
                    <h1 class="min-w-0 flex-1 truncate text-lg font-semibold">
                        {openFile.name}{dirty ? " •" : ""}
                    </h1>
                    <div>
                        <FaIconButton
                            icon={faFloppyDisk}
                            text="Save"
                            disabled={!dirty || readOnly}
                            callOnClick={() => save()}
                        />
                    </div>
                    <div>
                        <FaIconButton
                            icon={faRotateLeft}
                            text="Discard"
                            disabled={!dirty}
                            callOnClick={() => (text = loaded.text)}
                        />
                    </div>
                    <div>
                        <FaIconButton
                            icon={faPen}
                            title="Rename"
                            disabled={readOnly}
                            callOnClick={() =>
                                (nameDialog = { show: true, file: openFile })}
                        />
                    </div>
                    <div>
                        <FaIconButton
                            icon={faDownload}
                            title="Download"
                            callOnClick={() => download(openFile)}
                        />
                    </div>
                    <div>
                        <FaIconButton
                            icon={faTrash}
                            title="Delete"
                            variant="danger"
                            disabled={readOnly}
                            callOnClick={() => (showDeleteDialog = true)}
                        />
                    </div>
                </div>
                {#if openFile.parseError}
                    {@const { line, column, message } = openFile.parseError}
                    <div
                        class="text-red-text bg-red-background border-red-border rounded border p-2 text-sm"
                        role="alert"
                    >
                        <p>
                            The saved text does not parse{line
                                ? ` (line ${line}, column ${column ?? "?"})`
                                : ""}. The class and property views skip this
                            file until it parses.
                        </p>
                        <p class="font-mono">{message}</p>
                        {#if line}
                            <button
                                class="cursor-pointer underline"
                                onclick={() => editor?.reveal(line)}
                            >
                                Go to line {line}
                            </button>
                        {/if}
                    </div>
                {/if}
                <div class="min-h-0 flex-1">
                    <TurtleEditor
                        bind:this={editor}
                        bind:value={text}
                        documentKey={openFile.id}
                        {readOnly}
                    />
                </div>
            </div>
        {:else}
            <div class="text-text-subtle p-4">
                {files.length
                    ? "Select a file to edit it."
                    : "Import or create a constraints file to edit it here."}
            </div>
        {/if}
    </Pane>
</Splitpanes>

<DiscardCancelConfirmDialog
    bind:showDialog={showUnsavedDialog}
    hideSave={readOnly}
    onCancel={() => (pendingAction = null)}
    onDiscard={() => {
        text = loaded.text;
        runPendingAction();
    }}
    onSave={async () => {
        if (await save()) {
            runPendingAction();
        } else {
            pendingAction = null;
        }
    }}
/>

<ActionDialog
    bind:showDialog={showStaleDialog}
    title="File changed elsewhere"
    secondaryLabel="Reload"
    onSecondary={() => {
        showStaleDialog = false;
        open(openFile.id);
    }}
    primaryLabel="Overwrite"
    primaryVariant="danger"
    onPrimary={() => save("*")}
>
    <p class="mx-2">
        "{openFile?.name}" was changed since it was opened here. Reload it and
        lose the edits made here, or overwrite it with them.
    </p>
</ActionDialog>

<ActionDialog
    bind:showDialog={showDeleteDialog}
    title={`Delete "${openFile?.name}"?`}
    primaryLabel="Delete"
    primaryVariant="danger"
    onPrimary={deleteOpenFile}
>
    <p class="mx-2">Undo brings the file back.</p>
</ActionDialog>

<ConstraintsFileNameDialog
    bind:showDialog={nameDialog.show}
    title={nameDialog.file ? "Rename File" : "New File"}
    initialName={nameDialog.file?.name ?? ""}
    otherNames={files
        .filter(file => file.id !== nameDialog.file?.id)
        .map(file => file.name)}
    onSubmit={submitName}
/>

<SHACLUploadDialog
    bind:showDialog={showImportDialog}
    lockedWorkspaceName={workspace}
/>
