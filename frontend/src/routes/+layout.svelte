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
    import "../app.css";
    import { faLock } from "@fortawesome/free-solid-svg-icons";
    import { Tooltip } from "bits-ui";
    import { onMount } from "svelte";
    import { Fa } from "svelte-fa";

    import {
        installBackendFetchInterceptor,
        probeBackendConnection,
    } from "$lib/api/backendConnectionMonitor.svelte.js";
    import {
        getSession,
        loadSnapshot as loadSnapshotAPI,
    } from "$lib/api/generated/index.ts";
    import { Menubar } from "$lib/components/bitsui/menubar";
    import BrandLogo from "$lib/components/BrandLogo.svelte";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import ToastContainer from "$lib/components/ToastContainer.svelte";
    import {
        PUBLIC_DESKTOP,
        PUBLIC_EMBED_SESSION_HANDSHAKE,
        PUBLIC_SHARE_SNAPSHOT_ENABLED,
    } from "$lib/config/runtime";
    import {
        refreshDesktopStatus,
        startDesktopSession,
    } from "$lib/desktop/desktopSession.svelte.js";
    import DesktopStoppedOverlay from "$lib/desktop/DesktopStoppedOverlay.svelte";
    import RecoveryDialog from "$lib/desktop/RecoveryDialog.svelte";
    import UnsavedIndicator from "$lib/desktop/UnsavedIndicator.svelte";
    import { isDialogOpen } from "$lib/dialog/openDialogs.js";
    import UndoConfirmDialog from "$lib/dialog/UndoConfirmDialog.svelte";
    import { installSessionHandshake } from "$lib/embedding/session-handshake.js";
    import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
    import { ownsKeyboardInput } from "$lib/eventhandling/keyboardTargets.js";
    import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import {
        dragHasFiles,
        endFileDrag,
        enterFileDrag,
        fileDragState,
        leaveFileDrag,
    } from "$lib/fileDragState.svelte.js";
    import { versionControlStore } from "$lib/stores/versionControlStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import {
        editorState,
        forceReloadTrigger,
    } from "../lib/sharedState.svelte.js";
    import DesktopPendingFiles from "./DesktopPendingFiles.svelte";
    import Edit from "./layout/menu-bar/Edit.svelte";
    import File from "./layout/menu-bar/File.svelte";
    import Help from "./layout/menu-bar/Help.svelte";
    import View from "./layout/menu-bar/View.svelte";
    import PasteClassesDialog from "./PasteClassesDialog.svelte";
    import Searchbar from "./Searchbar.svelte";

    import { goto } from "$app/navigation";
    import { page } from "$app/state";

    /** @type {{children?: import("svelte").Snippet}} */
    let { children } = $props();

    /**
     * What to call a page in the toolbar. Only for pages that are laid out like the editor and
     * would otherwise be mistaken for it; the editor itself puts its search there instead.
     */
    const PAGE_TITLES = {
        "/changelog": "Changelog",
        "/shacl": "Constraints Files",
    };

    let canUndo = $state(false);
    let canRedo = $state(false);
    let menubarValue = $state("");

    let isWorkspaceReadOnly = $state(false);

    let isLeftAltPressed = false;

    let selectedWorkspace = $derived(editorState.selectedWorkspace.getValue());

    let pageTitle = $derived(PAGE_TITLES[page.url.pathname] ?? "");

    $effect(async () => {
        editorState.selectedDiagram.subscribe();
        editorState.selectedClass.subscribe();
        editorState.selectedGraph.subscribe();
        editorState.selectedWorkspace.subscribe();
        forceReloadTrigger.subscribe();
        isWorkspaceReadOnly = selectedWorkspace
            ? await workspaceStore.isReadOnly(selectedWorkspace)
            : false;
    });

    $effect(async () => {
        forceReloadTrigger.subscribe();
        await fetchUndoRedo();
    });

    // Imports upload with XMLHttpRequest, which the fetch interceptor does not see, and end in a
    // reload of the editor.
    $effect(() => {
        forceReloadTrigger.subscribe();
        void refreshDesktopStatus();
    });

    $effect(() =>
        versionControlStore.subscribe(() => {
            canUndo = versionControlStore.knownSteppable("undo");
            canRedo = versionControlStore.knownSteppable("redo");
        }),
    );

    onMount(() => {
        installBackendFetchInterceptor();
        const snapshotToken = PUBLIC_SHARE_SNAPSHOT_ENABLED
            ? page.url.searchParams.get("snapshot")
            : null;
        // In a new browser session, parallel requests each get a session of their own and the last
        // answer's cookie stays. Loading the snapshot therefore takes the place of the probe.
        if (snapshotToken) {
            loadSnapshot(snapshotToken);
        } else {
            probeBackendConnection();
        }
        const stopDesktopSession = startDesktopSession();
        // Lets an embedding IDE read the workspaces of this very session; opt-in per deployment.
        const removeHandshake = installSessionHandshake({
            enabled: PUBLIC_EMBED_SESSION_HANDSHAKE,
            fetchSessionId: sessionId,
        });
        return () => {
            removeHandshake?.();
            stopDesktopSession();
        };
    });

    /** The backend session this browser is using, or null when it cannot be read. */
    async function sessionId() {
        const { data, error } = await getSession();
        return error ? null : (data?.id ?? null);
    }

    async function requestEnableEditing() {
        if (!selectedWorkspace || !isWorkspaceReadOnly) {
            return;
        }
        const { error } = await workspaceStore.updateReadonly(
            selectedWorkspace,
            false,
        );
        if (error) return;

        forceReloadTrigger.trigger();
        editorState.selectedClass.trigger();
        editorState.selectedDiagram.trigger();
        isWorkspaceReadOnly = false;
    }

    async function loadSnapshot(base64Token) {
        const { error, response } = await loadSnapshotAPI({
            path: { base64Token },
        });
        if (error) {
            toastStore.error(
                "Could not load snapshot",
                response
                    ? "The snapshot link is invalid or has expired."
                    : "The backend did not answer. Open the link again once it can be reached.",
            );
            return;
        }
        // Keep any model-selection params so a snapshot link can deep-link into a
        // workspace/schema/package or class (e.g. /?snapshot=...&class=<iri>).
        // Without a workspace of the session the editor would open the session's first
        // one, which need not be the snapshot, so the link opens nothing in that case.
        const workspace = await findLinkedWorkspace(
            base64Token,
            page.url.searchParams.get("workspace"),
        );
        if (!workspace) {
            toastStore.error(
                "Could not open snapshot",
                "The snapshot was loaded, but its workspace could not be found. Open the link again.",
            );
            return;
        }
        const forwarded = new URLSearchParams({ workspace });
        for (const key of ["schema", "package", "class"]) {
            const value = page.url.searchParams.get(key);
            if (value) {
                forwarded.set(key, value);
            }
        }
        await goto(`/mainpage?${forwarded}`);
        toastStore.success(
            "Snapshot loaded",
            "The shared snapshot has been loaded.",
        );
    }

    /**
     * The workspace a snapshot link opens: the requested one if the session has it, otherwise the
     * one the snapshot was loaded into, `SNAPSHOT_<workspace>_<token>`. `null` when the workspaces
     * cannot be listed or none matches.
     */
    async function findLinkedWorkspace(base64Token, requested) {
        const workspaces = (await workspaceStore.getWorkspaces(true)) ?? [];
        const names = workspaces.map(workspace => workspace.label);
        if (names.includes(requested)) {
            return requested;
        }
        return (
            names.find(
                name =>
                    name.startsWith("SNAPSHOT_") &&
                    name.endsWith(`_${base64Token}`),
            ) ?? null
        );
    }

    async function fetchUndoRedo() {
        await versionControlStore.refreshAfterReload(
            editorState.selectedWorkspace.getValue(),
        );
        canUndo = versionControlStore.knownSteppable("undo");
        canRedo = versionControlStore.knownSteppable("redo");
    }

    async function reload() {
        editorState.selectedWorkspace.trigger();
        editorState.selectedGraph.trigger();
        editorState.selectedClass.trigger();
        forceReloadTrigger.trigger();
    }

    function navigateHome() {
        editorState.reset();
        goto("/mainpage");
    }

    async function handleUndoRedo(isRedo) {
        if (isRedo && !canRedo) return;
        if (!isRedo && !canUndo) return;

        await eventStack.guardAction(async () => {
            const { error, skipped } = isRedo
                ? await versionControlStore.redo()
                : await versionControlStore.undo();

            if (!error && !skipped) {
                await reload();
            }
        });
    }

    async function handleKeydown(event) {
        if (event.code === "AltLeft") isLeftAltPressed = true;

        if (event.key === "Escape" && !event.defaultPrevented) {
            eventStack.executeNewestEvent();
            return;
        }
        // Chrome fires a keydown without a key when an entry of a datalist is picked.
        if (typeof event.key !== "string") {
            return;
        }

        const key = event.key.toLowerCase();
        const hasCtrl = event.ctrlKey || event.metaKey;
        const inputFocused = ownsKeyboardInput(event.target);

        const hasCtrlAltViaAltGr =
            event.getModifierState("AltGraph") && isLeftAltPressed;
        if (hasCtrl || hasCtrlAltViaAltGr) {
            // Selected page text is copied by the browser, not as the selected class.
            if (
                key === "c" &&
                !event.shiftKey &&
                !event.altKey &&
                window.getSelection()?.isCollapsed === false
            ) {
                return;
            }
            if (key === "z" || key === "y") {
                if (inputFocused) return;
                if (isDialogOpen()) {
                    return;
                }
                // Auto-repeat fires every thirty or so milliseconds and would
                // walk the whole history in a second. Only real presses count;
                // every one of those takes a step.
                if (event.repeat) {
                    event.preventDefault();
                    return;
                }
                event.preventDefault();
                await handleUndoRedo(
                    key === "y" || (key === "z" && event.shiftKey),
                );
                return;
            }
        }

        shortcutStore.handleEvent(event, { typing: inputFocused });
    }

    /**
     * Accepts dragged files on behalf of the whole window: without this, a drop next to a drop
     * zone opens the file in the tab and takes the editor with it. Behind a dialog it refuses the
     * drop instead, which the cursor says and which keeps the drop event from firing at all.
     */
    function handleWindowDragOver(event) {
        // A zone that takes the files has answered already; it decides the cursor, not the window.
        if (!dragHasFiles(event) || event.defaultPrevented) {
            return;
        }
        event.preventDefault();
        if (isDialogOpen() && event.dataTransfer) {
            event.dataTransfer.dropEffect = "none";
        }
    }

    /**
     * Clears a drag the browser never ended — cancelling with Esc does not reliably report a last
     * `dragleave`. A file drag suppresses mouse events, so one arriving now means it is over.
     */
    function endStrandedFileDrag() {
        if (fileDragState.active) {
            endFileDrag();
        }
    }

    function handleWindowDrop(event) {
        if (!dragHasFiles(event)) {
            return;
        }
        // Whoever took the drop has prevented it already; what still reaches the window landed
        // beside every zone and would otherwise be gone without a word.
        if (
            !event.defaultPrevented &&
            !isDialogOpen() &&
            page.url.pathname === "/mainpage"
        ) {
            toastStore.info(
                "Nothing imported",
                "Drop schemas on the schema navigation to import them.",
            );
        }
        event.preventDefault();
        endFileDrag();
    }
</script>

<svelte:window
    onkeydown={handleKeydown}
    onkeyup={e => {
        if (e.code === "AltLeft") isLeftAltPressed = false;
    }}
    onblur={() => {
        isLeftAltPressed = false;
    }}
    ondragenter={enterFileDrag}
    ondragover={handleWindowDragOver}
    ondragleave={leaveFileDrag}
    ondrop={handleWindowDrop}
    ondragend={endFileDrag}
    onmousemove={endStrandedFileDrag}
/>
<Tooltip.Provider delayDuration={150}>
    <div
        class="fixed top-0 left-0 flex h-screen max-h-screen w-screen flex-col"
    >
        {#if page.url.pathname !== "/"}
            <nav
                class="toolbar-surface toolbar-layout text-default-text relative h-12 min-h-12 w-full {pageTitle
                    ? 'toolbar-surface--named'
                    : ''}"
            >
                <div class="flex items-center">
                    <BrandLogo class="toolbar-brand" onclick={navigateHome} />

                    {#if page.url.pathname !== "/"}
                        <Menubar.Root
                            bind:value={menubarValue}
                            class="toolbar-menubar"
                        >
                            <File {isWorkspaceReadOnly} />
                            <Edit
                                {canRedo}
                                {canUndo}
                                {isWorkspaceReadOnly}
                                {reload}
                            />
                            <View />
                            <Help />
                        </Menubar.Root>
                    {/if}
                </div>

                <div class="min-w-0">
                    {#if page.url.pathname === "/mainpage"}
                        <Searchbar />
                    {:else if pageTitle}
                        <div class="truncate text-center text-sm font-semibold">
                            {pageTitle}
                        </div>
                    {/if}
                </div>

                <div class="flex items-center justify-end gap-2 pr-2">
                    {#if PUBLIC_DESKTOP}
                        <UnsavedIndicator />
                    {/if}
                    {#if isWorkspaceReadOnly}
                        <!-- ButtonControl fills its parent; this one is as wide as the button. -->
                        <div class="shrink-0">
                            <ButtonControl
                                callOnClick={requestEnableEditing}
                                height={9}
                                title="The workspace is read-only. Enable editing"
                            >
                                <span class="flex items-center gap-2">
                                    <Fa icon={faLock} fw />
                                    <span class="max-lg:sr-only">
                                        Enable Editing
                                    </span>
                                </span>
                            </ButtonControl>
                        </div>
                    {/if}
                </div>
            </nav>
        {/if}

        <div class="min-h-0 flex-1">
            {@render children?.()}
        </div>
    </div>
    <ToastContainer />
    {#if PUBLIC_DESKTOP}
        <DesktopStoppedOverlay />
        <RecoveryDialog />
        <DesktopPendingFiles />
    {/if}
    <UndoConfirmDialog />
    <PasteClassesDialog />
</Tooltip.Provider>
