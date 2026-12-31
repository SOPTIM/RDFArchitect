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
    import { faFolder } from "@fortawesome/free-regular-svg-icons";
    import { faPlus } from "@fortawesome/free-solid-svg-icons";

    import { createPackageAndSelect } from "$lib/actions/packageActions.js";
    import EmptyStateCard from "$lib/components/EmptyStateCard.svelte";
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import NamespaceSelect from "$lib/components/NamespaceSelect.svelte";
    import TextAreaControl from "$lib/components/TextAreaControl.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import ModifyDataDialog from "$lib/dialog/ModifyDataDialog.svelte";
    import { mapReactivePackageToPackageDto } from "$lib/models/reactive/mapper/map-reactive-object-to-dto.js";
    import { ReactivePackage } from "$lib/models/reactive/models/reactive-package.svelte.js";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
    import { packageStore } from "$lib/stores/packageStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import {
        getPackageDisplayLabel,
        restorePackageLabelPrefix,
    } from "$lib/utils/package-label.js";

    let {
        showDialog = $bindable(),
        pack,
        readonly = false,
        workspaceName = null,
        schemaName = null,
    } = $props();

    let pkg = $state(null);
    let isNewPackage = $state(true);
    let namespaces = $state([]);
    let packages = $state([]);

    let isExternal = $derived(!!pack?.external);
    let isDefault = $derived(!!pack && pack.uuid == null);

    async function onOpen() {
        if (isDefault) {
            return;
        }
        namespaces =
            await workspaceStore.getSelectableNamespaces(workspaceName);

        if (!workspaceName || !schemaName) {
            packages = [];
            return;
        }

        const result = await packageStore.getPackages(
            workspaceName,
            schemaName,
        );
        packages = result ? [...result.internal, ...result.external] : [];

        if (pack) {
            isNewPackage = false;
            pkg = new ReactivePackage({
                uuid: pack.uuid,
                label: getPackageDisplayLabel(pack.label),
                namespace: pack.prefix,
                comment: pack.comment,
                compareNamespaces: namespaces,
            });
        } else {
            isNewPackage = true;
            pkg = new ReactivePackage();
        }
        pkg.label.violationChecks.push(value => {
            if (
                packages.some(
                    p =>
                        getPackageDisplayLabel(p.label) === value &&
                        p.uuid !== pkg.uuid.value,
                )
            ) {
                return ["must be unique"];
            }
            return [];
        });
    }

    async function savePackage() {
        if (!workspaceName || !schemaName) {
            return;
        }

        const res = await packageStore.savePackage(
            workspaceName,
            schemaName,
            toPackageDto(),
        );

        if (!res.error) {
            pkg.save();
            forceReloadTrigger.trigger();
        }

        return !res.error;
    }

    function toPackageDto() {
        const apiPackage = mapReactivePackageToPackageDto(pkg);
        apiPackage.label = restorePackageLabelPrefix(
            apiPackage.label,
            pack?.label,
        );
        return apiPackage;
    }

    async function createExternalPackage() {
        const { error } = await createPackageAndSelect(
            workspaceName,
            schemaName,
            toPackageDto(),
        );
        if (!error) {
            showDialog = false;
        }
    }
</script>

<ModifyDataDialog
    bind:showDialog
    {onOpen}
    saveChanges={savePackage}
    discardChanges={() => pkg?.reset()}
    hasChanges={!isExternal && !isDefault && (isNewPackage || pkg?.isModified)}
    isValid={pkg?.isValid}
    readonly={readonly || isExternal || isDefault}
    size={isDefault ? "w-full max-w-md" : undefined}
    title={isDefault
        ? null
        : isNewPackage
          ? "New Package"
          : readonly
            ? `View Package "${pkg.label.value}"`
            : `Edit Package "${pkg.label.backup}"`}
    titleBadge={isExternal ? { text: "External", variant: "external" } : null}
>
    {#if isDefault}
        <div class="mx-2">
            <EmptyStateCard
                plain
                icon={faFolder}
                title="Default package"
                description="Holds the classes of this schema that belong to no package. It has no label, namespace or comment, so there is nothing to edit."
            />
        </div>
    {:else if pkg}
        <div class="mx-2 flex h-full flex-col">
            <!-- LABEL -->
            <TextEditControl
                label="Label:"
                placeholder="package label..."
                bind:value={pkg.label.value}
                highlight={pkg.label.isModified}
                warn={!pkg.label.isValid}
                {readonly}
                buttons={getControlButtonsForReactiveObject(
                    pkg.label,
                    readonly,
                )}
            />
            <ViolationMessages violations={pkg.label.violations} />

            <!-- NAMESPACE -->
            <NamespaceSelect
                label="Namespace:"
                value={pkg.namespace.value}
                {namespaces}
                callOnChange={newNamespace =>
                    (pkg.namespace.value = newNamespace)}
                highlight={pkg.namespace.isModified}
                warn={!pkg.namespace.isValid}
                {readonly}
                buttons={getControlButtonsForReactiveObject(
                    pkg.namespace,
                    readonly,
                )}
            />
            <ViolationMessages violations={pkg.namespace.violations} />

            <!-- COMMENT -->
            <label for="package-edit-dialog-comment-text-area">Comment:</label>
            <TextAreaControl
                id="package-edit-dialog-comment-text-area"
                placeholder="comment..."
                bind:value={pkg.comment.value}
                highlight={pkg.comment.isModified}
                warn={!pkg.comment.isValid}
                {readonly}
                buttons={getControlButtonsForReactiveObject(
                    pkg.comment,
                    readonly,
                )}
            />
            <ViolationMessages violations={pkg.comment.violations} />
            {#if isExternal && !readonly}
                <div class="mt-4 flex justify-end">
                    <FaIconButton
                        containerClass=""
                        callOnClick={createExternalPackage}
                        disabled={!pkg.isValid}
                        icon={faPlus}
                        text="Create Package"
                        title="Add this package to the schema"
                    />
                </div>
            {/if}
        </div>
    {/if}
</ModifyDataDialog>
