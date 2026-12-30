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
    import { faUpload, faXmark } from "@fortawesome/free-solid-svg-icons";
    import { tick } from "svelte";

    import CheckBoxEditControl from "$lib/components/CheckBoxEditControl.svelte";
    import ComboBoxEditControl from "$lib/components/ComboBoxEditControl.svelte";
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import InfoBox from "$lib/components/InfoBox.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import AlertDialog from "$lib/dialog/AlertDialog.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import { isInvalidGitRepositoryUrl } from "$lib/models/reactive/validity-rules/validityFunctions.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { workspaceArchiveMediaType } from "$lib/utils/fileUtils.ts";
    import { GitBrowser } from "$lib/utils/gitBrowser.svelte.js";
    import { sendsTokenUnencrypted } from "$lib/utils/gitToken.js";
    import {
        gitBranchRef,
        normalizeGitPath,
    } from "$lib/utils/gitWorkspaceImport.svelte.js";

    import GitFolderPicker from "./GitFolderPicker.svelte";

    let { showDialog = $bindable(), workspaceName } = $props();

    const id = $props.id();
    const inputClasses =
        "border-border bg-window-background focus:border-blue h-9 w-full rounded border-2 p-2 outline-none disabled:opacity-60";

    let target = $state(emptyTarget());
    let browser = $state.raw(new GitBrowser(() => target));
    let showFolders = $state(false);
    let exporting = $state(false);
    let error = $state("");
    let showConfirmation = $state(false);
    /** @type {{ divergedFiles: string[], reformattedFiles: string[], licenseTextFound: boolean }} */
    let confirmation = $state(noConfirmation());
    let keepLicenseText = $state(true);
    /** @type {import("$lib/api/generated").GitExportResultDto | undefined} */
    let result = $state();

    const urlError = $derived(
        target.repositoryUrl.trim()
            ? isInvalidGitRepositoryUrl(target.repositoryUrl)[0]
            : undefined,
    );
    const authorIncomplete = $derived(
        !target.authorName.trim() !== !target.authorEmail.trim(),
    );

    const selectedFolder = $derived(
        browser.folders?.find(
            folder => folder.path === normalizeGitPath(target.path),
        ),
    );

    /** Windows and macOS cannot keep two folders that differ only in case. */
    const similarFolder = $derived(
        browser.folders?.find(
            folder =>
                folder.path.toLowerCase() ===
                normalizeGitPath(target.path).toLowerCase(),
        ),
    );

    const replaces = $derived(confirmation.divergedFiles.length > 0);

    function noConfirmation() {
        return {
            divergedFiles: [],
            reformattedFiles: [],
            licenseTextFound: false,
        };
    }

    function emptyTarget() {
        return {
            repositoryUrl: "",
            token: "",
            branch: "",
            path: "",
            fileName: "",
            message: "",
            authorName: "",
            authorEmail: "",
        };
    }

    async function onOpen() {
        target = emptyTarget();
        error = "";
        browser = new GitBrowser(() => target);
        showFolders = false;
        result = undefined;
        const opened = target;
        const link = await workspaceStore.getGitLink(workspaceName);
        const untouched = Object.values(opened).every(value => value === "");
        if (!link || target !== opened || !untouched) return;
        target.repositoryUrl = link.repositoryUrl;
        target.branch = link.branch;
        target.path = link.path;
        target.fileName = link.workspaceFileName ?? "";
    }

    // The push cannot be taken back, so its result has to be seen.
    function onClose() {
        if (exporting) return false;
        showConfirmation = false;
        browser.stop();
        target = emptyTarget();
    }

    async function exportToGit(choices = {}) {
        browser.stop();
        exporting = true;
        error = "";
        const answer = await workspaceStore.exportToGit(workspaceName, {
            ...target,
            repositoryUrl: target.repositoryUrl.trim(),
            branch: gitBranchRef(target.branch.trim()),
            ...choices,
        });
        exporting = false;
        if (answer.error) {
            if (answer.error.problem === "CONFIRMATION_REQUIRED") {
                confirmation = answer.error;
                keepLicenseText = true;
                showConfirmation = true;
                return;
            }
            error = answer.error.message;
            // The fields are disabled during the export and lose the focus.
            await tick();
            focusToken();
            return;
        }
        const { git, schemaFiles, notices } = answer.data;
        toastStore.success(
            "Export to Git complete",
            `Workspace "${workspaceName}" was pushed to branch "${git.branch}" as commit ${git.commitId.slice(0, 7)}. RDFS files written: ${schemaFiles.length}.`,
        );
        target = emptyTarget();
        if (notices.length > 0) {
            result = answer.data;
        } else {
            showDialog = false;
        }
    }

    async function browseBranches() {
        if (!(await browser.loadBranches()) || isTyping()) return;
        await tick();
        const input = document.getElementById(id + "branch");
        input?.focus();
        // A click opens the list.
        input?.click();
    }

    async function browseFolders() {
        if (showFolders && browser.folders) {
            showFolders = false;
            return;
        }
        if (!browser.folders && !(await browser.loadFolders())) return;
        showFolders = true;
        await tick();
        if (!isTyping()) document.getElementById(id + "path")?.focus();
    }

    /** The fields stay editable while a list loads. */
    function isTyping() {
        return !!document.activeElement?.matches("input, textarea");
    }

    function focusToken() {
        // The error message at the end of the form has to stay in view.
        document.getElementById(id + "token")?.focus({ preventScroll: true });
    }

    function confirm() {
        showConfirmation = false;
        exportToGit({
            replaceDivergedFiles: replaces,
            reformatFiles: !replaces,
            keepLicenseText,
        });
    }
</script>

{#snippet field(key, label, options)}
    <label for={id + key} class="mt-2">{label}</label>
    {@render input(key, options)}
{/snippet}

{#snippet input(key, { type = "text", placeholder } = {})}
    <input
        id={id + key}
        class={inputClasses}
        {type}
        {placeholder}
        autocomplete="off"
        data-1p-ignore
        data-lpignore="true"
        data-bwignore
        spellcheck="false"
        disabled={exporting}
        bind:value={target[key]}
    />
{/snippet}

{#snippet browseLabel(key, label, browse, action = "Browse...")}
    <div class="mt-2 flex items-center justify-between gap-2">
        <label for={id + key}>{label}</label>
        <button
            type="button"
            class="text-blue cursor-pointer text-sm hover:underline disabled:cursor-default disabled:no-underline disabled:opacity-50"
            aria-label="{action} ({label})"
            disabled={exporting ||
                !!browser.loading ||
                !target.repositoryUrl.trim() ||
                !!urlError}
            onclick={browse}
        >
            {browser.loading === key ? "Loading..." : action}
        </button>
    </div>
{/snippet}

{#snippet browseError(key)}
    {#if browser.error?.field === key}
        <div class="text-red text-sm wrap-anywhere" role="alert">
            {browser.error.message}
        </div>
    {/if}
{/snippet}

{#snippet fileList(names)}
    <ul class="list-disc space-y-0.5 pl-5 text-sm">
        {#each names as name (name)}
            <li class="wrap-anywhere">{name}</li>
        {/each}
    </ul>
{/snippet}

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    title="Export Workspace to Git"
    primaryLabel={result
        ? "Close"
        : exporting
          ? "Exporting..."
          : "Commit and Push"}
    onPrimary={result ? undefined : () => exportToGit()}
    closeOnPrimary={!!result}
    disablePrimary={!result &&
        (exporting ||
            !workspaceName ||
            !target.repositoryUrl.trim() ||
            !!urlError ||
            authorIncomplete)}
    closeOnInteractOutside={false}
    size="w-[36rem] max-w-[95vw] max-h-[95vh]"
>
    {#if result}
        <div
            class="mx-2 flex max-h-[calc(95vh-11rem)] flex-col gap-2 overflow-y-auto px-1 wrap-anywhere"
        >
            <p>
                The workspace was pushed to branch "{result.git.branch}".
            </p>
            {#if result.schemaFiles.length > 0}
                <p>RDFS files written:</p>
                {@render fileList(result.schemaFiles)}
            {/if}
            <InfoBox dense>
                {#each result.notices as notice}
                    <p>{notice}</p>
                {/each}
            </InfoBox>
        </div>
    {:else}
        <div
            class="mx-2 flex max-h-[calc(95vh-11rem)] flex-col overflow-y-auto px-1"
        >
            <p>
                Writes <strong class="wrap-anywhere">{workspaceName}</strong>
                as {workspaceArchiveMediaType.fileExtension}
                file and its new or changed schemas as RDFS files to an existing branch.
            </p>
            {@render field("repositoryUrl", "Repository URL", {
                type: "url",
                placeholder: "https://github.com/owner/repository.git",
            })}
            {#if urlError}
                <div class="text-red text-sm">URL {urlError}</div>
            {/if}
            {@render field("token", "Token", {
                type: "password",
            })}
            {#if sendsTokenUnencrypted(target.repositoryUrl, target.token)}
                <div class="text-orange text-sm">
                    HTTP sends the token unencrypted.
                </div>
            {/if}
            <div class="text-nav-secondary-text text-sm">
                The token is not stored.
            </div>
            {@render browseLabel("branch", "Branch", browseBranches)}
            <div data-enter-skip>
                <ComboBoxEditControl
                    id={id + "branch"}
                    placeholder={browser.defaultBranch
                        ? `Default branch (${browser.defaultBranch})`
                        : "Default branch"}
                    bind:value={target.branch}
                    optionValues={browser.branches}
                    showAllForSelection
                    maxVisibleOptions={100}
                    disabled={exporting}
                />
            </div>
            {@render browseError("branch")}
            {#if showFolders && browser.folders && !exporting}
                {@render browseLabel(
                    "path",
                    "Folder",
                    browseFolders,
                    "Hide folders",
                )}
                <div data-enter-skip>
                    <GitFolderPicker
                        id={id + "path"}
                        folders={browser.folders}
                        selected={selectedFolder}
                        selectEmpty
                        startUnfiltered
                        bind:path={target.path}
                    />
                </div>
            {:else}
                {@render browseLabel("path", "Folder", browseFolders)}
                {@render input("path", { placeholder: "Repository root" })}
            {/if}
            {@render browseError("path")}
            {#if browser.folders && !selectedFolder}
                <div class="text-orange text-sm wrap-anywhere">
                    {#if similarFolder}
                        Differs from the folder "{similarFolder.path}" only in
                        upper and lower case.
                    {:else}
                        New folder. The export creates it.
                    {/if}
                </div>
            {/if}
            {@render field("fileName", "File name", {
                placeholder:
                    workspaceName + workspaceArchiveMediaType.fileExtension,
            })}
            {@render field("message", "Commit message", {
                placeholder: `Export workspace ${workspaceName}`,
            })}
            <div class="flex gap-3">
                <div class="flex flex-1 flex-col">
                    {@render field("authorName", "Author name", {
                        placeholder: "RDFArchitect",
                    })}
                </div>
                <div class="flex flex-1 flex-col">
                    {@render field("authorEmail", "Author email", {
                        type: "email",
                        placeholder: "rdfarchitect@noreply.invalid",
                    })}
                </div>
            </div>
            {#if authorIncomplete}
                <div class="text-red text-sm">
                    Enter both the name and the email of the author, or neither.
                </div>
            {/if}
            {#if error}
                <div
                    class="text-red mt-2 text-sm wrap-anywhere"
                    role="alert"
                    {@attach node =>
                        node.scrollIntoView?.({ block: "nearest" })}
                >
                    {error}
                </div>
            {/if}
        </div>
    {/if}
</ActionDialog>

<AlertDialog
    bind:showDialog={showConfirmation}
    size="w-full max-w-lg"
    onCloseAutoFocus={event => {
        event.preventDefault();
        focusToken();
    }}
>
    {#snippet title()}
        <span class="text-default-text text-lg leading-9 font-semibold">
            {replaces
                ? "Replace schema files?"
                : "Set up this folder for RDFArchitect?"}
        </span>
    {/snippet}

    {#snippet description()}
        <div class="text-text-subtle space-y-2 pt-2 pb-1 text-sm">
            <p>
                {#if replaces}
                    These schema files do not match the .rdfa file in Git:
                {:else}
                    These schema files are reformatted once in a separate
                    commit, so that later exports only show real changes:
                {/if}
            </p>
            <div class="max-h-[25vh] overflow-y-auto">
                {@render fileList(
                    replaces
                        ? confirmation.divergedFiles
                        : confirmation.reformattedFiles,
                )}
            </div>
            {#if replaces}
                <p>
                    The export replaces them with the state of this workspace.
                </p>
            {:else if confirmation.licenseTextFound}
                <CheckBoxEditControl
                    label="Keep license text"
                    labelFirst={false}
                    bind:value={keepLicenseText}
                />
            {/if}
        </div>
    {/snippet}
    <div class="flex flex-row justify-end gap-2 px-2 pb-2">
        <div>
            <FaIconButton
                callOnClick={() => (showConfirmation = false)}
                icon={faXmark}
                text="Cancel"
            />
        </div>
        <div>
            <FaIconButton
                callOnClick={confirm}
                icon={faUpload}
                variant={replaces ? "danger" : "default"}
                text={replaces ? "Replace and Push" : "Reformat and Push"}
            />
        </div>
    </div>
</AlertDialog>
