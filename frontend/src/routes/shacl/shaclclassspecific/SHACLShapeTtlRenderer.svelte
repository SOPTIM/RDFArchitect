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
    import { onMount } from "svelte";

    import { putShacl } from "$lib/api/generated/index.ts";
    import { plainTextBody } from "$lib/api/plainTextBody.js";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import TurtleEditor from "$lib/monaco/TurtleEditor.svelte";
    import TurtleSnippet from "$lib/monaco/TurtleSnippet.svelte";
    import { editorState } from "$lib/sharedState.svelte.js";

    import SHACLNodeShapeEditor from "./editors/SHACLNodeShapeEditor.svelte";
    import ShaclPropertyShapeWrapperListEditor from "./editors/SHACLPropertyShapeWrapperListEditor.svelte";

    let {
        namespaces,
        nodeShapesList,
        propertyShapesWrapperList,
        derivedPropertyShapesWrapperList,
        readOnly = false,
        expanded = true,
    } = $props();

    let showNamespaces = $state(false);
    let showNodeShapes = $state(expanded);
    let showPropertyShapes = $state(expanded);
    let showDerivedPropertyShapes = $state(expanded);
    let showUserInput = $state(false);

    let localNamespaces = $state(namespaces);
    let localNodeShapesList = $state();
    let localPropertyShapesWrapperList = $state();
    let localDerivedPropertyShapesList = $state();

    let userInput = $state("");

    let classWorkspaceName = $derived(
        editorState.selectedClassWorkspace.getValue() ??
            editorState.selectedWorkspace.getValue(),
    );
    let classSchemaName = $derived(
        editorState.selectedClassGraph.getValue() ??
            editorState.selectedGraph.getValue(),
    );

    onMount(() => setUpLocalLists());

    function setUpLocalLists() {
        if (nodeShapesList)
            localNodeShapesList = JSON.parse(JSON.stringify(nodeShapesList));
        if (propertyShapesWrapperList)
            localPropertyShapesWrapperList = JSON.parse(
                JSON.stringify(propertyShapesWrapperList),
            );
        if (derivedPropertyShapesWrapperList)
            localDerivedPropertyShapesList = JSON.parse(
                JSON.stringify(derivedPropertyShapesWrapperList),
            );
    }

    function putChanges() {
        const ttlString = buildTtlString(
            localNamespaces,
            localNodeShapesList,
            localPropertyShapesWrapperList,
        );
        putShacl({
            path: {
                workspaceName: classWorkspaceName,
                schemaName: classSchemaName,
                classUUID: editorState.selectedClass.getProperty("id"),
            },
            ...plainTextBody(ttlString),
        })
            .then(res => {
                if (!res.error) {
                    console.log("successfully updated custom shacl of class.");
                    toastStore.success(
                        "SHACL shapes saved",
                        "Custom SHACL shapes were saved.",
                    );
                } else {
                    console.log("failed to update custom shacl of class.");
                    toastStore.error(
                        "Save failed",
                        "Could not save custom SHACL shapes.",
                    );
                }
            })
            .catch(() => {
                toastStore.error(
                    "Save failed",
                    "Could not save custom SHACL shapes.",
                );
            })
            .finally(() => {
                editorState.selectedClass.trigger();
            });
    }

    function buildTtlString(
        namespaces,
        nodeShapesList,
        propertyShapesWrapperList,
    ) {
        let ttlString = "";
        if (namespaces) {
            ttlString += namespaces;
        }
        if (nodeShapesList) {
            for (const nodeShape of nodeShapesList) {
                ttlString += nodeShape.triples;
            }
        }
        if (propertyShapesWrapperList) {
            for (const propertyShapeWrapper of propertyShapesWrapperList) {
                for (const propertyShape of propertyShapeWrapper.propertyShapes) {
                    ttlString += propertyShape.triples;
                }
            }
        }
        if (userInput) {
            ttlString += userInput;
        }
        return ttlString;
    }

    function checkForChanges() {
        return (
            userInput ||
            buildTtlString(
                localNamespaces,
                localNodeShapesList,
                localPropertyShapesWrapperList,
            ) !==
                buildTtlString(
                    namespaces,
                    nodeShapesList,
                    propertyShapesWrapperList,
                )
        );
    }
</script>

<div class="flex h-fit flex-col">
    <div>
        {#if !readOnly && checkForChanges()}
            <div class="w-fit">
                <ButtonControl
                    class="w-fit font-semibold italic hover:underline"
                    callOnClick={putChanges}
                >
                    Save Changes
                </ButtonControl>
            </div>
        {/if}
    </div>
    <div>
        {#if namespaces && namespaces.length > 0}
            <button
                class="w-fit font-bold hover:cursor-pointer hover:underline"
                onclick={() => {
                    showNamespaces = !showNamespaces;
                }}
            >
                namespaces:
            </button>
            {#if showNamespaces}
                {#if readOnly}
                    <TurtleSnippet text={localNamespaces} />
                {:else}
                    <TurtleEditor autoGrow bind:value={localNamespaces} />
                {/if}
            {/if}
        {:else}
            <p class="text-default-text font-semibold">No namespaces found</p>
        {/if}
    </div>
    <div>
        {#if localNodeShapesList && localNodeShapesList.length > 0}
            <button
                class="w-fit font-semibold hover:cursor-pointer hover:underline"
                onclick={() => (showNodeShapes = !showNodeShapes)}
            >
                NodeShapes:
            </button>
            {#if showNodeShapes && localNodeShapesList}
                <SHACLNodeShapeEditor
                    bind:nodeShapesList={localNodeShapesList}
                    {readOnly}
                />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">No NodeShapes found</p>
        {/if}
    </div>
    <div>
        {#if localPropertyShapesWrapperList && localPropertyShapesWrapperList.length > 0}
            <button
                class="w-fit font-semibold hover:cursor-pointer hover:underline"
                onclick={() => (showPropertyShapes = !showPropertyShapes)}
            >
                PropertyShapes:
            </button>
            {#if showPropertyShapes && localPropertyShapesWrapperList}
                <ShaclPropertyShapeWrapperListEditor
                    bind:propertyShapesWrapperList={
                        localPropertyShapesWrapperList
                    }
                    {readOnly}
                />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">
                No PropertyShapes found
            </p>
        {/if}
    </div>
    <div>
        {#if localDerivedPropertyShapesList && localDerivedPropertyShapesList.length > 0}
            <button
                class="w-fit font-semibold hover:cursor-pointer hover:underline"
                onclick={() =>
                    (showDerivedPropertyShapes = !showDerivedPropertyShapes)}
            >
                derived PropertyShapes:
            </button>
            {#if showDerivedPropertyShapes && localDerivedPropertyShapesList}
                <ShaclPropertyShapeWrapperListEditor
                    bind:propertyShapesWrapperList={
                        localDerivedPropertyShapesList
                    }
                    readOnly={true}
                />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">
                No derived PropertyShapes found
            </p>
        {/if}
    </div>
    {#if !readOnly}
        <div class="mt-4">
            {#if showUserInput}
                <TurtleEditor autoGrow bind:value={userInput} />
            {:else}
                <button
                    class="w-fit font-semibold hover:cursor-pointer hover:underline"
                    onclick={() => (showUserInput = true)}
                >
                    add new custom shapes:
                </button>
            {/if}
        </div>
    {/if}
</div>
