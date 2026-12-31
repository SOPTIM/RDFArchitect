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
    import { getGeneratedShaclasString } from "$lib/api/generated/index.ts";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import TurtleEditor from "$lib/monaco/TurtleEditor.svelte";
    import { editorState } from "$lib/sharedState.svelte.js";

    import { goto } from "$app/navigation";

    let { showDialog = $bindable() } = $props();

    let generatedShacl = $state();

    async function onOpen() {
        const workspaceName = editorState.selectedWorkspace.getValue();
        const schemaName = editorState.selectedGraph.getValue();
        if (!workspaceName || !schemaName) {
            generatedShacl = "No workspace or schema selected.";
            return;
        }
        const { data, error } = await getGeneratedShaclasString({
            path: { workspaceName, schemaName },
        });
        if (error) {
            console.warn("Failed to fetch generated SHACL:", error);
            generatedShacl = "Failed to load generated constraints.";
        } else {
            generatedShacl = data.trim()
                ? data
                : "No Constraints (SHACL) found.";
        }
    }

    function onClose() {
        generatedShacl = undefined;
    }

    function openConstraintsFiles() {
        showDialog = false;
        goto("/shacl");
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    size="w-2/3 h-4/5"
    title={`Generated Constraints (SHACL) for: "${editorState.selectedWorkspace.getValue()}/${editorState.selectedGraph.getValue()}"`}
    primaryLabel={null}
>
    <div class="flex h-full flex-col space-y-2">
        <p class="shrink-0">
            Generated from the schema. Imported and hand-written constraints are
            in the workspace's
            <button
                class="text-blue cursor-pointer underline"
                onclick={openConstraintsFiles}
            >
                constraints files
            </button>
            .
        </p>
        {#if generatedShacl !== undefined}
            <div class="min-h-0 flex-1">
                <TurtleEditor value={generatedShacl} readOnly />
            </div>
        {/if}
    </div>
</ActionDialog>
