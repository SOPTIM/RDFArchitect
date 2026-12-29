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
    import { Fa } from "svelte-fa";

    import {
        countBySeverity,
        severityMeta,
    } from "$lib/components/validation/validationIssues.js";

    let {
        /**
         * The check of the open file: `{ checking: true }`, `{ failed: true }`, `{ outdated: true }`
         * when the stored text changed after it was opened here, `{ result }` with its
         * `ConstraintsFileFindingsDTO`, or null before the first check.
         */
        check,
        /** Whether the editor holds edits that were not checked. */
        unsaved = false,
        /** Shows a line in the editor. */
        onReveal,
    } = $props();

    /** The most problems listed, because thousands of rows block the page. */
    const MAX_LISTED = 500;

    const findings = $derived(check?.result?.findings ?? []);
    const counts = $derived(countBySeverity(findings));
    const skippedSchemas = $derived(check?.result?.skippedSchemas ?? []);
    // A schema index that could not be built is reported as a finding of its own.
    const indexFailed = $derived(
        findings.some(
            finding =>
                finding.kind === "SCHEMA" && finding.code === "CHECK_FAILED",
        ),
    );
</script>

<section
    class="border-border flex max-h-[35%] min-h-0 flex-col rounded border"
    aria-label="Problems"
>
    <header class="flex flex-wrap items-center gap-3 px-2 py-1 text-sm">
        <h2 class="font-semibold">Problems</h2>
        {#each Object.entries(counts) as [severity, count] (severity)}
            {#if count}
                {@const meta = severityMeta(severity)}
                <span
                    class="flex items-center gap-1 {meta.text}"
                    title={meta.pluralLabel}
                >
                    <Fa icon={meta.icon} />{count}
                </span>
            {/if}
        {/each}
        <span class="text-text-subtle">
            {#if check?.checking}
                Checking …
            {:else if check?.failed}
                The file could not be checked.
            {:else if check?.outdated}
                The stored file has changed since it was opened here; its
                problems are not shown.
            {:else if check?.result}
                {findings.length ? "" : "No problems found."}
                {findings.length > MAX_LISTED
                    ? `Only the first ${MAX_LISTED} of ${findings.length} problems are listed.`
                    : ""}
                {check.result.schemasChecked || indexFailed
                    ? ""
                    : "Terms were not checked: no schema of the workspace is a CIM profile."}
                {skippedSchemas.length
                    ? `Not checked against ${skippedSchemas.join(", ")}: their terms are reported as unknown.`
                    : ""}
                {unsaved ? "Unsaved edits are not checked." : ""}
            {/if}
        </span>
    </header>
    {#if findings.length}
        <ul class="min-h-0 overflow-y-auto">
            {#each findings.slice(0, MAX_LISTED) as finding, index (index)}
                {@const meta = severityMeta(finding.severity)}
                <li>
                    <button
                        class="hover:bg-button-hover-background flex w-full items-start gap-2 px-2 py-1 text-left text-sm enabled:cursor-pointer"
                        disabled={!finding.line}
                        onclick={() => onReveal(finding.line)}
                    >
                        <Fa
                            icon={meta.icon}
                            class="mt-1 shrink-0 {meta.iconClass}"
                            title={meta.label}
                        />
                        <span class="min-w-0 flex-1 break-words">
                            {finding.message}
                        </span>
                        <span class="text-text-subtle shrink-0 text-xs">
                            {finding.code}
                        </span>
                        <span class="w-16 shrink-0 text-right text-xs">
                            {finding.line ? `line ${finding.line}` : ""}
                        </span>
                    </button>
                </li>
            {/each}
        </ul>
    {/if}
</section>
