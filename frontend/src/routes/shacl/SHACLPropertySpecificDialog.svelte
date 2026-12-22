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
    import {
        getAssociationShacl,
        getAttributeShacl,
        getGeneratedShaclNamespacesAsString,
    } from "$lib/api/generated/index.ts";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { ReactiveAttribute } from "$lib/models/reactive/models/reactive-attribute.svelte.js";
    import TurtleEditor from "$lib/monaco/TurtleEditor.svelte";
    import { editorState } from "$lib/sharedState.svelte.js";

    import { followFileLink } from "./constraintsFiles.js";
    import ConstraintsLoadStatus from "./ConstraintsLoadStatus.svelte";
    import AppliesToMark from "./shaclclassspecific/AppliesToMark.svelte";
    import FileLineLink from "./shaclclassspecific/FileLineLink.svelte";

    let {
        showDialog = $bindable(),
        property,
        classUuidOverride = null,
    } = $props();

    /** One entry per constraints file that mentions the property. */
    let fileGroups = $state([]);
    let generated = $state({ namespaces: "", propertyShapes: [] });
    let showGeneratedShacl = $state(false);
    /** Whose namespaces are shown: a file id, or "generated". */
    let shownNamespaces = $state(null);
    /** "loading", "loaded" or "failed". */
    let loadStatus = $state("loading");
    /** Counts the fetches, so that only the latest one changes what is shown. */
    let latestFetch = 0;

    let classWorkspaceName = $derived(
        editorState.selectedClassWorkspace.getValue() ??
            editorState.selectedWorkspace.getValue(),
    );
    let classSchemaName = $derived(
        editorState.selectedClassGraph.getValue() ??
            editorState.selectedGraph.getValue(),
    );

    function onOpen() {
        const classUUID =
            classUuidOverride ?? editorState.selectedClass.getProperty("id");
        if (classUUID && property) {
            fetchShacl(classUUID, property.uuid.value);
        } else {
            loadStatus = "failed";
        }
    }

    function onClose() {
        latestFetch++;
        fileGroups = [];
        generated = { namespaces: "", propertyShapes: [] };
        showGeneratedShacl = false;
        shownNamespaces = null;
        loadStatus = "loading";
    }

    async function fetchShacl(classUUID, propertyUUID) {
        const request = ++latestFetch;
        loadStatus = "loading";
        const path = {
            workspaceName: classWorkspaceName,
            schemaName: classSchemaName,
            classUUID,
        };
        let shacl;
        let namespaces;
        try {
            [shacl, namespaces] = await Promise.all([
                property instanceof ReactiveAttribute
                    ? getAttributeShacl({
                          path: { ...path, attributeUUID: propertyUUID },
                      })
                    : getAssociationShacl({
                          path: { ...path, associationUUID: propertyUUID },
                      }),
                getGeneratedShaclNamespacesAsString({
                    path: {
                        workspaceName: classWorkspaceName,
                        schemaName: classSchemaName,
                    },
                }),
            ]);
        } catch (error) {
            shacl = { error };
        }
        if (request !== latestFetch) {
            return;
        }
        if (shacl.error) {
            console.warn("Failed to fetch SHACL:", shacl.error);
            loadStatus = "failed";
            return;
        }
        fileGroups = shacl.data.custom;
        generated = {
            namespaces: namespaces?.data ?? "",
            propertyShapes: shacl.data.generated,
        };
        loadStatus = "loaded";
    }
</script>

{#snippet shapes(namespaces, propertyShapes, fileId, key)}
    {#if namespaces?.trim()}
        <button
            class="w-fit font-bold hover:cursor-pointer hover:underline"
            onclick={() =>
                (shownNamespaces = shownNamespaces === key ? null : key)}
        >
            namespaces:
        </button>
        {#if shownNamespaces === key}
            <TurtleEditor autoGrow readOnly value={namespaces} />
        {/if}
    {/if}
    <div class="my-2 space-y-2">
        {#each propertyShapes as propertyShape}
            <FileLineLink {fileId} line={propertyShape.line} />
            <TurtleEditor
                autoGrow
                readOnly
                value={propertyShape.triples.trim()}
            />
        {:else}
            <p>No Constraints (SHACL) found.</p>
        {/each}
    </div>
{/snippet}

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    size="w-2/5 h-3/5"
    title={`Constraints (SHACL) for: "${property?.label?.value}"`}
    primaryLabel={null}
>
    <div class="flex h-full flex-col space-y-2">
        {#if property}
            <div class="flex h-9 w-full shrink-0 space-x-2">
                <div class="text-nowrap">
                    <ButtonControl
                        callOnClick={() => (showGeneratedShacl = true)}
                        variant={showGeneratedShacl ? "" : "inline"}
                    >
                        Generated Constraints
                    </ButtonControl>
                </div>
                <div class="text-nowrap">
                    <ButtonControl
                        callOnClick={() => (showGeneratedShacl = false)}
                        variant={showGeneratedShacl ? "inline" : ""}
                    >
                        Constraints Files
                    </ButtonControl>
                </div>
            </div>
            <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
            <div
                class="flex min-h-0 flex-1 flex-col overflow-y-auto rounded"
                onclick={event =>
                    followFileLink(
                        event,
                        classWorkspaceName,
                        () => (showDialog = false),
                    )}
            >
                {#if loadStatus !== "loaded"}
                    <ConstraintsLoadStatus status={loadStatus} />
                {:else if showGeneratedShacl}
                    {@render shapes(
                        generated.namespaces,
                        generated.propertyShapes,
                        null,
                        "generated",
                    )}
                {:else}
                    <p class="font-semibold">
                        Files that mention "{property.label.value}"
                    </p>
                    {#each fileGroups as group (group.fileId)}
                        <div class="mt-2">
                            <FileLineLink
                                fileId={group.fileId}
                                label={group.fileName}
                            />
                            <AppliesToMark
                                schemaName={classSchemaName}
                                tokens={group.appliesVia}
                            />
                        </div>
                        {@render shapes(
                            group.namespaces,
                            group.propertyShapes,
                            group.fileId,
                            group.fileId,
                        )}
                    {:else}
                        <p>No constraints file mentions this property.</p>
                    {/each}
                {/if}
            </div>
        {/if}
    </div>
</ActionDialog>
