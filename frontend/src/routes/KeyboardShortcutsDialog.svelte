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
    import { faKeyboard } from "@fortawesome/free-solid-svg-icons";

    import {
        PUBLIC_DESKTOP,
        PUBLIC_SHARE_SNAPSHOT_ENABLED,
    } from "$lib/config/runtime";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";

    let { showDialog = $bindable() } = $props();

    const sections = [
        {
            title: "File",
            shortcuts: [
                ...(PUBLIC_DESKTOP
                    ? [
                          {
                              description: "Open Workspace",
                              keys: ["Ctrl", "O"],
                          },
                          {
                              description: "Save Workspace",
                              keys: ["Ctrl", "S"],
                          },
                          {
                              description: "Save Workspace As",
                              keys: ["Ctrl", "Shift", "S"],
                          },
                      ]
                    : []),
                { description: "Import Schema (RDFS)", keys: ["Ctrl", "I"] },
                { description: "Export Schema (RDFS)", keys: ["Ctrl", "E"] },
                {
                    description: "Import Constraints Files",
                    keys: ["Ctrl", "Shift", "I"],
                },
                {
                    description: "Export Generated Constraints (SHACL)",
                    keys: ["Ctrl", "Shift", "E"],
                },
                {
                    description: "Export Documentation",
                    keys: ["Ctrl", "Alt", "H"],
                },
                ...(PUBLIC_SHARE_SNAPSHOT_ENABLED
                    ? [
                          {
                              description: "Share Snapshot",
                              keys: ["Ctrl", "Shift", "S"],
                          },
                      ]
                    : []),
            ],
        },
        {
            title: "Edit",
            shortcuts: [
                { description: "Undo", keys: ["Ctrl", "Z"] },
                { description: "Redo", keys: ["Ctrl", "Y"] },
                { description: "Save Class", keys: ["Ctrl", "S"] },
                ...(PUBLIC_DESKTOP
                    ? []
                    : [
                          {
                              description: "Save Constraints File",
                              keys: ["Ctrl", "S"],
                          },
                      ]),
                { description: "New Class", keys: ["Shift", "N"] },
                { description: "New Package", keys: ["Alt", "N"] },
                { description: "Edit Package", keys: ["Ctrl", "Shift", "K"] },
                { description: "Copy Class", keys: ["Ctrl", "C"] },
                { description: "Delete Class", keys: ["Del"] },
                { description: "Paste", keys: ["Ctrl", "V"] },
                {
                    description: "Paste without Attributes/Enum Entries",
                    keys: ["Ctrl", "Shift", "V"],
                },
                {
                    description: "Paste without Associations",
                    keys: ["Ctrl", "Alt", "V"],
                },
                {
                    description: "Paste Bare",
                    keys: ["Ctrl", "Shift", "Alt", "V"],
                },
                {
                    description: "Enable / Disable Editing",
                    keys: ["Ctrl", "Alt", "R"],
                },
                {
                    description: "Edit Namespaces",
                    keys: ["Ctrl", "Shift", "A"],
                },
                {
                    description: "New / Edit Profile Header",
                    keys: ["Ctrl", "Alt", "P"],
                },
                {
                    description: "Add Bend Point at Cursor",
                    keys: ["Ctrl", "Q"],
                },
                {
                    description: "Delete Edge Point at Cursor",
                    keys: ["Ctrl", "Shift", "Q"],
                },
            ],
        },
        {
            title: "View",
            shortcuts: [
                {
                    description: "Compare Schemas",
                    keys: ["Ctrl", "Shift", "C"],
                },
                { description: "Changelog", keys: ["Ctrl", "Shift", "H"] },
                { description: "Migrate Schema", keys: ["Ctrl", "Shift", "M"] },
                {
                    description: "Validate Schema",
                    keys: ["Ctrl", "Shift", "D"],
                },
                {
                    description: "Constraints Files",
                    keys: ["Ctrl", "Shift", "L"],
                },
            ],
        },
        {
            title: "Diagram",
            shortcuts: [
                { description: "Open Class", keys: ["Click"] },
                { description: "Mark Property", keys: ["Click"] },
                {
                    description: "Open Property or Association Label",
                    keys: ["Double-Click"],
                },
                {
                    description: "Add Class to Selection",
                    keys: ["Shift", "Click"],
                },
                {
                    description: "Toggle Class in Selection",
                    keys: ["Ctrl", "Click"],
                },
                {
                    description: "Open Class instead of Property",
                    keys: ["Alt", "Click"],
                },
                { description: "Select with Box", keys: ["Drag"] },
                {
                    description: "Add to Selection with Box",
                    keys: ["Shift", "Drag"],
                },
                {
                    description: "Toggle Selection with Box",
                    keys: ["Ctrl", "Drag"],
                },
                { description: "Move View", keys: ["Right-Drag"] },
                {
                    description: "Clear Marking, then Selection",
                    keys: ["Escape"],
                },
            ],
        },
        {
            title: "General",
            shortcuts: [
                { description: "Focus Search", keys: ["Ctrl", "F"] },
                { description: "Keyboard Shortcuts", keys: ["?"] },
                { description: "Confirm Dialog", keys: ["Enter"] },
                { description: "Close Dialog", keys: ["Escape"] },
                { description: "Settings", keys: ["Ctrl", "Alt", "S"] },
            ],
        },
    ];
</script>

<ActionDialog
    bind:showDialog
    title="Keyboard Shortcuts"
    titleIcon={faKeyboard}
    readonly
    size="w-full max-w-3xl h-2/3"
>
    <div
        class="mx-2 flex h-full flex-col gap-6 overflow-y-auto py-2 sm:flex-row sm:gap-x-6"
    >
        <div class="flex flex-1 flex-col gap-6">
            {#each sections.slice(0, 2) as section}
                <div>
                    <h3
                        class="text-default-text mb-2 text-sm font-semibold tracking-wide uppercase opacity-60"
                    >
                        {section.title}
                    </h3>
                    <div class="flex flex-col gap-1">
                        {#each section.shortcuts as shortcut}
                            <div
                                class="flex items-center justify-between rounded px-2 py-1 hover:bg-black/5"
                            >
                                <span class="text-default-text text-sm">
                                    {shortcut.description}
                                </span>
                                <div class="flex items-center gap-1">
                                    {#each shortcut.keys as key, i}
                                        {#if i > 0}
                                            <span
                                                class="text-default-text text-xs opacity-50"
                                            >
                                                +
                                            </span>
                                        {/if}
                                        <kbd
                                            class="border-border bg-window-background text-default-text rounded border px-2 py-0.5 font-mono text-xs shadow-sm"
                                        >
                                            {key}
                                        </kbd>
                                    {/each}
                                </div>
                            </div>
                        {/each}
                    </div>
                </div>
            {/each}
        </div>

        <div class="flex flex-1 flex-col gap-6">
            {#each sections.slice(2) as section}
                <div>
                    <h3
                        class="text-default-text mb-2 text-sm font-semibold tracking-wide uppercase opacity-60"
                    >
                        {section.title}
                    </h3>
                    <div class="flex flex-col gap-1">
                        {#each section.shortcuts as shortcut}
                            <div
                                class="flex items-center justify-between rounded px-2 py-1 hover:bg-black/5"
                            >
                                <span class="text-default-text text-sm">
                                    {shortcut.description}
                                </span>
                                <div class="flex items-center gap-1">
                                    {#each shortcut.keys as key, i}
                                        {#if i > 0}
                                            <span
                                                class="text-default-text text-xs opacity-50"
                                            >
                                                +
                                            </span>
                                        {/if}
                                        <kbd
                                            class="border-border bg-window-background text-default-text rounded border px-2 py-0.5 font-mono text-xs shadow-sm"
                                        >
                                            {key}
                                        </kbd>
                                    {/each}
                                </div>
                            </div>
                        {/each}
                    </div>
                </div>
            {/each}
        </div>
    </div>
</ActionDialog>
