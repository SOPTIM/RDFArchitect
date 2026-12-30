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
        faFileLines,
        faFolder,
        faFolderOpen,
    } from "@fortawesome/free-regular-svg-icons";
    import { Fa } from "svelte-fa";

    import Badge from "$lib/components/Badge.svelte";
    import NamespaceSelect from "$lib/components/NamespaceSelect.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { URI } from "$lib/models/dto/uri.ts";
    import {
        isInvalidLabel,
        isInvalidNamespace,
    } from "$lib/models/reactive/validity-rules/validityFunctions.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { shortenIri } from "$lib/utils/iri.js";
    import {
        getPackageDisplayLabel,
        withPackageLabelPrefix,
    } from "$lib/utils/package-label.js";

    let {
        showDialog = $bindable(),
        workspaceName,
        targetLabel = "",
        superClassIris = [],
        corePackageIris = [],
        packageIris = [],
        onPick = () => {},
        onCancel = () => {},
    } = $props();

    const SECTION_HEADING =
        "text-xs font-semibold tracking-wide uppercase opacity-60";

    const domId = "superclass-package-" + crypto.randomUUID();
    const initial = corePackageIris[0]
        ? new URI(corePackageIris[0])
        : { prefix: new URI(superClassIris[0] ?? "").prefix, suffix: "Core" };

    let namespaces = $state([]);
    let useDefaultPackage = $state(false);
    let namespace = $state(initial.prefix);
    let label = $state(getPackageDisplayLabel(initial.suffix));

    let namespaceViolations = $derived(
        isInvalidNamespace(namespace ?? "", namespaces),
    );
    let labelViolations = $derived(isInvalidLabel(label ?? ""));
    let packageIri = $derived(
        namespaceViolations.length === 0 && labelViolations.length === 0
            ? namespace + withPackageLabelPrefix(label)
            : null,
    );

    /** Returns a package IRI as the workspace prefix and the label shown in the navigation. */
    function displayName(iri) {
        const uri = new URI(iri);
        return (
            shortenIri(namespaces, uri.prefix) +
            getPackageDisplayLabel(uri.suffix)
        );
    }

    function pickExisting(iri) {
        const uri = new URI(iri);
        useDefaultPackage = false;
        namespace = uri.prefix;
        label = getPackageDisplayLabel(uri.suffix);
    }

    async function onOpen() {
        namespaces =
            (await workspaceStore.getSelectableNamespaces(workspaceName)) ?? [];
    }

    function confirm() {
        onPick({ superClassPackage: useDefaultPackage ? null : packageIri });
    }

    function optionClass(selected) {
        return `flex cursor-pointer gap-3 rounded-md border p-3 transition-colors ${
            selected
                ? "border-blue bg-lightblue"
                : "border-border hover:bg-nav-hover-background"
        }`;
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    onClose={onCancel}
    title="Extend with Inheritance"
    primaryLabel="Extend Class"
    disablePrimary={!useDefaultPackage && !packageIri}
    onPrimary={confirm}
>
    <div class="text-default-text flex flex-col gap-3 px-3 py-2 text-sm">
        <h3 class="flex items-baseline gap-1.5">
            <span class={SECTION_HEADING}>Superclasses copied to</span>
            <span class="font-semibold">
                {targetLabel || "the target schema"}
            </span>
        </h3>
        <ul
            class="border-border bg-window-background divide-border max-h-56 divide-y overflow-y-auto rounded-md border"
        >
            {#each superClassIris as iri (iri)}
                {@const uri = new URI(iri)}
                <li class="flex items-center gap-2 px-3 py-1.5" title={iri}>
                    <Fa icon={faFileLines} class="text-blue shrink-0" />
                    <span class="flex min-w-0 truncate">
                        <span class="text-text-subtle">
                            {shortenIri(namespaces, uri.prefix)}
                        </span>
                        <span class="font-medium">{uri.suffix}</span>
                    </span>
                </li>
            {/each}
        </ul>

        <h3 class="mt-2 {SECTION_HEADING}">Target package</h3>
        <div class="flex flex-col gap-2">
            <div
                class={optionClass(!useDefaultPackage)}
                onfocusin={() => (useDefaultPackage = false)}
            >
                <input
                    id={domId + "-package"}
                    type="radio"
                    name={domId}
                    class="mt-1"
                    checked={!useDefaultPackage}
                    onchange={() => (useDefaultPackage = false)}
                />
                <span class="flex min-w-0 flex-1 flex-col gap-2">
                    <label
                        for={domId + "-package"}
                        class="flex cursor-pointer items-center gap-2"
                    >
                        <Fa icon={faFolder} class="text-blue shrink-0" />
                        {#if packageIri}
                            <span class="font-semibold" title={packageIri}>
                                {displayName(packageIri)}
                            </span>
                            <span class="flex">
                                <Badge
                                    text={packageIris.includes(packageIri)
                                        ? "Existing"
                                        : "New"}
                                    variant={packageIris.includes(packageIri)
                                        ? "muted"
                                        : "default"}
                                />
                            </span>
                        {:else}
                            <span class="font-semibold">Package</span>
                        {/if}
                    </label>
                    {#if corePackageIris.length > 1}
                        <span class="flex flex-wrap items-center gap-1.5">
                            <span class="text-text-subtle text-xs">
                                Existing Core packages:
                            </span>
                            {#each corePackageIris as iri (iri)}
                                <button
                                    type="button"
                                    title={iri}
                                    class="rounded-full border px-2 py-0.5 text-xs transition-colors {iri ===
                                    packageIri
                                        ? 'border-blue bg-window-background'
                                        : 'border-border hover:bg-nav-hover-background'}"
                                    onclick={() => pickExisting(iri)}
                                >
                                    {displayName(iri)}
                                </button>
                            {/each}
                        </span>
                    {/if}
                    <span class="grid grid-cols-2 gap-3">
                        <span class="flex flex-col">
                            <NamespaceSelect
                                id={domId + "-namespace"}
                                label="Namespace"
                                value={namespace}
                                {namespaces}
                                placeholder="Select or enter a namespace"
                                warn={!!namespace &&
                                    namespaceViolations.length > 0}
                                callOnChange={selected =>
                                    (namespace = selected)}
                            />
                            <ViolationMessages
                                violations={namespace && !useDefaultPackage
                                    ? namespaceViolations
                                    : []}
                            />
                        </span>
                        <span class="flex flex-col">
                            <TextEditControl
                                id={domId + "-label"}
                                label="Label"
                                bind:value={label}
                                warn={labelViolations.length > 0}
                            />
                            <ViolationMessages
                                violations={useDefaultPackage
                                    ? []
                                    : labelViolations}
                            />
                        </span>
                    </span>
                </span>
            </div>
            <label class={optionClass(useDefaultPackage)}>
                <input
                    type="radio"
                    name={domId}
                    class="mt-1"
                    checked={useDefaultPackage}
                    onchange={() => (useDefaultPackage = true)}
                />
                <span class="flex flex-col gap-0.5">
                    <span class="flex items-center gap-2 font-semibold">
                        <Fa icon={faFolderOpen} class="text-blue shrink-0" />
                        default
                    </span>
                    <span class="text-text-subtle">
                        The classes belong to no package.
                    </span>
                </span>
            </label>
        </div>
    </div>
</ActionDialog>
