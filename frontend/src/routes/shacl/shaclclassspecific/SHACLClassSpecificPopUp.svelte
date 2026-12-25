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
    import { getShaclRelatedToClass } from "$lib/api/generated/index.ts";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { ClassType, editorState } from "$lib/sharedState.svelte.js";

    import { followFileLink } from "../constraintsFiles.js";
    import ConstraintsLoadStatus from "../ConstraintsLoadStatus.svelte";
    import AppliesToMark from "./AppliesToMark.svelte";
    import ClassReferencedVia from "./ClassReferencedVia.svelte";
    import FileLineLink from "./FileLineLink.svelte";
    import SHACLShapeTtlRenderer from "./SHACLShapeTtlRenderer.svelte";

    let {
        workspaceName,
        schemaName,
        reactiveClass,
        showDialog = $bindable(),
    } = $props();

    let defaultShacl = () => ({
        namespaces: "",
        nodeShapes: [],
        propertyShapes: [],
        derivedPropertyShapes: [],
    });

    /** One entry per constraints file that mentions the class. */
    let fileGroups = $state([]);
    let generatedShacl = $state(defaultShacl());
    let showGeneratedShacl = $state(false);
    let fetchKey = $state(0);
    /** "loading", "loaded" or "failed". */
    let loadStatus = $state("loading");
    /** Counts the fetches, so that only the latest one changes what is shown. */
    let latestFetch = 0;

    function onOpen() {
        fetchShacl();
    }

    function onClose() {
        latestFetch++;
        fileGroups = [];
        generatedShacl = defaultShacl();
        fetchKey = 0;
        loadStatus = "loading";
    }

    /**
     * fetches the SHACL rules for the selected class.
     */
    async function fetchShacl() {
        const request = ++latestFetch;
        loadStatus = "loading";
        let result;
        try {
            result = await getShaclRelatedToClass({
                path: {
                    workspaceName: workspaceName,
                    schemaName: schemaName,
                    classUUID: reactiveClass.uuid.value,
                },
            });
        } catch (error) {
            result = { error };
        }
        if (request !== latestFetch) {
            return;
        }
        if (result.error) {
            console.warn("Failed to fetch SHACL:", result.error);
            loadStatus = "failed";
            return;
        }
        fileGroups = result.data.custom;
        generatedShacl = result.data.generated;
        fetchKey++;
        loadStatus = "loaded";
    }

    function goToClass(classUUID) {
        editorState.selectedClassWorkspace.updateValue(workspaceName);
        editorState.selectedClassGraph.updateValue(schemaName);
        editorState.selectedClass.updateValue({
            type: ClassType.SINGLE_CLASS,
            id: classUUID,
        });
        showDialog = false;
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    size="w-3/5 h-4/5"
    title={`Constraints (SHACL) for: "${reactiveClass.label.value}"`}
    primaryLabel={null}
>
    <div class="flex h-full flex-col space-y-2">
        <!-- main content area -->
        <div class="flex min-h-0 flex-1 space-x-2">
            <!-- main content/display of shacl shapes-->
            <div class="flex w-3/4 flex-col">
                <!-- button controls -->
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

                <!-- scrollable content area -->
                <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
                <div
                    class="min-h-0 w-full flex-1 overflow-y-auto"
                    onclick={event =>
                        followFileLink(
                            event,
                            workspaceName,
                            () => (showDialog = false),
                        )}
                >
                    {#key fetchKey}
                        {#if loadStatus !== "loaded"}
                            <ConstraintsLoadStatus status={loadStatus} />
                        {:else if showGeneratedShacl}
                            <SHACLShapeTtlRenderer
                                namespaces={generatedShacl.namespaces}
                                nodeShapesList={generatedShacl.nodeShapes}
                                propertyShapesWrapperList={generatedShacl.propertyShapes}
                                derivedPropertyShapesWrapperList={generatedShacl.derivedPropertyShapes}
                            />
                        {:else}
                            <p class="font-semibold">
                                Files that mention "{reactiveClass.label.value}"
                            </p>
                            {#each fileGroups as group (group.fileId)}
                                <div class="mt-2">
                                    <FileLineLink
                                        fileId={group.fileId}
                                        label={group.fileName}
                                    />
                                    <AppliesToMark
                                        {schemaName}
                                        tokens={group.appliesVia}
                                    />
                                    <SHACLShapeTtlRenderer
                                        namespaces={group.namespaces}
                                        nodeShapesList={group.nodeShapes}
                                        propertyShapesWrapperList={group.propertyShapes}
                                        derivedPropertyShapesWrapperList={group.derivedPropertyShapes}
                                        fileId={group.fileId}
                                    />
                                </div>
                            {:else}
                                <p>No constraints file mentions this class.</p>
                            {/each}
                        {/if}
                    {/key}
                </div>
            </div>

            <!-- sidebar -->
            <div class="w-1/4">
                <ClassReferencedVia
                    classUUID={editorState.selectedClass.getProperty("id")}
                    onClickOnClass={goToClass}
                />
            </div>
        </div>
    </div>
</ActionDialog>
