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
    import { faClockRotateLeft } from "@fortawesome/free-solid-svg-icons";
    import { onMount } from "svelte";

    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import {
        discardRecoveredWorkspace,
        listRecoveredWorkspaces,
    } from "./desktopApi.js";
    import { desktopSession } from "./desktopSession.svelte.js";
    import {
        RecoveredWorkspaceGoneError,
        restoreRecoveredWorkspace,
    } from "./recovery.js";

    /**
     * The backend run in which the dialog was put off. Local storage is shared by all windows of
     * the app, so neither a reload nor another window of that run asks again; the next start is a
     * new run and asks.
     */
    const POSTPONED_RUN_KEY = "rdfarchitect.recovery.postponedRun";

    const savedAtFormat = new Intl.DateTimeFormat(undefined, {
        dateStyle: "medium",
        timeStyle: "short",
    });

    let showDialog = $state(false);
    let recovered = $state([]);
    /** The id of the kept workspace being restored or discarded right now. */
    let busy = $state(null);
    let offered = false;

    // The run is known once the first heartbeat is answered.
    $effect(() => {
        const run = desktopSession.instanceId;
        if (offered || !run || recovered.length === 0) {
            return;
        }
        offered = true;
        showDialog = postponedRun() !== run;
    });

    onMount(async () => {
        try {
            recovered = await listRecoveredWorkspaces();
        } catch (error) {
            console.warn(
                "[RecoveryDialog] Could not list kept workspaces",
                error,
            );
        }
    });

    function postponedRun() {
        try {
            return localStorage.getItem(POSTPONED_RUN_KEY);
        } catch {
            // Storage can be switched off in the browser; then every window asks.
            return null;
        }
    }

    function postpone() {
        if (recovered.length === 0 || !desktopSession.instanceId) {
            return;
        }
        try {
            localStorage.setItem(POSTPONED_RUN_KEY, desktopSession.instanceId);
        } catch (error) {
            console.warn("[RecoveryDialog] Could not remember Later", error);
        }
    }

    function later() {
        postpone();
        showDialog = false;
    }

    async function restore(entry) {
        busy = entry.id;
        try {
            const existing = (await workspaceStore.getWorkspaces(true)) ?? [];
            const name = await restoreRecoveredWorkspace(
                entry,
                existing.map(workspace => workspace.label),
            );
            toastStore.success(
                "Workspace restored",
                `"${name}" is back. Save it to keep it.`,
            );
            forget(entry);
        } catch (error) {
            if (error instanceof RecoveredWorkspaceGoneError) {
                toastStore.info(
                    "Already restored",
                    `"${entry.workspaceName}" was restored or discarded in another window.`,
                );
                forget(entry);
                return;
            }
            console.error("[RecoveryDialog] Restoring failed", error);
            toastStore.error(
                "Restore failed",
                `Could not restore "${entry.workspaceName}". ${error?.message ?? ""}`,
            );
        } finally {
            busy = null;
        }
    }

    async function discard(entry) {
        busy = entry.id;
        try {
            await discardRecoveredWorkspace(entry.id);
            forget(entry);
        } catch (error) {
            toastStore.error(
                "Discard failed",
                `Could not discard "${entry.workspaceName}". ${error?.message ?? ""}`,
            );
        } finally {
            busy = null;
        }
    }

    function forget(entry) {
        recovered = recovered.filter(other => other.id !== entry.id);
        if (recovered.length === 0) {
            showDialog = false;
        }
    }
</script>

<ActionDialog
    bind:showDialog
    title="Restore Unsaved Workspaces"
    titleIcon={faClockRotateLeft}
    primaryLabel="Later"
    onPrimary={later}
    onClose={postpone}
    size="w-1/3"
>
    <div class="mx-2 flex flex-col gap-3 text-sm">
        <p>
            RDFArchitect stopped while these workspaces had changes that were
            not saved. Restore them to carry on, then save them to a file.
            “Later” asks again at the next start.
        </p>
        <ul class="flex flex-col gap-2" data-enter-skip>
            {#each recovered as entry (entry.id)}
                <li
                    class="border-border flex items-center gap-3 rounded border px-3 py-2"
                >
                    <div class="min-w-0 flex-1">
                        <div class="truncate font-medium">
                            {entry.workspaceName}
                        </div>
                        <div class="text-font-secondary text-xs">
                            Kept {savedAtFormat.format(new Date(entry.savedAt))}
                        </div>
                    </div>
                    <div class="h-8 w-24">
                        <ButtonControl
                            callOnClick={() => restore(entry)}
                            disabled={busy !== null}
                        >
                            {busy === entry.id ? "Restoring…" : "Restore"}
                        </ButtonControl>
                    </div>
                    <div class="h-8 w-24">
                        <ButtonControl
                            variant="danger"
                            callOnClick={() => discard(entry)}
                            disabled={busy !== null}
                        >
                            Discard
                        </ButtonControl>
                    </div>
                </li>
            {/each}
        </ul>
    </div>
</ActionDialog>
