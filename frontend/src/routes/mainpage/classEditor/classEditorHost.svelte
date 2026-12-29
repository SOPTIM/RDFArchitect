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
        faCaretDown,
        faDiagramProject,
    } from "@fortawesome/free-solid-svg-icons";
    import { onMount, onDestroy, untrack } from "svelte";
    import { Fa } from "svelte-fa";

    import {
        extendToSchemaAndReveal,
        getClassSchemas,
        schemaLabel,
        schemaMarker,
        sourceCandidates,
        stubsDiffer,
    } from "$lib/actions/schemaExtensionActions.js";
    import Badge from "$lib/components/Badge.svelte";
    import { DropdownMenu } from "$lib/components/bitsui/dropdown/index.js";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import LoadingSpinner from "$lib/components/LoadingSpinner.svelte";
    import {
        eventStack,
        EventType,
    } from "$lib/eventhandling/closeEventManager.svelte.js";
    import { askForExtendSource } from "$lib/extendSourceRequest.svelte.js";
    import { schemaColors } from "$lib/graphColors.svelte.js";
    import { superClassFocusRequest } from "$lib/propertyEditorRequest.svelte.js";
    import {
        ClassType,
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";
    import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import ClassEditor from "./classEditor.svelte";

    let { workspaceName, schemaName, classUuid, isMerged } = $props();

    let mergedClass = $state(null);
    let resolving = $state(false);
    let loadingSchemas = $state(false);
    let creating = $state(false);
    let isWorkspaceReadOnly = $state(false);

    /**
     * The last merged class that resolved, and the stable uuid of the class behind it. Bookkeeping
     * rather than state: it is only read to find a class again whose merged id changed.
     */
    let lastResolved = null;

    let sourceSchemaName = $state(null);
    let sourceClassUuid = $state(null);
    let occurrences = $state([]);

    let activeSchemaName = $derived.by(() => {
        if (occurrences.length === 0) {
            return null;
        }
        const known = uri =>
            occurrences.some(entry => entry.schemaName === uri);
        const override = editorState.classEditorSchema.getValue();
        if (override?.classUuid === classUuid && known(override.schemaName)) {
            return override.schemaName;
        }
        if (schemaName && known(String(schemaName))) {
            return String(schemaName);
        }
        if (known(sourceSchemaName)) {
            return sourceSchemaName;
        }
        return occurrences[0].schemaName;
    });

    let activeOccurrence = $derived(
        occurrences.find(entry => entry.schemaName === activeSchemaName) ??
            null,
    );

    let definedOccurrences = $derived(
        occurrences.filter(occurrence => occurrence.present),
    );

    /**
     * The uuid a merged diagram shows the open class under. The merged class
     * and the occurrences are looked up separately, so it only counts while it
     * stands for one of them.
     */
    let mergedUuidOfOpenClass = $derived(
        (mergedClass?.sources ?? []).some(source =>
            definedOccurrences.some(
                occurrence => occurrence.classUUID === source.classUUID,
            ),
        )
            ? mergedClass.uuid
            : null,
    );

    /**
     * The schema a stub is copied from. The class does not have to be defined in
     * the schema it is opened from: it can be referenced there only.
     */
    let extendSource = $derived(
        definedOccurrences.find(
            occurrence => occurrence.schemaName === sourceSchemaName,
        ) ??
            definedOccurrences[0] ??
            null,
    );

    $effect(() => {
        if (!workspaceName || !classUuid) return;
        forceReloadTrigger.subscribe();

        if (!isMerged) {
            mergedClass = null;
            sourceSchemaName = schemaName ? String(schemaName) : null;
            sourceClassUuid = classUuid;
            return;
        }

        const cancellation = { cancelled: false };
        resolving = true;
        crossProfileStore
            .getDiagram(workspaceName)
            .then(diagram => {
                if (cancellation.cancelled) return;
                const classes = diagram?.classes ?? [];

                let found = classes.find(c => c.uuid === classUuid) ?? null;
                if (!found) {
                    found =
                        classes.find(c =>
                            c.sources?.some(s => s.classUUID === classUuid),
                        ) ?? null;
                }
                if (
                    !found &&
                    lastResolved?.sourceUuid &&
                    lastResolved.mergedUuid === classUuid
                ) {
                    // The merged id is derived from the class uri, so renaming
                    // a class — or undoing that rename — changes it underneath
                    // the selection. The class itself keeps its uuid, which is
                    // how it is found again.
                    found =
                        classes.find(c =>
                            c.sources?.some(
                                s => s.classUUID === lastResolved.sourceUuid,
                            ),
                        ) ?? null;
                }

                mergedClass = found;
                if (!found) {
                    sourceSchemaName = null;
                    sourceClassUuid = null;
                    return;
                }

                const source = preferredSource(found);
                sourceSchemaName = schemaNameOfSource(source);
                sourceClassUuid = source?.classUUID ?? null;
                lastResolved = {
                    mergedUuid: found.uuid,
                    sourceUuid: sourceClassUuid,
                };

                if (found.uuid !== classUuid && !schemaName) {
                    editorState.openClassMoves += 1;
                    editorState.selectedClass.updateValue({
                        type: ClassType.MERGED_CLASS,
                        id: found.uuid,
                    });
                }
            })
            .finally(() => {
                if (!cancellation.cancelled) resolving = false;
            });

        return () => {
            cancellation.cancelled = true;
        };
    });

    $effect(() => {
        forceReloadTrigger.subscribe();
        const currentWorkspace = workspaceName;
        const currentGraph = sourceSchemaName;
        const currentClass = sourceClassUuid;
        if (!currentWorkspace || !currentGraph || !currentClass) {
            occurrences = [];
            return;
        }

        const cancellation = { cancelled: false };
        loadingSchemas = true;
        Promise.all([
            getClassSchemas(currentWorkspace, currentClass),
            workspaceStore.isReadOnly(currentWorkspace),
        ])
            .then(([schemas, readOnly]) => {
                if (cancellation.cancelled) return;
                occurrences = schemas;
                isWorkspaceReadOnly = readOnly;
            })
            .catch(e => {
                console.error("failed to load the schemas of a class:", e);
                if (cancellation.cancelled) return;
                // Without the schemas the editor falls back to the schema the
                // class was opened from, so it stays usable.
                occurrences = [];
                isWorkspaceReadOnly = true;
            })
            .finally(() => {
                if (!cancellation.cancelled) loadingSchemas = false;
            });

        return () => {
            cancellation.cancelled = true;
        };
    });

    // Lets the navigation highlight the open class in every schema that has it, and the class
    // editor recognize the uuid a diagram asks it to reveal a property under.
    $effect(() => {
        editorState.openClassOccurrences.updateValue({
            workspaceName,
            activeSchemaName,
            mergedUuid: mergedUuidOfOpenClass,
            occurrences: definedOccurrences.map(occurrence => ({
                schemaName: occurrence.schemaName,
                classUUID: occurrence.classUUID,
            })),
        });
    });

    /**
     * A diagram asks to focus the super class of a class by the UUID it shows the class under. In a
     * merged diagram that is the merged UUID, while the editor knows the class by its UUID in the
     * schema it is opened in, so the request is passed on under that UUID.
     */
    $effect(() => {
        const request = superClassFocusRequest.current;
        const schemaClassUuid = activeOccurrence?.classUUID;
        if (
            request?.classUuid === classUuid &&
            schemaClassUuid &&
            schemaClassUuid !== classUuid
        ) {
            untrack(() => superClassFocusRequest.open(schemaClassUuid));
        }
    });

    onMount(() =>
        eventStack.addEvent(closeClassEditorHost, EventType.CLASS_EDITOR),
    );
    onDestroy(() => {
        eventStack.removeEvent(closeClassEditorHost);
        editorState.clearOpenClassOccurrences();
    });

    /**
     * Picks the source the merged class is opened with: the graph the user came
     * from if it defines the class, the first one otherwise.
     */
    function preferredSource(merged) {
        const originGraph =
            (schemaName ? String(schemaName) : null) ??
            editorState.mergedViewOriginGraph.getValue();
        const originSource = originGraph
            ? merged.sources?.find(s => schemaNameOfSource(s) === originGraph)
            : null;
        return originSource ?? merged.sources?.[0] ?? null;
    }

    function schemaNameOfSource(source) {
        return source?.schema?.name ?? null;
    }

    function selectSchema(occurrence) {
        if (occurrence.schemaName === activeSchemaName) {
            return;
        }
        editorState.classEditorSchema.updateValue({
            classUuid: classUuid,
            schemaName: occurrence.schemaName,
        });
    }

    /**
     * Creates the class in the schema the dropdown points at. When the schemas
     * that could be copied from do not agree on the class, the user picks one.
     */
    function createClassInSchema() {
        if (!activeOccurrence || !extendSource || creating) {
            return;
        }
        const candidates = sourceCandidates(
            occurrences,
            activeOccurrence.schemaName,
        );
        if (stubsDiffer(candidates)) {
            askForExtendSource({
                workspaceName,
                candidates,
                targetLabel: schemaLabel(activeOccurrence),
                onPick: createFrom,
            });
            return;
        }
        createFrom(extendSource);
    }

    async function createFrom(occurrence) {
        creating = true;
        try {
            await extendToSchemaAndReveal({
                workspaceName,
                classUuids: [occurrence.classUUID],
                targetSchemaName: activeOccurrence.schemaName,
                targetLabel: schemaLabel(activeOccurrence),
                selectedClassUuid: classUuid,
            });
        } finally {
            creating = false;
        }
    }

    function closeClassEditorHost(
        {
            workspaceName = null,
            schemaName = null,
            classUuid = null,
            classType = null,
        } = {
            workspaceName: null,
            schemaName: null,
            classUuid: null,
            classType: null,
        },
    ) {
        // Opening a class always starts in its own schema again, even when the
        // editor was switched over to another one before.
        editorState.clearClassEditorSchema();
        editorState.selectedClassWorkspace.updateValue(workspaceName);
        editorState.selectedClassGraph.updateValue(schemaName);
        editorState.selectedClass.updateValue({
            type: classType,
            id: classUuid,
        });
    }
</script>

<div class="relative h-full w-full">
    <div class="flex h-full flex-col">
        {#if loadingSchemas && definedOccurrences.length === 0}
            <div class="border-border shrink-0 border-b px-2 py-1">
                <div
                    class="bg-window-background border-button-border h-8 w-full animate-pulse rounded border border-solid"
                ></div>
            </div>
        {:else if definedOccurrences.length > 0 && activeOccurrence}
            <div class="border-border shrink-0 border-b px-2 py-1">
                <DropdownMenu.Root>
                    <DropdownMenu.Trigger class="w-full">
                        <div
                            class="bg-window-background text-default-text border-button-border flex h-8 w-full min-w-0 items-center gap-2 rounded border border-solid px-2 font-[350] shadow-xs"
                            title={activeOccurrence.schemaName}
                        >
                            <span
                                class="shrink-0"
                                style={schemaColors.get(
                                    workspaceName,
                                    activeOccurrence?.schemaName,
                                )
                                    ? `color: ${schemaColors.get(workspaceName, activeOccurrence?.schemaName)};`
                                    : ""}
                            >
                                <Fa icon={faDiagramProject} />
                            </span>
                            <span class="min-w-0 flex-1 truncate text-left">
                                {schemaLabel(activeOccurrence)}
                            </span>
                            <Fa icon={faCaretDown} />
                        </div>
                    </DropdownMenu.Trigger>
                    <DropdownMenu.Content
                        style="min-width: var(--bits-floating-anchor-width);"
                    >
                        {#each occurrences as occurrence (occurrence.schemaName)}
                            <DropdownMenu.Item.Button
                                faIcon={faDiagramProject}
                                iconColor={schemaColors.get(
                                    workspaceName,
                                    occurrence.schemaName,
                                )}
                                disabled={isWorkspaceReadOnly &&
                                    !occurrence.present}
                                onSelect={() => selectSchema(occurrence)}
                            >
                                <span
                                    class="flex w-full min-w-0 items-center gap-2"
                                >
                                    <span class="min-w-0 flex-1 truncate">
                                        {schemaLabel(occurrence)}
                                    </span>
                                    {#if !occurrence.present}
                                        <Badge
                                            text={schemaMarker(occurrence)}
                                            variant="external"
                                        />
                                    {/if}
                                </span>
                            </DropdownMenu.Item.Button>
                        {/each}
                    </DropdownMenu.Content>
                </DropdownMenu.Root>
            </div>
        {/if}

        {#if isMerged && !resolving && !mergedClass}
            <p class="text-default-text p-4 text-sm italic">
                No sources available for this class.
            </p>
        {:else if definedOccurrences.length === 0}
            <!-- No schema defines the class, so it is shown in the schema it
                 was opened from: the referenced only case, and the fallback
                 when the schemas could not be loaded. -->
            {#if sourceSchemaName && sourceClassUuid}
                <div class="h-full overflow-auto">
                    <ClassEditor
                        {workspaceName}
                        schemaName={sourceSchemaName}
                        classUuid={sourceClassUuid}
                    />
                </div>
            {/if}
        {:else if activeOccurrence && !activeOccurrence.present}
            <div
                class="text-default-text flex size-full flex-col items-center justify-center gap-3 p-4 text-center"
            >
                <span class="text-sm opacity-70">
                    This class does not exist in "{schemaLabel(
                        activeOccurrence,
                    )}" yet.
                </span>
                {#if !isWorkspaceReadOnly}
                    <ButtonControl
                        callOnClick={createClassInSchema}
                        disabled={creating}
                    >
                        Create Class in Schema
                    </ButtonControl>
                {/if}
            </div>
        {:else if activeOccurrence?.present}
            <div class="h-full overflow-auto">
                <ClassEditor
                    {workspaceName}
                    schemaName={activeOccurrence.schemaName}
                    classUuid={activeOccurrence.classUUID}
                />
            </div>
        {/if}
    </div>

    <!-- Loading the schema list only fills the dropdown, so it must not hold up
         the editor itself. -->
    {#if resolving}
        <div
            class="absolute inset-0 z-50 flex items-center justify-center bg-white/50"
        >
            <LoadingSpinner />
        </div>
    {/if}
</div>
