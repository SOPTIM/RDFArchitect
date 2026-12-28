<!--
  -    Copyright (c) 2024-2026 SOPTIM AG
  -
  -    Licensed under the Apache License, Version 2.0 (the "License");
  -    you may not use this file except in compliance with the License.
  -    You may obtain a copy of the License at
  -
  -    http://www.apache.org/licenses/LICENSE-2.0
  -
  -    Unless required by applicable law or agreed to in writing, software
  -    distributed under the License is distributed on an "AS IS" BASIS,
  -    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  -    See the License for the specific language governing permissions and
  -    limitations under the License.
  -->
<script>
    import {
        faCircleInfo,
        faMinus,
        faPlus,
        faRotateLeft,
        faTags,
    } from "@fortawesome/free-solid-svg-icons";
    import { tick } from "svelte";
    import { Fa } from "svelte-fa";

    import Badge from "$lib/components/Badge.svelte";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import ComboBoxEditControl from "$lib/components/ComboBoxEditControl.svelte";
    import EmptyStateCard from "$lib/components/EmptyStateCard.svelte";
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import InfoTooltip from "$lib/components/InfoTooltip.svelte";
    import List from "$lib/components/List.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import ModifyDataDialog from "$lib/dialog/ModifyDataDialog.svelte";
    import { mapNamespaceDtoToReactiveNamespace } from "$lib/models/reactive/mapper/map-dto-to-reactive-object.js";
    import { mapReactiveNamespaceToNamespaceDto } from "$lib/models/reactive/mapper/map-reactive-object-to-dto.js";
    import { ReactiveNamespace } from "$lib/models/reactive/models/reactive-namespace.svelte.js";
    import { ReactiveObjectsArrayWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-objects-array-wrapper.svelte.js";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { namespacePrefixesAreUnique } from "$lib/models/reactive/validity-rules/validityFunctions.js";
    import {
        editorState,
        forceReloadTrigger,
    } from "$lib/sharedState.svelte.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { withColon } from "$lib/utils/namespace.js";

    let {
        showDialog = $bindable(),
        lockedWorkspaceName,
        /** IRIs to add as new rows on open, with their configured prefix if there is one. */
        newNamespaceIris = [],
    } = $props();

    let workspaceName = $state("");
    let readonly = $state(false);
    let namespaces = $state(null);
    let availableNamespaces = $state([]);

    let listRef;

    /** Namespaces the workspace uses or configures that no row keeps a prefix for. */
    const undefinedNamespaces = $derived.by(() => {
        const keptIris = new Set(
            (namespaces?.values ?? [])
                .filter(namespace => !namespace.markedForRemoval)
                .map(namespace => namespace.iri.value),
        );
        return availableNamespaces.filter(
            available => !keptIris.has(available.iri),
        );
    });

    const availableNamespacesByIri = $derived(
        new Map(
            availableNamespaces.map(available => [available.iri, available]),
        ),
    );

    /** Ignores new rows marked for removal, because saving drops them anyway. */
    const hasChanges = $derived(
        !!namespaces &&
            (namespaces.backup.some(
                entry => entry.isModified || !namespaces.values.includes(entry),
            ) ||
                namespaces.values.some(
                    entry =>
                        !namespaces.backup.includes(entry) &&
                        !entry.markedForRemoval,
                )),
    );

    async function onOpen() {
        workspaceName =
            lockedWorkspaceName ?? editorState.selectedWorkspace.getValue();
        if (!workspaceName) return;
        availableNamespaces = [];
        const available = workspaceStore.getAvailableNamespaces(workspaceName);
        readonly = await workspaceStore.isReadOnly(workspaceName);
        await loadNamespaces(workspaceName);
        availableNamespaces = await available;
        addNewNamespaces();
    }

    async function loadNamespaces(workspaceNameLocal) {
        const namespaceDTOs =
            await workspaceStore.getNamespaces(workspaceNameLocal);
        const objectsForReactiveNamespaces = namespaceDTOs.map(namespaceDto => {
            return mapNamespaceDtoToReactiveNamespace(namespaceDto);
        });
        namespaces = new ReactiveObjectsArrayWrapper(
            objectsForReactiveNamespaces,
            ReactiveNamespace,
            (namespace, namespacesArray) => {
                namespace.prefix.violationChecks.push(prefix =>
                    namespacePrefixesAreUnique(
                        prefix,
                        namespacesArray.filter(
                            entry => !entry.markedForRemoval,
                        ),
                    ),
                );
            },
        );
    }

    async function saveNamespaces() {
        // Colon normalization: add trailing ":" if missing
        namespaces.values.forEach(namespace => {
            if (
                namespace.prefix.value &&
                !namespace.prefix.value.includes(":")
            ) {
                namespace.prefix.value = namespace.prefix.value + ":";
            }
        });
        const namespaceDTOs = namespaces.values
            .filter(namespace => !namespace.markedForRemoval)
            .map(namespace => mapReactiveNamespaceToNamespaceDto(namespace));
        const { error } = await workspaceStore.saveNamespaces(
            workspaceName,
            namespaceDTOs,
        );

        if (!error) {
            namespaces.values
                .filter(namespace => namespace.markedForRemoval)
                .forEach(namespace => namespaces.remove(namespace, true));
            namespaces.save();
            forceReloadTrigger.trigger();
        }
        return !error;
    }

    /**
     * Adds each row empty and fills it afterwards, so the values count as unsaved changes. Keeps
     * the order of {@link newNamespaceIris}, because each row is added at the top.
     */
    function addNewNamespaces() {
        newNamespaceIris.toReversed().forEach(iri => {
            namespaces.prepend();
            const namespace = namespaces.values[0];
            namespace.iri.value = iri;
            fillConfiguredPrefix(namespace, iri);
        });
    }

    async function addNamespace() {
        namespaces.prepend();
        await tick();
        listRef?.scrollToTop?.();
    }

    /**
     * Drops a new empty row and marks any other row for removal on save. A row that existed on
     * open shows its original values again, because those are what saving deletes.
     */
    function removeNamespace(namespace) {
        const isNew = !namespaces.backup.includes(namespace);
        if (isNew && !namespace.prefix.value && !namespace.iri.value) {
            namespaces.remove(namespace, true);
            return;
        }
        if (!isNew) {
            namespace.reset();
        }
        namespace.markedForRemoval = true;
    }

    function fillConfiguredPrefix(namespace, iri) {
        const configuredPrefix =
            availableNamespacesByIri.get(iri)?.configuredPrefix;
        if (configuredPrefix && !namespace.prefix.value) {
            namespace.prefix.value = withColon(configuredPrefix);
        }
    }
</script>

{#snippet namespaceOption(iri)}
    <span class="flex min-w-0 flex-1 items-center justify-between gap-4">
        <span class="truncate">{iri}</span>
        <span class="flex shrink-0 gap-1">
            {#if availableNamespacesByIri.get(iri)?.usedAsPredicate}
                <span
                    class="flex"
                    title="Used as a property. RDF/XML exports need a prefix for it, otherwise they generate one such as j.0."
                    data-testid="predicate-badge"
                >
                    <Badge text="Predicate" variant="muted" />
                </span>
            {/if}
            {#if availableNamespacesByIri.get(iri)?.usedAsResource}
                <span
                    class="flex"
                    title="Used as a subject or object."
                    data-testid="resource-badge"
                >
                    <Badge text="Resource" variant="muted" />
                </span>
            {/if}
        </span>
    </span>
{/snippet}

{#snippet struckThrough(text)}
    <div
        class="text-default-text bg-default-background flex h-8 w-full items-center rounded border border-transparent px-1 font-[350]"
    >
        <span
            class="relative max-w-full truncate px-0.5 before:absolute before:inset-x-0 before:top-1/2 before:border-t before:border-current"
        >
            {text}
        </span>
    </div>
{/snippet}

<ModifyDataDialog
    bind:showDialog
    {onOpen}
    saveChanges={saveNamespaces}
    discardChanges={() => namespaces?.reset()}
    {hasChanges}
    isValid={namespaces?.isValid}
    {readonly}
    title="{readonly ? 'View' : 'Edit'} Namespaces - {workspaceName}"
>
    <div class="mx-2 flex flex-col">
        {#if undefinedNamespaces.length > 0}
            <div class="mb-2 flex-none" data-testid="undefined-namespaces">
                <div
                    class="border-blue bg-lightblue text-default-text flex items-center gap-2 rounded border px-3 py-2 text-sm"
                    role="status"
                >
                    <Fa icon={faCircleInfo} class="text-blue shrink-0" />
                    <p class="font-semibold">
                        {undefinedNamespaces.length === 1
                            ? "1 namespace has no prefix."
                            : `${undefinedNamespaces.length} namespaces have no prefix.`}
                    </p>
                    <InfoTooltip
                        text="These namespaces are used in the schemas of this workspace or configured in the application. To define a prefix for one, add a namespace with + and pick it from the suggestions of the IRI field."
                        side="bottom"
                    />
                </div>
            </div>
        {/if}

        <div class="min-h-0 flex-1">
            <!-- Half the window height, rounded down to whole rows of 2rem plus 0.125rem spacing, so no row is cut off at the bottom. -->
            <List
                bind:this={listRef}
                legend="Namespaces"
                isCollapsible={false}
                scrollClass="h-[round(down,50vh,2.125rem)] snap-y snap-mandatory scroll-smooth"
            >
                {#snippet actions()}
                    {#if !readonly}
                        <div class="mb-0.5 w-8">
                            <FaIconButton
                                callOnClick={addNamespace}
                                icon={faPlus}
                                title="Add namespace"
                            />
                        </div>
                    {/if}
                {/snippet}

                {#snippet contents()}
                    <colgroup>
                        <col class="w-48" />
                        <col class="w-auto" />
                        {#if !readonly}
                            <col class="w-8" />
                        {/if}
                    </colgroup>

                    <tbody>
                        {#if namespaces?.values.length > 0}
                            {#each namespaces.values as namespace}
                                <tr
                                    data-testid="namespace-row"
                                    class="snap-start {namespace.markedForRemoval
                                        ? 'opacity-60'
                                        : ''}"
                                >
                                    {#if namespace.markedForRemoval}
                                        <td>
                                            {@render struckThrough(
                                                namespace.prefix.value,
                                            )}
                                        </td>
                                        <td>
                                            {@render struckThrough(
                                                namespace.iri.value,
                                            )}
                                        </td>
                                    {:else}
                                        <td>
                                            <TextEditControl
                                                placeholder="prefix..."
                                                bind:value={
                                                    namespace.prefix.value
                                                }
                                                {readonly}
                                                highlight={namespace.prefix
                                                    .isModified}
                                                warn={!namespace.prefix.isValid}
                                                buttons={getControlButtonsForReactiveObject(
                                                    namespace.prefix,
                                                    readonly,
                                                )}
                                            />
                                        </td>

                                        <td>
                                            <ComboBoxEditControl
                                                placeholder="uri..."
                                                bind:value={namespace.iri.value}
                                                optionValues={undefinedNamespaces.map(
                                                    available => available.iri,
                                                )}
                                                item={namespaceOption}
                                                callOnInput={iri =>
                                                    fillConfiguredPrefix(
                                                        namespace,
                                                        iri,
                                                    )}
                                                {readonly}
                                                highlight={namespace.iri
                                                    .isModified}
                                                warn={!namespace.iri.isValid}
                                                buttons={getControlButtonsForReactiveObject(
                                                    namespace.iri,
                                                    readonly,
                                                )}
                                            />
                                        </td>
                                    {/if}

                                    {#if !readonly}
                                        <td>
                                            {#if namespace.markedForRemoval}
                                                <ButtonControl
                                                    callOnClick={() =>
                                                        (namespace.markedForRemoval = false)}
                                                    title="Restore namespace"
                                                >
                                                    <Fa icon={faRotateLeft} />
                                                </ButtonControl>
                                            {:else}
                                                <ButtonControl
                                                    callOnClick={() =>
                                                        removeNamespace(
                                                            namespace,
                                                        )}
                                                    title="Remove namespace"
                                                >
                                                    <Fa icon={faMinus} />
                                                </ButtonControl>
                                            {/if}
                                        </td>
                                    {/if}
                                </tr>
                                {#if !namespace.isValid}
                                    <tr>
                                        <td class="align-top">
                                            <ViolationMessages
                                                violations={namespace.prefix
                                                    .violations}
                                            />
                                        </td>
                                        <td class="align-top">
                                            <ViolationMessages
                                                violations={namespace.iri
                                                    .violations}
                                            />
                                        </td>
                                        <td></td>
                                    </tr>
                                {/if}
                            {/each}
                        {:else}
                            <tr>
                                <td colspan={readonly ? 2 : 3} class="py-4">
                                    {#if readonly}
                                        <EmptyStateCard
                                            icon={faTags}
                                            title="No prefixes defined"
                                            description="This workspace defines no prefixes."
                                        />
                                    {:else}
                                        <EmptyStateCard
                                            icon={faTags}
                                            title="No prefixes defined"
                                            description="Prefixes shorten namespace IRIs."
                                        >
                                            <FaIconButton
                                                callOnClick={addNamespace}
                                                icon={faPlus}
                                                text="Add prefix"
                                                containerClass="w-fit"
                                            />
                                        </EmptyStateCard>
                                    {/if}
                                </td>
                            </tr>
                        {/if}
                    </tbody>
                {/snippet}
            </List>
        </div>
    </div>
</ModifyDataDialog>
