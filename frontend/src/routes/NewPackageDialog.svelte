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
    import NamespaceSelect from "$lib/components/NamespaceSelect.svelte";
    import TextAreaControl from "$lib/components/TextAreaControl.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import WorkspaceAndGraphSelection from "$lib/components/WorkspaceAndGraphSelection.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { Package } from "$lib/models/dto";
    import { isInvalidNamespace } from "$lib/models/reactive/validity-rules/validityFunctions.js";
    import { DiagramType } from "$lib/sharedState.svelte.js";
    import { classStore } from "$lib/stores/classStore.ts";
    import { packageStore } from "$lib/stores/packageStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import {
        editorState,
        forceReloadTrigger,
    } from "../lib/sharedState.svelte.js";

    let {
        showDialog = $bindable(),
        lockedWorkspaceName,
        lockedSchemaName,
    } = $props();

    const uuid = crypto.randomUUID();
    const domIds = {
        packageURINamespace: "packageURINamespaceNewPackage" + uuid,
        packageLabel: "packageNameNewPackage" + uuid,
        packageComment: "packageCommentNewPackage" + uuid,
    };

    let selectedWorkspaceName = $state(null);
    let selectedSchemaName = $state(null);
    let packageLabel = $state(null);
    let packageComment = $state(null);
    let packageURINamespace = $state(null);

    let namespaces = $state([]);
    let packages = $state([]);
    let classes = $state([]);

    let namespaceViolations = $derived(
        packageURINamespace
            ? isInvalidNamespace(packageURINamespace, namespaces)
            : [],
    );
    let packageIri = $derived(packageURINamespace + packageLabel);
    let resourceIriAlreadyExists = $derived(
        !!packageIri &&
            [...packages, ...classes].some(
                resource => getResourceIri(resource) === packageIri,
            ),
    );

    let disableSubmit = $derived(
        !selectedWorkspaceName ||
            !selectedSchemaName ||
            !packageURINamespace ||
            namespaceViolations.length > 0 ||
            !packageLabel ||
            resourceIriAlreadyExists,
    );

    $effect(async () => {
        namespaces = await workspaceStore.getSelectableNamespaces(
            selectedWorkspaceName,
        );
        packageURINamespace = null;
    });

    $effect(async () => {
        await getResources(selectedWorkspaceName, selectedSchemaName);
    });

    async function onOpen() {
        selectedWorkspaceName =
            lockedWorkspaceName ?? editorState.selectedWorkspace.getValue();
        selectedSchemaName =
            lockedSchemaName ?? editorState.selectedGraph.getValue();

        packageURINamespace = null;
        packageLabel = null;
        packageComment = null;

        if (!selectedWorkspaceName) {
            return;
        }
        namespaces = await workspaceStore.getSelectableNamespaces(
            selectedWorkspaceName,
        );

        if (selectedSchemaName) {
            await getResources(selectedWorkspaceName, selectedSchemaName);
        } else {
            packages = [];
            classes = [];
        }
    }

    function onClose() {
        selectedWorkspaceName = null;
        selectedSchemaName = null;
        namespaces = [];
        packageURINamespace = null;
        packages = [];
        classes = [];
        packageLabel = null;
        packageComment = null;
    }

    async function getResources(workspaceName, schemaName) {
        await Promise.all([
            getPackages(workspaceName, schemaName),
            getClasses(workspaceName, schemaName),
        ]);
    }

    async function getPackages(workspaceName, schemaName) {
        if (!workspaceName || !schemaName) {
            packages = [];
            return;
        }

        const result = await packageStore.getPackages(
            workspaceName,
            schemaName,
        );
        packages = result ? [...result.internal, ...result.external] : [];
    }

    async function getClasses(workspaceName, schemaName) {
        if (!workspaceName || !schemaName) {
            classes = [];
            return;
        }
        classes =
            (await classStore.getClasses(workspaceName, schemaName)) ?? [];
    }

    function getResourceIri(resource) {
        return (resource.prefix ?? "") + (resource.label ?? "");
    }

    async function newPackage(
        ds,
        graph,
        packageLabel,
        packageComment,
        packageURINamespace,
    ) {
        if (!packageLabel.startsWith("Package_")) {
            packageLabel = "Package_" + packageLabel;
        }
        const body = new Package({
            prefix: packageURINamespace,
            label: packageLabel,
            comment: packageComment,
        });
        const { data, error } = await packageStore.addPackage(ds, graph, body);

        if (error) return;

        editorState.selectedWorkspace.updateValue(ds);
        editorState.selectedGraph.updateValue(graph);
        editorState.selectedDiagram.updateValue({
            type: DiagramType.PACKAGE,
            id: data,
        });
        forceReloadTrigger.trigger();
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    primaryLabel="Create Package"
    onPrimary={() =>
        newPackage(
            selectedWorkspaceName,
            selectedSchemaName,
            packageLabel,
            packageComment,
            packageURINamespace,
        )}
    disablePrimary={disableSubmit}
    title="New Package"
>
    <div class="mx-2 flex h-full flex-col">
        <WorkspaceAndGraphSelection
            bind:workspace={selectedWorkspaceName}
            bind:graph={selectedSchemaName}
            {lockedWorkspaceName}
            {lockedSchemaName}
            allowSelectionOfReadonlyWorkspaces={false}
            displayAsCard={false}
        />

        <label for={domIds.packageURINamespace} class="mt-3 mb-1 block text-sm">
            Namespace
        </label>
        <NamespaceSelect
            id={domIds.packageURINamespace}
            value={packageURINamespace}
            {namespaces}
            callOnChange={namespace => (packageURINamespace = namespace)}
            warn={namespaceViolations.length > 0}
            disabled={!selectedWorkspaceName}
            placeholder={selectedWorkspaceName
                ? "Select or enter a namespace"
                : "Select a workspace first"}
        />
        <ViolationMessages violations={namespaceViolations} />

        <label for={domIds.packageLabel} class="mt-3 mb-1 block text-sm">
            Package Label
        </label>
        <TextEditControl
            id={domIds.packageLabel}
            placeholder="Add a label"
            bind:value={packageLabel}
            warn={resourceIriAlreadyExists}
        />
        <ViolationMessages
            violations={resourceIriAlreadyExists
                ? ["IRI already exists as a class or package"]
                : []}
        />

        <label for={domIds.packageComment} class="mt-3 mb-1 block text-sm">
            Package Comment
        </label>
        <TextAreaControl
            id={domIds.packageComment}
            placeholder="Add a comment"
            bind:value={packageComment}
        />
    </div>
</ActionDialog>
