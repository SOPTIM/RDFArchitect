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
    import ValidationIssueTable from "$lib/components/validation/ValidationIssueTable.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";

    let {
        showDialog = $bindable(false),
        issues = [],
        workspace = null,
    } = $props();
</script>

<ActionDialog
    bind:showDialog
    title="Validation findings"
    primaryLabel="Back"
    size="w-3/4"
>
    <div class="mx-2 flex flex-col">
        <div
            class="border-border max-h-[60vh] overflow-y-auto rounded border px-2 py-1"
            data-testid="schema-validation-findings"
        >
            <ValidationIssueTable {issues} {workspace} wrapText />
        </div>
    </div>
</ActionDialog>
