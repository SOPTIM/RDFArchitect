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
    import {
        CGMES_VERSION_OPTIONS,
        CGMESVersion,
    } from "$lib/models/cgmes-constants.js";
    import { graphStore } from "$lib/stores/graphStore.ts";
    import { schemaName as nameOfGraph } from "$lib/utils/graph-label.js";

    import SchemaValidationHint from "./SchemaValidationHint.svelte";

    let {
        showDialog = $bindable(),
        lockedWorkspaceName,
        lockedSchemaName,
    } = $props();

    let disablePrimary = $state(false);
    let workspaceName = $state(null);
    let schemaName = $state(null);
    let mediaType = $state();
    let cgmesVersion = $state(null);
    let graphExportComponent = $state(null);

    /** Counts the preselections that were started, so only the newest one is applied. */
    let requestCounter = 0;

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

    $effect.pre(() => {
        preselectCgmesVersion(showDialog, workspaceName, schemaName);
    });

    /**
     * Preselects the version the schema's profile header calls for: an `owl:Ontology` header is
     * what CGMES 3.0 states a profile on, 2.4.15 has none. Leaves the version unset until the
     * schema is known, so it is validated once and against the version it is meant for.
     */
    async function preselectCgmesVersion(open, workspace, schema) {
        const request = ++requestCounter;
        cgmesVersion = null;
        if (!open || !workspace || !schema) {
            return;
        }
        const graphs = await graphStore.getGraphs(workspace);
        if (request !== requestCounter) {
            return;
        }
        const graph = (graphs ?? []).find(
            candidate => nameOfGraph(candidate) === schema,
        );
        cgmesVersion = graph?.ontologyHeader
            ? CGMESVersion.V3_0
            : CGMESVersion.V2_4_15;
    }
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
    <div class="mx-2 mt-2">
        <label for="cgmesVersion" class="mb-1 block">
            Validate against CGMES Version
        </label>
        <div class="w-32">
            <SelectEditControl
                id="cgmesVersion"
                options={CGMES_VERSION_OPTIONS}
                disabled={cgmesVersion === null}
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
