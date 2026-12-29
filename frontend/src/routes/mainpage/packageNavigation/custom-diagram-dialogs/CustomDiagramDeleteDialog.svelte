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
    import { faExclamation } from "@fortawesome/free-solid-svg-icons";

    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
    import {
        forceReloadTrigger,
        editorState,
    } from "$lib/sharedState.svelte.js";
    import { customDiagramStore } from "$lib/stores/diagramStore.ts";

    let {
        showDialog = $bindable(),
        workspaceName,
        schemaName,
        diagram,
    } = $props();

    function onPrimary() {
        if (
            editorState.selectedDiagram.getProperty("id") === diagram.diagramId
        ) {
            eventStack.guardAction(deleteCustomDiagram);
        } else {
            deleteCustomDiagram();
        }
    }

    async function deleteCustomDiagram() {
        const { error } = schemaName
            ? await customDiagramStore.deleteGraphDiagram(
                  workspaceName,
                  schemaName,
                  diagram.diagramId,
              )
            : await customDiagramStore.deleteWorkspaceDiagram(
                  workspaceName,
                  diagram.diagramId,
              );
        if (error) return;

        if (
            editorState.selectedDiagram.getProperty("id") === diagram.diagramId
        ) {
            editorState.selectedDiagram.updateValue({
                type: null,
                id: null,
            });
            editorState.selectedClassWorkspace.updateValue(null);
            editorState.selectedClassGraph.updateValue(null);
            editorState.selectedClass.updateValue({ type: null, id: null });
        }
        forceReloadTrigger.trigger();
    }
</script>

<ActionDialog
    bind:showDialog
    size="w-full max-w-lg"
    primaryLabel="Delete Diagram"
    {onPrimary}
    primaryVariant="danger"
    title={diagram?.name
        ? `Delete Diagram "${diagram.name}"?`
        : "Delete Diagram?"}
    titleIcon={faExclamation}
    titleIconStyle="text-white text-xl bg-red w-8 min-h-8 p-1.5 rounded-md flex items-center justify-center"
>
    <div class="space-y-4 px-3 py-3">
        <p class="text-default-text w-2/3 text-sm leading-relaxed">
            This removes the diagram. <br />
            All classes contained in the diagram will not be deleted and will still
            be accessible through their respective packages.
        </p>
    </div>
</ActionDialog>
