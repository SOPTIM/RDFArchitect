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
    import { PUBLIC_BACKEND_URL } from "$lib/config/runtime";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import GraphExport from "$lib/GraphExport.svelte";

    import NamespacesWithoutPrefixHint from "./NamespacesWithoutPrefixHint.svelte";

    let {
        showDialog = $bindable(),
        lockedWorkspaceName,
        lockedSchemaName,
    } = $props();

    let disablePrimary = $state(false);
    let workspaceName = $state(null);
    let schemaName = $state(null);
    let mediaType = $state();
    let graphExportComponent = $state(null);
    let onPrimary = $derived(
        graphExportComponent
            ? () =>
                  graphExportComponent.handleExport(
                      (workspaceName, schemaName) =>
                          PUBLIC_BACKEND_URL +
                          "/api/workspaces/" +
                          encodeURIComponent(workspaceName) +
                          "/schemas/" +
                          encodeURIComponent(schemaName) +
                          "/content",
                  )
            : null,
    );
</script>

<ActionDialog
    bind:showDialog
    primaryLabel="Export"
    {disablePrimary}
    {onPrimary}
    title="Export Schema (RDFS)"
>
    <GraphExport
        bind:this={graphExportComponent}
        bind:showDialog
        bind:disablePrimary
        {lockedWorkspaceName}
        {lockedSchemaName}
        generateOntologyEntries={true}
        bind:selectedWorkspaceName={workspaceName}
        bind:schemaName
        bind:selectedMediaType={mediaType}
    />
    {#if mediaType?.mimeType === "application/rdf+xml"}
        <div class="mx-2">
            <NamespacesWithoutPrefixHint {workspaceName} {schemaName} />
        </div>
    {/if}
</ActionDialog>
