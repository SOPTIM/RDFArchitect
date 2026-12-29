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
    import { faObjectGroup } from "@fortawesome/free-solid-svg-icons";

    import NavigationEntry from "$lib/components/navigation/NavigationEntry.svelte";
    import {
        ClassType,
        DiagramType,
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";
    import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";

    import ClassEntry from "./ClassEntry.svelte";
    import { compareByLabel } from "./packageNavigationUtils.svelte.js";

    let { workspaceNavEntry, crossProfileID, readonly = false } = $props();

    const NO_SCHEMA = { id: null };

    let isOpen = $state(false);
    let classes = $state([]);

    const isMergedViewSelected = $derived(
        !editorState.selectedGraph.getValue() &&
            editorState.selectedWorkspace.getValue() ===
                workspaceNavEntry.label &&
            editorState.selectedDiagram.getProperty("type") ===
                DiagramType.CROSS_PROFILE,
    );

    const classNavEntries = $derived(
        classes
            .map(cls => ({
                id: cls.uuid,
                label: cls.label,
                tooltip: cls.label,
                parent: {
                    id: crossProfileID,
                    open: () => selectMergedView(),
                },
            }))
            .sort(compareByLabel),
    );
    const rangeSiblings = $derived(
        classNavEntries.map(classNavEntry => ({
            classNavEntry,
            graphNavEntry: NO_SCHEMA,
        })),
    );

    $effect(() => {
        forceReloadTrigger.subscribe();
        if (!isOpen) {
            classes = [];
            return;
        }

        const cancellation = { cancelled: false };
        loadClasses(workspaceNavEntry.label, cancellation);

        return () => {
            cancellation.cancelled = true;
        };
    });

    async function loadClasses(workspaceName, cancellation) {
        const diagram = await crossProfileStore.getDiagram(workspaceName);
        if (cancellation.cancelled) return;
        classes = diagram?.classes ?? [];
    }

    function selectMergedView() {
        // Always overwritten, so that a schema the user left long ago does not
        // keep preselecting itself in the class editor.
        editorState.mergedViewOriginGraph.updateValue(
            editorState.selectedGraph.getValue(),
        );
        editorState.selectedWorkspace.updateValue(workspaceNavEntry.label);
        editorState.selectedGraph.updateValue(null);
        editorState.selectedDiagram.updateValue({
            type: DiagramType.CROSS_PROFILE,
            id: crossProfileID,
        });
    }
</script>

<div
    class="bg-border my-1 ml-10 h-0.5"
    role="presentation"
    oncontextmenu={e => e.stopPropagation()}
></div>

<div class="flex w-full flex-col items-stretch">
    <NavigationEntry
        level={1}
        label="Merged View"
        icon={faObjectGroup}
        hasChildren
        expanded={isOpen}
        isSelected={isMergedViewSelected}
        onclick={() => {
            selectMergedView();
        }}
        onToggle={() => (isOpen = !isOpen)}
    />
</div>

{#if isOpen && classNavEntries.length > 0}
    <div class="flex w-full flex-col items-stretch gap-[0.1rem]">
        {#each classNavEntries as classNavEntry (classNavEntry.id)}
            <ClassEntry
                {workspaceNavEntry}
                diagramId={editorState.selectedDiagram.getProperty("id")}
                graphNavEntry={NO_SCHEMA}
                {classNavEntry}
                {rangeSiblings}
                classType={ClassType.MERGED_CLASS}
                diagramType={DiagramType.CROSS_PROFILE}
                {readonly}
                level={2}
            />
        {/each}
    </div>
{/if}
