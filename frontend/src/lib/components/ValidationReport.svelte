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
        faCircleCheck,
        faCircleExclamation,
    } from "@fortawesome/free-solid-svg-icons";
    import { Fa } from "svelte-fa";

    import {
        countBySeverity,
        SEVERITY,
        SEVERITY_KEYS,
        severityLabel,
    } from "$lib/components/validation/validationIssues.js";
    import ValidationIssueTable from "$lib/components/validation/ValidationIssueTable.svelte";

    let { result, subject = "Schema", workspace = null } = $props();

    const issues = $derived(result?.issues ?? []);

    const counts = $derived(countBySeverity(issues));
</script>

<!-- Status summary -->
<div
    class={`mb-6 flex flex-wrap items-center gap-x-6 gap-y-2 rounded border p-4 ${
        result.valid
            ? "bg-green-background border-green-border"
            : "bg-red-background border-red-border"
    }`}
>
    <div class="flex items-center gap-2">
        <Fa
            icon={result.valid ? faCircleCheck : faCircleExclamation}
            class={result.valid ? "text-green-text" : "text-red-text"}
        />
        <span
            class={`text-base font-semibold ${
                result.valid ? "text-green-text" : "text-red-text"
            }`}
        >
            {result.valid ? `${subject} is valid` : `${subject} is invalid`}
        </span>
    </div>

    <div class="text-default-text flex flex-wrap items-center gap-4 text-sm">
        {#each SEVERITY_KEYS as key}
            <span class="flex items-center gap-1.5">
                <Fa icon={SEVERITY[key].icon} class={SEVERITY[key].iconClass} />
                {counts[key]}
                {severityLabel(key, counts[key])}
            </span>
        {/each}
    </div>
</div>

{#if issues.length > 0}
    <!-- Issue list -->
    <ValidationIssueTable {issues} {workspace} />
{:else}
    <div class="bg-green-background border-green-border rounded border p-6">
        <p class="text-green-text italic">No issues found.</p>
    </div>
{/if}
