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
    import { v4 as uuidv4 } from "uuid";

    let { gitImport } = $props();

    const inputClasses =
        "border-border bg-window-background focus:border-blue ring-none h-9 w-full rounded border-2 p-2 outline-none disabled:opacity-60";
    const id = uuidv4();
    const fieldIds = {
        name: `gitWorkspaceName-${id}`,
        repositoryUrl: `gitRepositoryUrl-${id}`,
        branch: `gitBranch-${id}`,
        path: `gitPath-${id}`,
        token: `gitToken-${id}`,
    };
</script>

<div class="mx-2 flex flex-col gap-1">
    <label for={fieldIds.name}>Name</label>
    <input
        class={inputClasses}
        type="text"
        id={fieldIds.name}
        placeholder="Workspace name"
        autocomplete="off"
        disabled={gitImport.fetching}
        value={gitImport.name}
        oninput={event => (gitImport.name = event.currentTarget.value)}
    />
    {#if gitImport.nameError && gitImport.name !== ""}
        <div class="text-red text-sm">{gitImport.nameError}</div>
    {/if}

    <label for={fieldIds.repositoryUrl} class="mt-2">Repository URL</label>
    <input
        class={inputClasses}
        type="url"
        id={fieldIds.repositoryUrl}
        placeholder="https://github.com/owner/repository.git"
        autocomplete="off"
        spellcheck="false"
        disabled={gitImport.fetching}
        bind:value={gitImport.repositoryUrl}
    />
    {#if gitImport.repositoryUrlError}
        <div class="text-red text-sm">{gitImport.repositoryUrlError}</div>
    {/if}

    <label for={fieldIds.branch} class="mt-2">Branch</label>
    <input
        class={inputClasses}
        type="text"
        id={fieldIds.branch}
        placeholder="Default branch of the repository"
        autocomplete="off"
        spellcheck="false"
        disabled={gitImport.fetching}
        bind:value={gitImport.branch}
    />

    <label for={fieldIds.path} class="mt-2">Path</label>
    <input
        class={inputClasses}
        type="text"
        id={fieldIds.path}
        placeholder="Folder in the repository, e.g. CGMES/RDFS. Empty: repository root"
        autocomplete="off"
        spellcheck="false"
        disabled={gitImport.fetching}
        bind:value={gitImport.path}
    />

    <label for={fieldIds.token} class="mt-2">Token</label>
    <input
        class={inputClasses}
        type="password"
        id={fieldIds.token}
        placeholder="Access token, only for private repositories"
        autocomplete="new-password"
        disabled={gitImport.fetching}
        bind:value={gitImport.token}
    />
    {#if gitImport.sendsTokenUnencrypted}
        <div class="text-orange text-sm">
            The URL starts with http://, so the token is sent unencrypted to the
            Git host.
        </div>
    {/if}
    <div class="text-nav-secondary-text text-sm">
        The token is used for this import only and is not stored.
    </div>

    {#if gitImport.fetching}
        <div class="mt-2 text-sm" role="status">Reading the repository...</div>
    {/if}
    {#if gitImport.error}
        <div class="text-red mt-2 text-sm" role="alert">{gitImport.error}</div>
    {/if}
</div>
