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
        faClockRotateLeft,
        faDiagramProject,
        faFileImport,
        faFloppyDisk,
        faListCheck,
        faLock,
        faPen,
        faPenToSquare,
        faPlus,
        faRotateLeft,
        faRotateRight,
        faShare,
        faTags,
        faTrash,
        faPalette,
        faEye,
    } from "@fortawesome/free-solid-svg-icons";

    import { validateWorkspaceAndShowResult } from "$lib/actions/validationActions.js";
    import { ContextMenu } from "$lib/components/bitsui/contextmenu";
    import {
        PUBLIC_DESKTOP,
        PUBLIC_SHARE_SNAPSHOT_ENABLED,
    } from "$lib/config/runtime";
    import { saveWorkspace } from "$lib/desktop/saveWorkspace.js";
    import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
    import { versionControlStore } from "$lib/stores/versionControlStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { workspaceState } from "$lib/workspaceState.svelte.js";

    import ImportDialog from "../../ImportDialog.svelte";
    import NamespacesDialog from "../../NamespacesDialog.svelte";
    import NewGraphDialog from "../../NewGraphDialog.svelte";
    import RenameWorkspaceDialog from "../../RenameWorkspaceDialog.svelte";
    import SnapshotDialog from "../../SnapshotDialog.svelte";
    import WorkspaceDeleteDialog from "../../WorkspaceDeleteDialog.svelte";
    import CustomWorkspaceDiagramDialog from "../packageNavigation/custom-diagram-dialogs/CustomWorkspaceDiagramDialog.svelte";
    import SchemaColorsDialog from "./SchemaColorsDialog.svelte";

    import { goto } from "$app/navigation";

    let {
        workspaceName,
        readonly = false,
        showDeleteDialog = $bindable(false),
        showNewGraphDialog = $bindable(false),
        showImportDialog = $bindable(false),
    } = $props();

    let showRenameDialog = $state(false);
    let showNewDiagramDialog = $state(false);
    let showNamespacesDialog = $state(false);
    let showSnapshotDialog = $state(false);
    let showColorDialog = $state(false);
    let canUndo = $state(false);
    let canRedo = $state(false);

    // Undo and redo step through the history of the whole workspace, which is why they live in
    // its menu rather than in that of a schema. Asked whenever the menu opens, as any edit since
    // the last time may have changed the answer.
    async function loadHistoryEnds() {
        await versionControlStore.refresh(workspaceName);
        canUndo = await versionControlStore.canUndo(workspaceName);
        canRedo = await versionControlStore.canRedo(workspaceName);
    }

    async function step(direction) {
        const { error, skipped } =
            direction === "undo"
                ? await versionControlStore.undo(workspaceName)
                : await versionControlStore.redo(workspaceName);
        if (!error && !skipped) {
            forceReloadTrigger.trigger();
        }
    }

    /**
     * Opens the changelog on this workspace as a whole, rather than on the graph the editor was
     * last in: the menu was asked of the workspace, so that is what its history should show.
     * Switching goes through the workspace state, which keeps the editor's selection per
     * workspace — otherwise the editor would come back asking this workspace for the graph and
     * diagram of the one before. Unsaved class edits are asked about first, as switching closes the
     * class editor.
     */
    function showChangelog() {
        eventStack.guardAction(() => {
            workspaceState.activate(workspaceName);
            goto("/changelog?scope=workspace");
        });
    }

    async function toggleEditing(editingEnabled) {
        const succeeded = editingEnabled
            ? await workspaceStore.updateReadonly(workspaceName, false)
            : await workspaceStore.updateReadonly(workspaceName, true);
        if (!succeeded) {
            return;
        }
        forceReloadTrigger.trigger();
    }
</script>

<ContextMenu.Content onOpenAutoFocus={loadHistoryEnds}>
    {#if PUBLIC_DESKTOP}
        <ContextMenu.Item.Button
            onSelect={() => saveWorkspace(workspaceName)}
            faIcon={faFloppyDisk}
        >
            Save Workspace
        </ContextMenu.Item.Button>
        <ContextMenu.Item.Button
            onSelect={() => saveWorkspace(workspaceName, { saveAs: true })}
            faIcon={faFloppyDisk}
        >
            Save Workspace As…
        </ContextMenu.Item.Button>
        <ContextMenu.Separator />
    {/if}
    <ContextMenu.Item.Button
        onSelect={() => (showNewGraphDialog = true)}
        disabled={readonly}
        faIcon={faDiagramProject}
    >
        New Schema
    </ContextMenu.Item.Button>
    <ContextMenu.Item.Button
        onSelect={() => (showImportDialog = true)}
        disabled={readonly}
        faIcon={faFileImport}
        altText="Ctrl+I"
    >
        Import Schema (RDFS)
    </ContextMenu.Item.Button>
    <ContextMenu.Item.Button
        onSelect={() => (showNewDiagramDialog = true)}
        faIcon={faPlus}
    >
        New Workspace Diagram
    </ContextMenu.Item.Button>
    <ContextMenu.Separator />
    <ContextMenu.Item.Button
        onSelect={() => step("undo")}
        disabled={readonly || !canUndo}
        faIcon={faRotateLeft}
        altText="Ctrl+Z"
    >
        Undo
    </ContextMenu.Item.Button>
    <ContextMenu.Item.Button
        onSelect={() => step("redo")}
        disabled={readonly || !canRedo}
        faIcon={faRotateRight}
        altText="Ctrl+Y"
    >
        Redo
    </ContextMenu.Item.Button>
    <ContextMenu.Separator />
    <ContextMenu.Item.Button
        onSelect={() => (showNamespacesDialog = true)}
        faIcon={faTags}
        altText="Ctrl+Shift+A"
    >
        {#if readonly}
            View Namespaces
        {:else}
            Edit Namespaces
        {/if}
    </ContextMenu.Item.Button>
    <ContextMenu.Item.Button
        onSelect={() => (showColorDialog = true)}
        faIcon={readonly ? faEye : faPalette}
    >
        {#if readonly}
            View Schema Colors
        {:else}
            Edit Schema Colors
        {/if}
    </ContextMenu.Item.Button>
    {#if PUBLIC_SHARE_SNAPSHOT_ENABLED}
        <ContextMenu.Item.Button
            onSelect={() => (showSnapshotDialog = true)}
            faIcon={faShare}
            altText="Ctrl+Shift+S"
        >
            Share Snapshot
        </ContextMenu.Item.Button>
    {/if}
    <ContextMenu.Item.Button
        onSelect={() => validateWorkspaceAndShowResult(workspaceName)}
        faIcon={faListCheck}
    >
        Validate Workspace
    </ContextMenu.Item.Button>
    <ContextMenu.Item.Button
        onSelect={showChangelog}
        faIcon={faClockRotateLeft}
    >
        Workspace Changelog
    </ContextMenu.Item.Button>
    {#if readonly}
        <ContextMenu.Item.Button
            onSelect={() => toggleEditing(true)}
            faIcon={faPenToSquare}
            altText="Ctrl+Alt+R"
        >
            Enable Editing
        </ContextMenu.Item.Button>
    {:else}
        <ContextMenu.Item.Button
            onSelect={() => toggleEditing(false)}
            faIcon={faLock}
            altText="Ctrl+Alt+R"
        >
            Disable Editing
        </ContextMenu.Item.Button>
    {/if}
    <ContextMenu.Separator />
    <ContextMenu.Item.Button
        onSelect={() => (showRenameDialog = true)}
        disabled={readonly}
        faIcon={faPen}
        altText="Shift+F6"
    >
        Rename Workspace
    </ContextMenu.Item.Button>
    <ContextMenu.Item.Button
        onSelect={() => (showDeleteDialog = true)}
        faIcon={faTrash}
        variant="danger"
    >
        Delete Workspace
    </ContextMenu.Item.Button>
</ContextMenu.Content>

<NewGraphDialog
    bind:showDialog={showNewGraphDialog}
    lockedWorkspaceName={workspaceName}
/>
<ImportDialog
    bind:showDialog={showImportDialog}
    lockedWorkspaceName={workspaceName}
/>
<CustomWorkspaceDiagramDialog
    bind:showDialog={showNewDiagramDialog}
    lockedWorkspaceName={workspaceName}
/>
<NamespacesDialog
    bind:showDialog={showNamespacesDialog}
    lockedWorkspaceName={workspaceName}
/>
<SchemaColorsDialog bind:showDialog={showColorDialog} {workspaceName} />
{#if PUBLIC_SHARE_SNAPSHOT_ENABLED}
    <SnapshotDialog
        bind:showDialog={showSnapshotDialog}
        lockedWorkspaceName={workspaceName}
    />
{/if}
<RenameWorkspaceDialog bind:showDialog={showRenameDialog} {workspaceName} />
<WorkspaceDeleteDialog bind:showDialog={showDeleteDialog} {workspaceName} />
