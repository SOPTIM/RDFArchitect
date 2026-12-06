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
    import TurtleEditor from "$lib/monaco/TurtleEditor.svelte";

    import SHACLNodeShapeEditor from "./editors/SHACLNodeShapeEditor.svelte";
    import ShaclPropertyShapeWrapperListEditor from "./editors/SHACLPropertyShapeWrapperListEditor.svelte";

    let {
        namespaces,
        nodeShapesList,
        propertyShapesWrapperList,
        derivedPropertyShapesWrapperList,
        fileId = null,
        expanded = true,
    } = $props();

    let showNamespaces = $state(false);
    let showNodeShapes = $state(expanded);
    let showPropertyShapes = $state(expanded);
    let showDerivedPropertyShapes = $state(expanded);
</script>

<!--
  @component
  The shapes that concern one class, read-only. With `fileId`, each named shape links to its line
  in that constraints file.
-->

<div class="flex h-fit flex-col">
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
                <TurtleEditor autoGrow readOnly value={namespaces} />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">No namespaces found</p>
        {/if}
    </div>
    <div>
        {#if nodeShapesList?.length > 0}
            <button
                class="w-fit font-semibold hover:cursor-pointer hover:underline"
                onclick={() => (showNodeShapes = !showNodeShapes)}
            >
                NodeShapes:
            </button>
            {#if showNodeShapes}
                <SHACLNodeShapeEditor {nodeShapesList} {fileId} />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">No NodeShapes found</p>
        {/if}
    </div>
    <div>
        {#if propertyShapesWrapperList?.length > 0}
            <button
                class="w-fit font-semibold hover:cursor-pointer hover:underline"
                onclick={() => (showPropertyShapes = !showPropertyShapes)}
            >
                PropertyShapes:
            </button>
            {#if showPropertyShapes}
                <ShaclPropertyShapeWrapperListEditor
                    {propertyShapesWrapperList}
                    {fileId}
                />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">
                No PropertyShapes found
            </p>
        {/if}
    </div>
    <div>
        {#if derivedPropertyShapesWrapperList?.length > 0}
            <button
                class="w-fit font-semibold hover:cursor-pointer hover:underline"
                onclick={() =>
                    (showDerivedPropertyShapes = !showDerivedPropertyShapes)}
            >
                derived PropertyShapes:
            </button>
            {#if showDerivedPropertyShapes}
                <ShaclPropertyShapeWrapperListEditor
                    propertyShapesWrapperList={derivedPropertyShapesWrapperList}
                    {fileId}
                />
            {/if}
        {:else}
            <p class="text-default-text font-semibold">
                No derived PropertyShapes found
            </p>
        {/if}
    </div>
</div>
