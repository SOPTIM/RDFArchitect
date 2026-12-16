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
    import { faBoxOpen } from "@fortawesome/free-solid-svg-icons";
    import { SvelteFlowProvider } from "@xyflow/svelte";
    import { untrack } from "svelte";

    import {
        getCustomDatasetViewRenderingData,
        getCustomProfileViewRenderingData,
        getRenderingDataParameterized,
    } from "$lib/api/generated/index.ts";
    import EmptyStateCard from "$lib/components/EmptyStateCard.svelte";
    import LoadingOverlay from "$lib/components/LoadingOverlay.svelte";
    import MermaidWrapper from "$lib/rendering/mermaid/mermaidWrapper.svelte";
    import SvelteFlowWrapper from "$lib/rendering/svelteflow/svelteFlowWrapper.svelte";
    import { renderOptions } from "$lib/renderOptions.svelte.js";
    import {
        editorState,
        forceReloadTrigger,
        DiagramType,
    } from "$lib/sharedState.svelte.js";
    import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import RenderFilterBar from "./RenderFilterBar.svelte";

    const MERMAID_FORMAT = "MERMAID";
    const SVELTEFLOW_FORMAT = "SVELTEFLOW";

    let isLoading = $state(false);
    /**
     * Whether the loading overlay hides the diagram, when it is opened or laid out anew. Otherwise,
     * e.g. while new classes of the open diagram are placed, it only blocks input, also of the
     * filter bar.
     */
    let coverWhileLoading = $state(false);

    let svelteFlowAPI = $state({});

    let response = $state(null);
    let isWorkspaceReadOnly = $state();
    let renderingFormat = $state(null);
    let mermaidWrapper = $state();
    let svelteFlowWrapper = $state();

    let displayDiagram = $state(true);
    let diagramRequestKey = null;
    let showSvelteFlowEmptyState = $derived(
        renderingFormat === SVELTEFLOW_FORMAT &&
            (response?.nodes?.length ?? 0) === 0,
    );

    $effect(() => {
        if (isLoading) {
            return;
        }
        // Loading the rendering data ends before the diagram starts its own layout; waiting a task
        // keeps the cover over that handover.
        const timer = setTimeout(() => (coverWhileLoading = false));
        return () => clearTimeout(timer);
    });

    $effect(async () => {
        forceReloadTrigger.subscribe();
        editorState.selectedWorkspace.subscribe();
        const workspace = editorState.selectedWorkspace.getValue();
        isWorkspaceReadOnly = workspace
            ? await workspaceStore.isReadOnly(workspace)
            : false;
    });

    $effect(async () => {
        forceReloadTrigger.subscribe();
        editorState.selectedWorkspace.subscribe();
        editorState.selectedGraph.subscribe();
        editorState.selectedDiagram.subscribe();

        const workspaceName = editorState.selectedWorkspace.getValue();
        const schemaName = editorState.selectedGraph.getValue();
        const diagramId = editorState.selectedDiagram.getProperty("id");
        const diagramType = editorState.selectedDiagram.getProperty("type");
        const filter = renderOptions.graphFilter();

        const nextDiagramRequestKey = getDiagramRequestKey(
            workspaceName,
            schemaName,
            diagramId,
            filter,
        );
        const hasCurrentResponse = untrack(() => !!response);
        const showBlockingLoading =
            nextDiagramRequestKey !== diagramRequestKey || !hasCurrentResponse;
        diagramRequestKey = nextDiagramRequestKey;

        if (showBlockingLoading) {
            isLoading = true;
            coverWhileLoading = true;
        }

        if (diagramId) {
            if (diagramType === DiagramType.CUSTOM_GRAPH_DIAGRAM) {
                await fetchGraphDiagramRenderingData(diagramId, filter);
            } else if (diagramType === DiagramType.CUSTOM_WORKSPACE_DIAGRAM) {
                await fetchWorkspaceDiagramRenderingData(diagramId);
            } else if (diagramType === DiagramType.CROSS_PROFILE) {
                await fetchCrossProfileRenderingData();
            } else {
                await fetchPackageRenderingData(
                    workspaceName,
                    schemaName,
                    diagramId,
                    filter,
                );
            }
        } else {
            response = null;
            renderingFormat = null;
            displayDiagram = false;
            isLoading = false;
        }
    });

    async function fetchPackageRenderingData(
        workspaceName,
        schemaName,
        packageUUID,
        filter,
    ) {
        let graphFilter = {
            packageUUID,
            includeEnumEntries: filter.includeEnumEntries,
            includeAttributes: filter.includeAttributes,
            includeAssociations: filter.includeAssociations,
            includeInheritance: filter.includeInheritance,
            includeRelationsToExternalPackages:
                filter.includeRelationsToExternalPackages,
            includePropertiesFromOtherProfiles:
                filter.includePropertiesFromOtherProfiles,
        };

        try {
            const { data, error } = await getRenderingDataParameterized({
                path: { workspaceName: workspaceName, schemaName: schemaName },
                body: graphFilter,
            });

            if (error) {
                response = null;
                renderingFormat = null;
                displayDiagram = false;
                isLoading = false;
            } else {
                response = data;
                renderingFormat = data.format;
                displayDiagram = true;
            }
        } catch (error) {
            console.error("Error fetching package rendering data:", error);
            response = null;
            renderingFormat = null;
            displayDiagram = false;
        } finally {
            isLoading = false;
        }
    }

    async function fetchWorkspaceDiagramRenderingData(diagramId) {
        try {
            const { data, error } = await getCustomDatasetViewRenderingData({
                path: {
                    workspaceName: editorState.selectedWorkspace.getValue(),
                    diagramId: diagramId,
                },
            });

            if (error) {
                displayDiagram = false;
            } else {
                response = data;
                renderingFormat = response.format;
                displayDiagram = true;
            }
        } catch (error) {
            console.error("Error fetching custom diagram data:", error);
            response = null;
            renderingFormat = null;
        } finally {
            isLoading = false;
        }
    }

    async function fetchGraphDiagramRenderingData(diagramId, filter) {
        try {
            const { data, error } = await getCustomProfileViewRenderingData({
                path: {
                    workspaceName: editorState.selectedWorkspace.getValue(),
                    schemaName: editorState.selectedGraph.getValue(),
                    diagramId: diagramId,
                },
                body: {
                    includeEnumEntries: filter.includeEnumEntries,
                    includeAttributes: filter.includeAttributes,
                    includeAssociations: filter.includeAssociations,
                    includeInheritance: filter.includeInheritance,
                    includePropertiesFromOtherProfiles:
                        filter.includePropertiesFromOtherProfiles,
                },
            });

            if (error) {
                displayDiagram = false;
            } else {
                response = data;
                renderingFormat = response.format;
                displayDiagram = true;
            }
        } catch (error) {
            console.error("Error fetching custom diagram data:", error);
            response = null;
            renderingFormat = null;
        } finally {
            isLoading = false;
        }
    }

    async function fetchCrossProfileRenderingData() {
        const { error, data } = await crossProfileStore.fetchRenderingData(
            editorState.selectedWorkspace.getValue(),
        );

        if (error || !data) {
            displayDiagram = false;
            response = null;
            renderingFormat = null;
        } else {
            response = data;
            renderingFormat = response.format;
            displayDiagram = true;
        }

        isLoading = false;
    }

    function getDiagramRequestKey(
        workspaceName,
        schemaName,
        packageUUID,
        filter,
    ) {
        return JSON.stringify({
            workspaceName,
            schemaName,
            packageUUID,
            filter,
        });
    }

    function handleResetView() {
        if (renderingFormat === MERMAID_FORMAT) {
            mermaidWrapper.resetTransform();
        } else if (renderingFormat === SVELTEFLOW_FORMAT) {
            svelteFlowWrapper.fitViewIncludingEdgePoints();
        }
    }
</script>

{#if editorState.selectedDiagram.getProperty("id")}
    <div class="bg-window-background relative flex h-full flex-col">
        {#if displayDiagram && !coverWhileLoading}
            <LoadingOverlay
                active={isLoading}
                mode="light"
                ariaLabel="Loading diagram"
            />
        {/if}
        {#if displayDiagram}
            <RenderFilterBar
                diagramType={editorState.selectedDiagram.getProperty("type")}
                onResetView={() => handleResetView()}
                onResetLayout={async () => {
                    coverWhileLoading = true;
                    await svelteFlowWrapper.applyELKLayout({ reset: true });
                }}
                showResetLayout={!isWorkspaceReadOnly &&
                    renderingFormat === SVELTEFLOW_FORMAT}
            />
        {/if}
        <div class="relative min-h-0 flex-1 overflow-hidden">
            {#if displayDiagram}
                {#if coverWhileLoading}
                    <LoadingOverlay
                        active={isLoading}
                        mode="cover"
                        ariaLabel="Loading diagram"
                    />
                {/if}
                {#if renderingFormat === MERMAID_FORMAT}
                    <MermaidWrapper
                        bind:isLoading
                        bind:this={mermaidWrapper}
                        mermaidString={response.mermaidString}
                    />
                {:else if renderingFormat === SVELTEFLOW_FORMAT}
                    <SvelteFlowProvider>
                        <SvelteFlowWrapper
                            bind:isLoading
                            bind:svelteFlowAPI
                            bind:this={svelteFlowWrapper}
                            nodes={JSON.parse(
                                JSON.stringify(response.nodes || []),
                            )}
                            edges={JSON.parse(
                                JSON.stringify(response.edges || []),
                            )}
                        />
                    </SvelteFlowProvider>
                    {#if showSvelteFlowEmptyState}
                        <div
                            class="pointer-events-none absolute inset-0 z-0 flex items-center justify-center"
                        >
                            <EmptyStateCard
                                title="No classes in this package"
                                description="Select another package to load a different diagram."
                                icon={faBoxOpen}
                            />
                        </div>
                    {/if}
                {/if}
            {:else}
                <div
                    class="absolute top-0 bottom-0 left-0 flex w-full items-center justify-center"
                >
                    <EmptyStateCard
                        title="No classes in this package"
                        description="Select another package to load a different diagram."
                        icon={faBoxOpen}
                    />
                </div>
            {/if}
        </div>
    </div>
{:else}
    <div class="bg-window-background flex h-full flex-col justify-between">
        <div class="relative h-full overflow-hidden">
            <div
                class="absolute top-0 bottom-0 left-0 flex w-full items-center justify-center"
            >
                <EmptyStateCard
                    title="No diagram requested yet"
                    description="Select a package to load and render its diagram."
                />
            </div>
        </div>
    </div>
{/if}
