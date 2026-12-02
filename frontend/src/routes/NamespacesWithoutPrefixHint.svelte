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
    import { faTriangleExclamation } from "@fortawesome/free-solid-svg-icons";
    import { Fa } from "svelte-fa";

    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { withColon } from "$lib/utils/namespace.js";

    import NamespacesDialog from "./NamespacesDialog.svelte";

    let { workspaceName, schemaName } = $props();

    /** Namespaces that RDF/XML exports of the schema write with a generated prefix. */
    let namespaces = $state([]);
    let showNamespacesDialog = $state(false);

    $effect(() => {
        forceReloadTrigger.subscribe();
        load(workspaceName, schemaName);
    });

    async function load(workspace, schema) {
        if (!workspace || !schema) {
            namespaces = [];
            return;
        }
        const available = await workspaceStore.getAvailableNamespaces(
            workspace,
            schema,
        );
        // Skips an answer for a schema that is no longer selected.
        if (workspace === workspaceName && schema === schemaName) {
            namespaces = available.filter(
                namespace => namespace.generatesRdfXmlPrefix,
            );
        }
    }
</script>

{#if namespaces.length > 0}
    <div
        class="border-orange bg-orange/10 text-default-text mt-3 flex flex-col gap-2 rounded border px-3 py-2 text-sm"
        role="status"
        data-testid="namespaces-without-prefix-hint"
    >
        <p class="flex items-center gap-2">
            <Fa icon={faTriangleExclamation} class="text-orange shrink-0" />
            These namespaces have no prefix, RDF/XML writes them with a generated
            prefix such as j.0:
        </p>
        <!-- Prefix left of the IRI, as in the namespace dialog. The prefix column collapses if no
             namespace has a configured prefix. -->
        <ul class="grid max-h-24 grid-cols-[auto_1fr] overflow-y-auto">
            {#each namespaces as namespace (namespace.iri)}
                <li class="contents" data-testid="hint-namespace">
                    <span class="text-font-secondary">
                        {#if namespace.configuredPrefix}
                            <span class="pr-3">
                                {withColon(namespace.configuredPrefix)}
                            </span>
                        {/if}
                    </span>
                    <span class="truncate" title={namespace.iri}>
                        {namespace.iri}
                    </span>
                </li>
            {/each}
        </ul>
        <div class="w-fit">
            <ButtonControl callOnClick={() => (showNamespacesDialog = true)}>
                Create Namespaces
            </ButtonControl>
        </div>
    </div>
{/if}

<NamespacesDialog
    bind:showDialog={showNamespacesDialog}
    lockedWorkspaceName={workspaceName}
    newNamespaceIris={namespaces.map(namespace => namespace.iri)}
/>
