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
    import { URI } from "$lib/models/dto/index.ts";
    import TurtleEditor from "$lib/monaco/TurtleEditor.svelte";
    import TurtleSnippet from "$lib/monaco/TurtleSnippet.svelte";

    let {
        nodeShapesList = $bindable(),
        readOnly = false,
        expanded = false,
    } = $props();

    let showNodeShapes = $state(Array(nodeShapesList.length).fill(expanded));
</script>

{#if nodeShapesList}
    {#each nodeShapesList as nodeShape, i}
        <div class="ml-4">
            <button
                class="w-fit hover:cursor-pointer hover:underline"
                onmousedown={() => {
                    showNodeShapes[i] = !showNodeShapes[i];
                }}
            >
                {new URI(nodeShape.id).suffix + ":"}
            </button>
        </div>
        {#if showNodeShapes[i]}
            {#if readOnly}
                <TurtleSnippet text={nodeShape.triples} />
            {:else}
                <TurtleEditor autoGrow bind:value={nodeShape.triples} />
            {/if}
        {/if}
    {/each}
{/if}
