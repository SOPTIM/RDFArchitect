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
        faFile,
        faFolder,
        faFolderOpen,
    } from "@fortawesome/free-solid-svg-icons";
    import { untrack } from "svelte";
    import { SvelteSet } from "svelte/reactivity";
    import { Fa } from "svelte-fa";

    import TreeSelect from "$lib/components/TreeSelect.svelte";
    import { workspaceFilesIn } from "$lib/utils/gitWorkspaceImport.svelte.js";
    import { counted } from "$lib/utils/plural.js";

    let { gitImport, id } = $props();
    const revealed = new SvelteSet();
    // Reopening the step shows the selected folder, even in a tree with many pages.
    let query = $state(untrack(() => gitImport.normalizedPath.toLowerCase()));
    const folders = $derived(gitImport.preview.folders);
    const selected = $derived(gitImport.selectedFolder);
    const hasFiles = $derived(folders.some(folder => folder.files.length));

    // Git returns parents before children. Keep the ancestors of matching paths.
    const tree = $derived.by(() => {
        const children = new Map();
        const initiallyOpen = new Set();
        for (const folder of folders.toReversed()) {
            const path = folder.path;
            const nested = children.get(path) ?? [];
            const matches = path.toLowerCase().includes(query);
            if (!nested.length && !matches) continue;
            const slash = path.lastIndexOf("/");
            if (nested.length) initiallyOpen.add(path);
            const node = {
                id: path,
                name: path.slice(slash + 1) || "Repository root",
                folder,
                matches,
                children: nested.reverse(),
            };
            if (!path) return { nodes: [node], initiallyOpen };
            const parent = path.slice(0, Math.max(0, slash));
            if (!children.has(parent)) children.set(parent, []);
            children.get(parent).push(node);
        }
        return null;
    });
    let expanded = $derived(tree?.initiallyOpen);

    function rowClass({ folder }) {
        if (!folder.files.length) return "";
        return [
            "group hover:bg-button-hover-background hover:text-button-hover-text",
            selected === folder && "bg-lightblue text-default-text",
        ];
    }

    function counts(folder) {
        const workspaces = workspaceFilesIn(folder).length;
        const rdf = folder.files.length - folder.zipCount - workspaces;
        return [
            workspaces && counted(workspaces, "workspace"),
            rdf && `${rdf} RDFS`,
            folder.zipCount && `${folder.zipCount} ZIP`,
        ]
            .filter(Boolean)
            .join(" · ");
    }

    // Keep revealed files in place until the next search so a double-click stays on the same row.
    function filesOf({ folder, matches }) {
        return matches || revealed.has(folder) ? folder.files : [];
    }

    function filterByPath(value) {
        gitImport.path = value;
        query = gitImport.normalizedPath.toLowerCase();
        revealed.clear();
    }
</script>

{#snippet row({ folder, name, matches }, open, toggle)}
    {@const selectable = folder.files.length > 0}
    <button
        type="button"
        aria-disabled={!selectable}
        tabindex={selectable ? undefined : -1}
        aria-pressed={selected === folder && selectable}
        title={folder.path || "Repository root"}
        class="flex min-w-0 flex-1 items-center gap-2 px-1 py-1 text-left aria-disabled:opacity-50"
        class:cursor-pointer={!!toggle}
        onclick={() => {
            if (!selectable) return;
            gitImport.path = folder.path;
            if (matches) return;
            if (folder.path) {
                revealed.add(folder);
            } else {
                query = "";
                if (!open) expanded = new Set();
            }
        }}
        ondblclick={toggle}
    >
        <Fa
            icon={open ? faFolderOpen : faFolder}
            class="shrink-0 {selectable
                ? 'text-blue group-hover:text-inherit'
                : ''}"
        />
        <span class="flex-1 truncate whitespace-pre">{name}</span>
        <span
            class="text-nav-secondary-text shrink-0 text-xs group-hover:text-inherit"
        >
            {counts(folder)}
        </span>
    </button>
{/snippet}
{#snippet contents(files, depth)}
    {#each files as name (name)}
        <div
            class="text-nav-secondary-text flex items-center gap-2 py-1 text-sm"
            style:padding-left={depth * 14 + 20 + "px"}
        >
            <Fa icon={faFile} class="shrink-0" />
            <span class="truncate" title={name}>
                {name}
            </span>
        </div>
    {/each}
{/snippet}

<label for={id} class="mt-2 font-semibold">3. Folder</label>
<input
    {id}
    type="search"
    class="border-border bg-window-background focus:border-blue h-9 w-full rounded border-2 p-2 outline-none"
    placeholder="Search or enter a path"
    autocomplete="off"
    spellcheck="false"
    bind:value={() => gitImport.path, filterByPath}
/>
<div class="border-border mt-1 rounded border p-2">
    <div class="max-h-[32vh] overflow-auto" class:h-64={folders.length > 1}>
        {#if tree}
            <TreeSelect
                nodes={tree.nodes}
                bind:expanded
                itemsOf={filesOf}
                {rowClass}
                pageSize={200}
                {row}
                {contents}
            />
        {:else}
            <div class="text-nav-secondary-text p-2 text-sm">
                No matching folders.
            </div>
        {/if}
    </div>
</div>
{#if !hasFiles}
    <div class="text-nav-secondary-text text-sm">
        No workspace files, RDFS files or ZIP archives on this branch.
    </div>
{:else if gitImport.folderError}
    <div class="text-red text-sm" role="alert">
        {gitImport.folderError}
    </div>
{:else if selected?.path && !selected.files.length}
    <div class="text-nav-secondary-text text-sm">
        No matching files in this folder.
    </div>
{:else if !selected?.files.length && tree}
    <div class="text-nav-secondary-text text-sm">
        Select a folder from the list.
    </div>
{/if}
