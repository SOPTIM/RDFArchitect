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
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import InfoBox from "$lib/components/InfoBox.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import AlertDialog from "$lib/dialog/AlertDialog.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import { isInvalidGitRepositoryUrl } from "$lib/models/reactive/validity-rules/validityFunctions.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { workspaceArchiveMediaType } from "$lib/utils/fileUtils.ts";
    import { sendsTokenUnencrypted } from "$lib/utils/gitToken.js";
    import { gitBranchRef } from "$lib/utils/gitWorkspaceImport.svelte.js";

    let { showDialog = $bindable(), workspaceName } = $props();

    const id = $props.id();
    const inputClasses =
        "border-border bg-window-background focus:border-blue h-9 w-full rounded border-2 p-2 outline-none disabled:opacity-60";

    let target = $state(emptyTarget());
    let exporting = $state(false);
    let error = $state("");
    let showConfirmation = $state(false);
    /** @type {{ divergedFiles: string[], reformattedFiles: string[], reformattedUnchangedFiles: string[], licenseTextFound: boolean }} */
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

    const replaces = $derived(confirmation.divergedFiles.length > 0);
    const reformats = $derived(confirmation.reformattedFiles.length > 0);

    function noConfirmation() {
        return {
            divergedFiles: [],
            reformattedFiles: [],
            reformattedUnchangedFiles: [],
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
        target = emptyTarget();
    }

    async function exportToGit(choices = {}) {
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

    function focusToken() {
        // The error message at the end of the form has to stay in view.
        document.getElementById(id + "token")?.focus({ preventScroll: true });
    }

    function confirm(separateReformatCommit) {
        showConfirmation = false;
        exportToGit({
            replaceDivergedFiles: replaces,
            separateReformatCommit,
            keepLicenseText,
        });
    }
</script>

{#snippet field(key, label, { type = "text", placeholder } = {})}
    <label for={id + key} class="mt-2">{label}</label>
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
            {@render field("branch", "Branch", {
                placeholder: "Default branch",
            })}
            {@render field("path", "Folder", {
                placeholder: "Repository root",
            })}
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
            {#if replaces && reformats}
                Replace and reformat schema files?
            {:else if replaces}
                Replace schema files?
            {:else}
                Reformat schema files?
            {/if}
        </span>
    {/snippet}

    {#snippet description()}
        <div class="text-text-subtle space-y-2 pt-2 pb-1 text-sm">
            {#if replaces}
                <p>These schema files do not match the .rdfa file in Git:</p>
                <div class="max-h-[25vh] overflow-y-auto">
                    {@render fileList(confirmation.divergedFiles)}
                </div>
                <p>
                    The export replaces them with the state of this workspace.
                </p>
            {/if}
            {#if reformats}
                <p>
                    RDFArchitect formats these schema files differently, so most
                    of their lines change:
                </p>
                <div class="max-h-[25vh] overflow-y-auto">
                    {@render fileList(confirmation.reformattedFiles)}
                </div>
                <p>
                    With two commits, the first one only reformats the files and
                    the second one contains your changes.
                </p>
                {#if confirmation.reformattedUnchangedFiles.length > 0}
                    <p>
                        The first commit also reformats these unchanged files,
                        so that later exports only show real changes:
                    </p>
                    <div class="max-h-[25vh] overflow-y-auto">
                        {@render fileList(
                            confirmation.reformattedUnchangedFiles,
                        )}
                    </div>
                {/if}
                {#if confirmation.licenseTextFound}
                    <CheckBoxEditControl
                        label="Keep license text"
                        labelFirst={false}
                        bind:value={keepLicenseText}
                    />
                {/if}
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
        {#if reformats}
            <div>
                <FaIconButton
                    callOnClick={() => confirm(false)}
                    icon={faUpload}
                    text="One Commit"
                />
            </div>
            <div>
                <FaIconButton
                    callOnClick={() => confirm(true)}
                    icon={faUpload}
                    variant={replaces ? "danger" : "default"}
                    text="Two Commits"
                />
            </div>
        {:else}
            <div>
                <FaIconButton
                    callOnClick={() => confirm()}
                    icon={faUpload}
                    variant="danger"
                    text="Replace and Push"
                />
            </div>
        {/if}
    </div>
</AlertDialog>
