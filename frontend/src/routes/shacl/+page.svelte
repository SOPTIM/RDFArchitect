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
        faListCheck,
        faPen,
        faRotateLeft,
        faTrash,
        faUpload,
    } from "@fortawesome/free-solid-svg-icons";
    import { onMount, tick, untrack } from "svelte";
    import { Fa } from "svelte-fa";
    import { Pane, Splitpanes } from "svelte-splitpanes";

    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import {
        countBySeverity,
        severityMeta,
    } from "$lib/components/validation/validationIssues.js";
    import { PUBLIC_DESKTOP } from "$lib/config/runtime";
    import { registerUnappliedEdits } from "$lib/desktop/desktopSession.svelte.js";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import DiscardCancelConfirmDialog from "$lib/dialog/DiscardCancelConfirmDialog.svelte";
    import { isDialogOpen } from "$lib/dialog/openDialogs.js";
    import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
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
    import ConstraintsFileProblems from "./ConstraintsFileProblems.svelte";
    import {
        checkAllFiles,
        checkFile,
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
    /** Counts the workspaces shown, so that a save can tell a switch from a rename. */
    let visit = 0;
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
    /** Set while the unsaved-changes dialog asks because another workspace was selected. */
    let askingForWorkspaceSwitch = false;
    let showUnsavedDialog = $state(false);
    let showStaleDialog = $state(false);
    let showDeleteDialog = $state(false);
    let showImportDialog = $state(false);
    let nameDialog = $state({ show: false, file: null });

    /**
     * The latest check of each file, by id: its `number` and `revision`, and `checking: true`,
     * `failed: true`, `outdated: true` or the `result`, a `ConstraintsFileFindingsDTO`. Emptied on
     * every reload, because a file's findings also depend on the other files and the schemas.
     */
    let checks = $state({});
    /** Counts the checks, so that an answer never replaces that of a check started later. */
    let latestCheck = 0;
    /** The number of the last check started before `checks` was emptied. */
    let lastForgottenCheck = 0;
    let checkingAll = $state(false);

    /** Counts the loads, so that only the latest one changes what is shown. */
    let latestLoad = 0;
    /** Counts the opens, so that only the latest one changes the editor. */
    let latestOpen = 0;
    /** Set while a file is being opened, which a load then leaves alone. */
    let opening = false;
    /** The saves in the order they were asked for; each waits for the one before. */
    let saves = Promise.resolve();

    /** The file and line the address asks for, opened once the list is there. */
    let requested = page.url.searchParams.get("file")
        ? {
              fileId: page.url.searchParams.get("file"),
              line: Number(page.url.searchParams.get("line")) || null,
          }
        : null;

    // A new address while the page is shown, such as after an import, opens its file once the
    // edits of the open file are saved or discarded.
    let handledAddress = page.url.search;

    const dirty = $derived(openFile !== null && text !== loaded.text);
    const shownFiles = $derived(
        files.filter(file =>
            file.name.toLowerCase().includes(filter.trim().toLowerCase()),
        ),
    );
    const openFileCheck = $derived(
        openFile && checks[openFile.id]?.revision === loaded.revision
            ? checks[openFile.id]
            : null,
    );

    // Another workspace selected while the open file has unsaved edits asks first; the file stays
    // until they are saved or discarded.
    $effect(() => {
        forceReloadTrigger.subscribe();
        const selected = editorState.selectedWorkspace.getValue();
        untrack(() => {
            if (dirty && selected !== workspace && !isDeleted()) {
                pendingAction = null;
                askingForWorkspaceSwitch = true;
                showUnsavedDialog = true;
            } else {
                load(selected);
            }
        });
    });

    $effect(() => {
        const selected = editorState.selectedWorkspace.getValue();
        if (!dirty && selected !== workspace) {
            untrack(() => load(selected));
        }
    });

    // Cancel, or closing the dialog without an answer, keeps the page's workspace selected, so that
    // the menus and undo act on the workspace the page shows.
    $effect(() => {
        if (!showUnsavedDialog) {
            untrack(() => {
                if (askingForWorkspaceSwitch) {
                    askingForWorkspaceSwitch = false;
                    void selectShownWorkspace();
                }
            });
        }
    });
    $effect(() => {
        const address = page.url.search;
        untrack(async () => {
            if (address === handledAddress) {
                return;
            }
            handledAddress = address;
            const fileId = page.url.searchParams.get("file");
            if (!fileId) {
                return;
            }
            const line = Number(page.url.searchParams.get("line")) || null;
            await forgetAddressedFile();
            if (editorState.selectedWorkspace.getValue() !== workspace) {
                // The workspace switch loads the list and opens the file.
                requested = { fileId, line };
                return;
            }
            await load(workspace);
            whenSaved(() => open(fileId, line));
        });
    });

    onMount(() => {
        const stopSavingOnMoves = versionControlStore.registerUnsavedChanges({
            isBusy: () => false,
            save: (target, move) => {
                if (!dirty) {
                    return Promise.resolve(true);
                }
                if (target !== workspace) {
                    toastStore.error(
                        "Unsaved edits",
                        `Save or discard the edits to "${openFile.name}" first.`,
                    );
                    return Promise.resolve(false);
                }
                if (move === "redo") {
                    // A save would drop the changes that can be redone.
                    toastStore.error(
                        "Unsaved edits",
                        `Discard the edits to "${openFile.name}" to redo.`,
                    );
                    return Promise.resolve(false);
                }
                // The move refreshes undo and redo itself.
                return save({ refresh: false }).then(result => result.saved);
            },
        });
        // Saving the workspace to a file saves the open file first, so the file holds what is shown.
        const stopWarningOnClose = registerUnappliedEdits(
            () => dirty,
            saveForWorkspaceFile,
        );
        // On the desktop, Ctrl+S saves the workspace, which saves the open file first.
        const stopSavingOnCtrlS = PUBLIC_DESKTOP
            ? () => {}
            : shortcutStore.register(
                  "saveConstraintsFile",
                  ["ctrl", "s"],
                  () => void save(),
                  {
                      isActive: () => dirty && !readOnly,
                      // A dialog on top, such as the name dialog, holds edits of its own.
                      whileTyping: () => !isDialogOpen(),
                      keepsEdits: true,
                  },
              );
        // The files of a renamed workspace keep their ids, so the open file stays as it is.
        const stopFollowingRenames = workspaceState.onRename(
            (name, newName) => {
                workspace = workspace === name ? newName : workspace;
            },
        );
        return () => {
            stopSavingOnMoves();
            stopWarningOnClose();
            stopSavingOnCtrlS();
            stopFollowingRenames();
        };
    });

    async function load(target) {
        const run = ++latestLoad;
        if (target !== workspace) {
            visit++;
            workspace = target;
            files = [];
            forgetChecks();
            close();
        }
        if (!target) {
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
        if (!list) {
            toastStore.error("Could not list the constraints files");
            return;
        }
        files = list;
        readOnly = !!isReadOnly;
        forgetChecks();
        if (requested) {
            const { fileId, line } = requested;
            requested = null;
            await forgetAddressedFile();
            await open(fileId, line);
            return;
        }
        if (opening) {
            return;
        }
        const current = files.find(file => file.id === openFile?.id);
        if (current && !dirty && current.revision !== loaded.revision) {
            await open(current.id);
        } else if (current) {
            openFile = current;
            // Other files or the schemas may have changed, and its findings with them.
            checkOpenFile();
        } else if (!dirty) {
            close();
        }
    }

    /** Drops the results of the checks, and the answers of those still running. */
    function forgetChecks() {
        checks = {};
        lastForgottenCheck = latestCheck;
    }

    /** Whether the page's workspace was deleted here, which leaves nothing to save edits to. */
    function isDeleted() {
        return (
            !editorState.selectedWorkspace.getValue() &&
            $workspaceStore.data?.every(({ label }) => label !== workspace)
        );
    }

    /** Selects the page's workspace again, unless it was deleted meanwhile. */
    async function selectShownWorkspace() {
        const workspaces = await workspaceStore.getWorkspaces(true);
        if (workspaces?.some(({ label }) => label === workspace)) {
            workspaceState.activate(workspace);
        }
    }

    function close() {
        openFile = null;
        loaded = { text: "", revision: "" };
        text = "";
    }

    async function open(fileId, line = null) {
        const request = ++latestOpen;
        const from = { workspace, text };
        opening = true;
        try {
            const read = await readFile(workspace, fileId);
            const listed = files.find(file => file.id === fileId);
            // A file changed elsewhere has another parse error than the list says.
            const list =
                read && read.revision !== listed?.revision
                    ? await listFiles(workspace)
                    : null;
            // Another open, a workspace switch or an edit made meanwhile wins over this open.
            if (
                request !== latestOpen ||
                workspace !== from.workspace ||
                text !== from.text
            ) {
                return;
            }
            if (!read) {
                toastStore.error("Could not open the file");
                return;
            }
            if (list) {
                files = list;
                forgetChecks();
            }
            openFile = files.find(file => file.id === fileId) ?? null;
            loaded = read;
            text = read.text;
            checkOpenFile();
            if (line) {
                await tick();
                editor?.reveal(line);
            }
        } finally {
            if (request === latestOpen) {
                opening = false;
            }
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

    /** Goes on with what the unsaved edits held up; edits made meanwhile are asked about again. */
    function runPendingAction() {
        const action = pendingAction;
        pendingAction = null;
        if (action) {
            whenSaved(action);
        }
    }

    /**
     * Saves the editor's text, one save at a time: a save waits for the one before, then stores
     * the text only if it still differs from the stored one, over the revision that save stored.
     *
     * @param {{overwrite?: boolean, refresh?: boolean, quiet?: boolean}} [options]
     *     `overwrite`: over any revision; `refresh`: reload undo and redo afterwards; `quiet`: leave
     *     an error other than a change made elsewhere to the caller instead of a toast
     * @returns {Promise<{saved: boolean, error?: string}>} whether the text is stored, and why
     *     not, unless the stale dialog says so
     */
    function save({ overwrite = false, refresh = true, quiet = false } = {}) {
        const target = { visit, fileId: openFile?.id };
        const result = saves.then(() =>
            saveNow(target, { overwrite, refresh, quiet }),
        );
        saves = result.catch(() => {});
        return result;
    }

    async function saveNow(target, { overwrite, refresh, quiet }) {
        const isOpen = () =>
            visit === target.visit && openFile?.id === target.fileId;
        // The file of this save was closed meanwhile, after its edits were saved or discarded.
        if (!isOpen() || !dirty) {
            return { saved: true };
        }
        const sent = text;
        const outcome = readOnly
            ? { error: `The workspace "${workspace}" is read-only.` }
            : await saveText(
                  workspace,
                  target.fileId,
                  sent,
                  overwrite ? "*" : loaded.revision,
              );
        // The editor may show another file by now; the reply must not become its saved state.
        const stillOpen = isOpen();
        if (outcome.stale) {
            showStaleDialog = stillOpen;
            return { saved: false };
        }
        if (!outcome.file) {
            if (!quiet) {
                toastStore.error("Save failed", outcome.error);
            }
            return { saved: false, error: outcome.error };
        }
        if (stillOpen) {
            loaded = { text: sent, revision: outcome.file.revision };
        }
        if (visit === target.visit) {
            replaceInList(outcome.file);
        }
        if (refresh) {
            // The reload checks the open file again.
            forceReloadTrigger.trigger();
        } else if (stillOpen) {
            checkOpenFile();
        }
        if (!outcome.file.parseError) {
            toastStore.success("Saved", `"${outcome.file.name}" was saved.`);
        }
        return { saved: true };
    }

    /**
     * Saves the open file before its workspace is saved to a workspace file.
     *
     * @param {string} target the workspace about to be saved
     * @returns {Promise<{name: string, error: string | null} | null>} `null` once nothing is left
     *     unsaved, otherwise the file and the error, `null` where the stale dialog already says so
     */
    async function saveForWorkspaceFile(target) {
        if (!dirty || target !== workspace) {
            return null;
        }
        const name = openFile.name;
        const result = await save({ quiet: true });
        return result.saved ? null : { name, error: result.error ?? null };
    }

    /**
     * Drops `file` and `line` from the address once they were acted on, so that reloading or going
     * back does not open that file again and the same link opens it once more.
     */
    async function forgetAddressedFile() {
        if (page.url.searchParams.has("file")) {
            handledAddress = "";
            await goto(page.url.pathname, { replace: true });
        }
    }

    /** Checks the stored text of the open file, unless it does not parse. */
    async function checkOpenFile() {
        if (!openFile || openFile.parseError) {
            return;
        }
        const fileId = openFile.id;
        const check = { number: ++latestCheck, revision: loaded.revision };
        checks[fileId] = { ...check, checking: true };
        const result = await checkFile(workspace, fileId);
        record(fileId, check.number, result, check.revision);
    }

    async function checkAll() {
        const from = visit;
        const number = ++latestCheck;
        checkingAll = true;
        const results = await checkAllFiles(workspace);
        checkingAll = false;
        if (visit !== from) {
            return;
        }
        if (!results) {
            toastStore.error("Could not check the files");
            return;
        }
        if (number <= lastForgottenCheck) {
            toastStore.info(
                "Results outdated",
                "The workspace changed during the check. Check all files again.",
            );
            return;
        }
        // A missing file in a successful workspace check was deleted elsewhere.
        const byId = new Map(results.map(result => [result.fileId, result]));
        files.forEach(file => record(file.id, number, byId.get(file.id)));
        const withErrors = results.filter(
            result => countBySeverity(result.findings).ERROR,
        ).length;
        toastStore.info(
            "Checked all files",
            `Files with errors: ${withErrors} of ${results.length}.`,
        );
    }

    /**
     * Keeps the answer of a check, unless the page was reloaded, a later check of the file started
     * or the page shows another revision of it by now.
     */
    function record(fileId, number, result, requestedRevision = null) {
        if (number <= lastForgottenCheck || number < checks[fileId]?.number) {
            return;
        }
        const revision =
            fileId === openFile?.id
                ? loaded.revision
                : files.find(file => file.id === fileId)?.revision;
        if (
            !revision ||
            (requestedRevision && requestedRevision !== revision)
        ) {
            return;
        }
        if (!result && requestedRevision) {
            checks[fileId] = { number, revision, failed: true };
        } else if (result?.revision !== revision) {
            checks[fileId] = { number, revision, outdated: true };
        } else {
            checks[fileId] = { number, revision, result };
        }
    }

    /** Returns the findings per severity of a file's check, if the check is of its listed revision. */
    function countsOf(file) {
        const check = checks[file.id];
        return check?.result && check.revision === file.revision
            ? countBySeverity(check.result.findings)
            : null;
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
                whenSaved(() => open(outcome.file.id));
            }
            forceReloadTrigger.trigger();
        }
    }

    async function deleteOpenFile() {
        const deleted = { workspace, fileId: openFile.id };
        if (!(await deleteFile(deleted.workspace, deleted.fileId))) {
            toastStore.error("Could not delete the file");
            return;
        }
        // Another file opened meanwhile stays, and so does this one if it was edited meanwhile.
        if (workspace === deleted.workspace) {
            files = files.filter(file => file.id !== deleted.fileId);
            if (openFile?.id === deleted.fileId && !dirty) {
                close();
            }
        }
        forceReloadTrigger.trigger();
    }

    async function download(file) {
        const read = await readFile(workspace, file.id);
        if (read) {
            saveFile(new Blob([read.text], { type: "text/turtle" }), file.name);
        }
    }

    beforeNavigate(navigation => {
        // Another file of this page is opened by the page itself, which asks first.
        if (!dirty || navigation.to?.url.pathname === page.url.pathname) {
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
            {#if workspace}
                <p class="truncate" title={`Workspace: ${workspace}`}>
                    <span class="text-text-subtle">Workspace</span>
                    <span class="font-semibold">{workspace}</span>
                </p>
            {/if}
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
            <FaIconButton
                icon={faListCheck}
                text={checkingAll ? "Checking …" : "Check all files"}
                disabled={!files.length || checkingAll}
                callOnClick={checkAll}
            />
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
                    {@const counts = countsOf(file)}
                    <li>
                        <button
                            class="hover:bg-button-hover-background flex w-full cursor-pointer items-center gap-2 rounded px-2 py-1 text-left {file.id ===
                            openFile?.id
                                ? 'bg-button-hover-background font-semibold'
                                : ''} {file.parseError ? 'text-red-text' : ''}"
                            title={file.parseError
                                ? `${file.name}: does not parse`
                                : counts
                                  ? `${file.name}: ${counts.ERROR} errors, ${counts.WARNING} warnings, ${counts.INFO} infos`
                                  : file.name}
                            onclick={() =>
                                file.id !== openFile?.id &&
                                whenSaved(() => open(file.id))}
                        >
                            <span class="min-w-0 flex-1 truncate">
                                {file.name}
                            </span>
                            {#if counts?.ERROR}
                                {@const meta = severityMeta("ERROR")}
                                <span
                                    class="flex shrink-0 items-center gap-1 text-xs {meta.text}"
                                    aria-label={meta.pluralLabel}
                                >
                                    <Fa icon={meta.icon} />{counts.ERROR}
                                </span>
                            {/if}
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
                            callOnClick={() =>
                                whenSaved(() => (showDeleteDialog = true))}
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
                {#if !openFile.parseError}
                    <ConstraintsFileProblems
                        check={openFileCheck}
                        unsaved={dirty}
                        onReveal={line => editor?.reveal(line)}
                    />
                {/if}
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
        askingForWorkspaceSwitch = false;
        text = loaded.text;
        runPendingAction();
    }}
    onSave={async () => {
        const switching = askingForWorkspaceSwitch;
        askingForWorkspaceSwitch = false;
        const { saved } = await save();
        if (showUnsavedDialog) {
            // Asked again meanwhile; the new answer counts.
            return;
        }
        if (saved) {
            runPendingAction();
            return;
        }
        pendingAction = null;
        if (switching) {
            await selectShownWorkspace();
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
    confirmOnEnter={false}
    onPrimary={() => save({ overwrite: true })}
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
