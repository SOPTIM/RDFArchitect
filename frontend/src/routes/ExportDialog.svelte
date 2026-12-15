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
    import { PUBLIC_BACKEND_URL } from "$lib/config/runtime";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import GraphExport from "$lib/GraphExport.svelte";
    import { CGMESVersion } from "$lib/models/cgmes-constants.js";

    import SchemaValidationHint from "./SchemaValidationHint.svelte";

    let {
        showDialog = $bindable(),
        lockedWorkspaceName,
        lockedSchemaName,
    } = $props();

    const cgmesVersionOptions = [
        { value: CGMESVersion.V3_0, label: "3.0" },
        { value: CGMESVersion.V2_4_15, label: "2.4.15" },
    ];

    let disablePrimary = $state(false);
    let workspaceName = $state(null);
    let schemaName = $state(null);
    let mediaType = $state();
    let hasProfileHeader = $state(null);
    let cgmesVersion = $state(CGMESVersion.V3_0);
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

    $effect(() => {
        if (hasProfileHeader !== null) {
            cgmesVersion = hasProfileHeader
                ? CGMESVersion.V3_0
                : CGMESVersion.V2_4_15;
        }
    });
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
        bind:hasProfileHeader
    />
    <div class="mx-2 mt-2">
        <label for="cgmesVersion" class="mb-1 block">CGMES Version</label>
        <div class="w-32">
            <SelectEditControl
                id="cgmesVersion"
                options={cgmesVersionOptions}
                bind:value={cgmesVersion}
                getOptionValue={o => o.value}
                getOptionLabel={o => o.label}
            />
        </div>
    </div>
    <div class="mx-2">
        <SchemaValidationHint
            {workspaceName}
            {schemaName}
            {cgmesVersion}
            isRdfXml={mediaType?.mimeType === "application/rdf+xml"}
        />
    </div>
</ActionDialog>
