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
    import SelectEditControl from "$lib/components/SelectEditControl.svelte";

    let {
        schemas,
        schemaName,
        showUnnamed = $bindable(),
        applyingCount,
        missingCount,
        unnamedCount,
        fileCount,
        onchange,
    } = $props();

    const summary = $derived(
        `${applyingCount} of ${fileCount} files apply, ${missingCount} missing.`,
    );
    const unnamedLabel = $derived(
        unnamedCount === 1
            ? "1 file that no profile names"
            : `${unnamedCount} files that no profile names`,
    );
</script>

<!--
  @component
  Chooses the schema whose files the constraints page lists, and says what the list leaves out.
-->

<div class="flex flex-col gap-1">
    <label class="text-text-subtle text-sm" for="constraints-applies-to">
        Applies to
    </label>
    <SelectEditControl
        id="constraints-applies-to"
        height={8}
        placeholder="All files"
        value={schemaName}
        options={schemas}
        getOptionValue={schema => schema.name}
        getOptionLabel={schema => schema.label}
        disabled={!schemas.length}
        {onchange}
    />
    {#if !schemas.length}
        <p class="text-text-subtle text-sm">
            No schema has the version IRI of a profile.
        </p>
    {:else if schemaName}
        <p class="text-sm" role="status">{summary}</p>
        {#if unnamedCount}
            <button
                class="text-blue w-fit cursor-pointer text-left text-sm underline"
                aria-pressed={showUnnamed}
                onclick={() => (showUnnamed = !showUnnamed)}
            >
                {`${showUnnamed ? "Hide" : "Show"} ${unnamedLabel}`}
            </button>
        {:else}
            <p class="text-text-subtle text-sm">{unnamedLabel}</p>
        {/if}
    {/if}
</div>
