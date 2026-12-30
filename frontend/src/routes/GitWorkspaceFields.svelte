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
    import { faCheck, faChevronDown } from "@fortawesome/free-solid-svg-icons";
    import { Fa } from "svelte-fa";

    import ComboBoxEditControl from "$lib/components/ComboBoxEditControl.svelte";
    import { counted } from "$lib/utils/plural.js";

    import GitFolderPicker from "./GitFolderPicker.svelte";

    let { gitImport } = $props();
    const id = $props.id();

    const inputClasses =
        "border-border bg-window-background focus:border-blue ring-none h-9 w-full rounded border-2 p-2 outline-none disabled:opacity-60";
    const fieldId = $derived(id + gitImport.step);

    // The field is disabled while a request runs and loses the focus.
    $effect(() => {
        if (gitImport.starting) return;
        const input = document.getElementById(fieldId);
        input?.focus();
        if (gitImport.step === "branch") input?.select();
    });
</script>

{#snippet errorMessage(message)}
    <div
        class="text-red text-sm"
        role="alert"
        {@attach node => node.scrollIntoView?.({ block: "nearest" })}
    >
        {message}
    </div>
{/snippet}

{#snippet field(key, label, placeholder = undefined)}
    <label for={fieldId} class:font-semibold={key !== "repositoryUrl"}>
        {label}
    </label>
    <input
        class={inputClasses}
        type={key === "repositoryUrl" ? "url" : "text"}
        id={fieldId}
        {placeholder}
        autocomplete="off"
        spellcheck="false"
        disabled={gitImport.starting}
        bind:value={gitImport[key]}
    />
{/snippet}

{#snippet summary(step, label, value, detail = undefined)}
    <div class="border-border flex items-center gap-2 border-b py-2">
        <Fa icon={faCheck} class="text-green-text" />
        <div class="min-w-0 flex-1">
            <div class="text-nav-secondary-text text-xs">
                {label}{detail ? ` · ${detail}` : ""}
            </div>
            <div class="break-all whitespace-pre-wrap">{value}</div>
        </div>
        <button
            type="button"
            class="text-blue cursor-pointer hover:underline disabled:opacity-50"
            disabled={gitImport.starting}
            aria-label="Edit {label}"
            onclick={() => gitImport.edit(step)}
        >
            Edit
        </button>
    </div>
{/snippet}

<div
    class="mx-2 flex max-h-[calc(95vh-11rem)] flex-col gap-1 overflow-y-auto px-1"
>
    {#if gitImport.step === "repository"}
        <h3 class="font-semibold">1. Repository</h3>
        {@render field("repositoryUrl", "Repository URL")}
        {#if gitImport.repositoryUrlError}
            <div class="text-red text-sm">{gitImport.repositoryUrlError}</div>
        {/if}

        <label for={id + "token"} class="mt-2">Token (optional)</label>
        <input
            class={inputClasses}
            type="password"
            id={id + "token"}
            autocomplete="off"
            data-1p-ignore
            data-lpignore="true"
            data-bwignore
            disabled={gitImport.starting}
            bind:value={gitImport.token}
        />
        {#if gitImport.sendsTokenUnencrypted}
            <div class="text-orange text-sm">
                HTTP sends the token unencrypted.
            </div>
        {/if}
        <div class="text-nav-secondary-text text-sm">
            The token is not stored.
        </div>
    {:else}
        {@render summary(
            "repository",
            "Repository",
            gitImport.repositoryUrl.trim(),
            gitImport.token.trim() ? "Token provided" : "No token",
        )}
        {#if gitImport.step === "branch"}
            <div class="relative mt-2 [&_input]:pr-6">
                <ComboBoxEditControl
                    id={fieldId}
                    label="2. Branch"
                    placeholder="Search branches"
                    bind:value={gitImport.branch}
                    optionValues={gitImport.branches}
                    showAllForSelection
                    maxVisibleOptions={100}
                    disabled={gitImport.starting}
                >
                    {#snippet item(option)}
                        {option}{option === gitImport.defaultBranch
                            ? " (default)"
                            : ""}
                    {/snippet}
                </ComboBoxEditControl>
                <span
                    class="text-nav-secondary-text pointer-events-none absolute right-3 bottom-2"
                >
                    <Fa icon={faChevronDown} size="xs" />
                </span>
            </div>
            <div class="text-nav-secondary-text text-sm">
                {#if gitImport.branch && !gitImport.validBranch}
                    Choose a branch from the list.
                {:else if !gitImport.defaultBranch}
                    No default branch.
                {/if}
            </div>
        {:else}
            {@render summary(
                "branch",
                "Branch",
                gitImport.branch,
                gitImport.preview?.commitId.slice(0, 8),
            )}
            {#if gitImport.step === "folder" && gitImport.withoutPreview}
                {@render field("path", "3. Folder", "Repository root")}
                <div class="text-nav-secondary-text text-sm">
                    This branch is too large to list its folders. Enter the path
                    of the folder, for example CGMES/RDFS.
                </div>
            {:else if gitImport.step === "folder"}
                {@const folders = gitImport.preview.folders}
                {@const selected = gitImport.selectedFolder}
                <label for={fieldId} class="mt-2 font-semibold">
                    3. Folder
                </label>
                <GitFolderPicker
                    id={fieldId}
                    {folders}
                    {selected}
                    bind:path={gitImport.path}
                >
                    {#snippet hint(hasMatches)}
                        {#if !folders.some(folder => folder.files.length)}
                            <div class="text-nav-secondary-text text-sm">
                                No workspace files, RDFS files or ZIP archives
                                on this branch.
                            </div>
                        {:else if gitImport.folderError}
                            <div class="text-red text-sm" role="alert">
                                {gitImport.folderError}
                            </div>
                        {:else if selected?.path && !selected.files.length}
                            <div class="text-nav-secondary-text text-sm">
                                No matching files in this folder.
                            </div>
                        {:else if !selected?.files.length && hasMatches}
                            <div class="text-nav-secondary-text text-sm">
                                Select a folder from the list.
                            </div>
                        {/if}
                    {/snippet}
                </GitFolderPicker>
            {:else}
                {@render summary(
                    "folder",
                    "Folder",
                    gitImport.path || "Repository root",
                    gitImport.selectedFolder &&
                        counted(gitImport.selectedFolder.files.length, "file"),
                )}
                {#if gitImport.workspaceFiles.length}
                    <p
                        class="bg-background-subtle mt-2 rounded p-2 text-sm wrap-anywhere"
                    >
                        RDFArchitect will open <strong>
                            {gitImport.workspaceFiles[0]}
                        </strong>
                        and check its schemas against RDFS files with matching names.
                        Changes in those files will be ignored.
                    </p>
                {/if}
                {@render field("name", "4. Workspace name")}
                {#if gitImport.nameError && gitImport.name !== ""}
                    {@render errorMessage(gitImport.nameError)}
                {/if}
            {/if}
        {/if}
    {/if}
    {#if gitImport.error}
        {@render errorMessage(gitImport.error)}
    {/if}
</div>
