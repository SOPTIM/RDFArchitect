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
    import { untrack } from "svelte";
    import { v4 as uuidv4 } from "uuid";

    import NamespaceSelect from "$lib/components/NamespaceSelect.svelte";
    import PackageSelect from "$lib/components/PackageSelect.svelte";
    import TextEditControl from "$lib/components/TextEditControl.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import WorkspaceAndGraphSelection from "$lib/components/WorkspaceAndGraphSelection.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { ReactiveValueWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-value-wrapper.svelte.js";
    import {
        isInvalidClassLabel,
        isInvalidNamespace,
    } from "$lib/models/reactive/validity-rules/validityFunctions.js";
    import { classStore } from "$lib/stores/classStore.ts";
    import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";
    import { packageStore } from "$lib/stores/packageStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import {
        ClassType,
        DiagramType,
        editorState,
        forceReloadTrigger,
    } from "../lib/sharedState.svelte.js";
    import { getClasses } from "./mainpage/classEditor/fetch-class-editor-context.js";

    let {
        showDialog = $bindable(),
        lockedWorkspaceName,
        lockedSchemaName,
        lockedPackage,
        classLayoutPosition = null,
        onClassCreated = () => {},
    } = $props();

    const uuid = uuidv4();
    const domIds = {
        workspaceName: "workspaceNameNewClass" + uuid,
        schemaName: "schemaNameNewClass" + uuid,
        classPackage: "classPackageNewClass" + uuid,
        classURINamespace: "classURINamespaceNewClass" + uuid,
        className: "classNameNewClass" + uuid,
    };

    const DEFAULT_PACKAGE = Object.freeze({
        uuid: null,
        prefix: null,
        label: "default",
    });

    let workspaceName = $state(null);
    let schemaName = $state(null);

    /** The UUID of the package, null for the default package, or typed text that matches no package. */
    let packageValue = $state(null);
    let classURINamespace = $state(null);

    let className = $state(null);
    let packages = $state([]);
    let namespaces = $state([]);

    let compareClasses = $state([]);
    let loading = $state(false);
    let latestLoad = null;
    const classPackage = $derived(findPackage(packageValue));

    let disableSubmit = $derived(
        !workspaceName ||
            !schemaName ||
            loading ||
            !classPackage ||
            !classURINamespace?.value ||
            !classURINamespace.isValid ||
            !className?.value ||
            (className?.violations.length ?? 0) > 0,
    );

    const normalizedLockedPackage = $derived(normalizePackage(lockedPackage));
    const packageSelectionLocked = $derived(!!normalizedLockedPackage);

    $effect(async () => {
        const ds = workspaceName;
        const graph = schemaName;

        await untrack(() => onWorkspaceOrGraphChanged(ds, graph));
    });

    /** Loads what the dialog offers for a schema. A later call makes an unfinished one obsolete. */
    async function onWorkspaceOrGraphChanged(ds, graph) {
        const load = {};
        latestLoad = load;
        loading = true;
        if (classURINamespace) classURINamespace.value = null;
        packageValue = null;

        // Only classes defined in this graph block a name; a name that is merely
        // referenced can be created and takes over that reference.
        const [loadedNamespaces, loadedPackages, loadedClasses] =
            await Promise.all([
                workspaceStore.getSelectableNamespaces(ds),
                getPackages(ds, graph),
                ds && graph ? getClasses(ds, graph, false) : [],
            ]);
        if (load !== latestLoad) {
            return;
        }
        namespaces = loadedNamespaces;
        packages = loadedPackages;
        compareClasses = loadedClasses;
        packageValue = packageSelectionLocked
            ? normalizedLockedPackage.uuid
            : findInitiallySelectedPackage();
        refreshClassNameValidation();
        loading = false;
    }

    function refreshClassNameValidation() {
        if (className && classURINamespace) {
            className = new ReactiveValueWrapper(className.value, label =>
                isInvalidClassLabel(label, classURINamespace, compareClasses),
            );
        }
    }

    function normalizePackage(pkg) {
        if (!pkg) return null;
        if (typeof pkg === "string") {
            return pkg === "default" ? { ...DEFAULT_PACKAGE } : null;
        }
        if (pkg.uuid == null) return { ...DEFAULT_PACKAGE };
        return pkg;
    }

    function findPackage(packageUuid) {
        if (packageUuid == null) return DEFAULT_PACKAGE;
        return packages.find(pkg => pkg.uuid === packageUuid) ?? null;
    }

    async function onOpen() {
        workspaceName =
            lockedWorkspaceName ?? editorState.selectedWorkspace.getValue();
        schemaName = lockedSchemaName ?? editorState.selectedGraph.getValue();

        classURINamespace = new ReactiveValueWrapper(null, namespace =>
            namespace ? isInvalidNamespace(namespace, namespaces) : [],
        );
        className = new ReactiveValueWrapper("", label =>
            isInvalidClassLabel(label, classURINamespace, compareClasses),
        );

        await onWorkspaceOrGraphChanged(workspaceName, schemaName);
    }

    function findInitiallySelectedPackage() {
        const diagramId = editorState.selectedDiagram.getProperty("id");
        const selectedPackageUUID = diagramId === "default" ? null : diagramId;
        return packages.some(pkg => pkg.uuid === selectedPackageUUID)
            ? selectedPackageUUID
            : null;
    }

    function onClose() {
        workspaceName = null;
        clearOnWorkspaceChange();
        className = null;
    }

    function clearOnWorkspaceChange() {
        namespaces = [];
        classURINamespace = null;
        schemaName = null;
        packages = [];
        packageValue = null;
    }

    async function getPackages(workspaceName, schemaName) {
        if (packageSelectionLocked) {
            return [normalizedLockedPackage];
        }
        if (!workspaceName || !schemaName) {
            return [];
        }

        const result = (await packageStore.getPackages(
            workspaceName,
            schemaName,
        )) ?? { internal: [], external: [] };
        return [...result.internal, ...result.external];
    }

    function snapshotFormState() {
        return {
            workspaceName,
            schemaName,
            className: className?.value,
            classURIPrefix: classURINamespace?.value,
            packageDTO: classPackage?.uuid == null ? null : classPackage,
            packageUUID: classPackage?.uuid ?? "default",
        };
    }

    function postNewClass(form) {
        const requestBody = {
            packageDTO: form.packageDTO,
            classURIPrefix: form.classURIPrefix,
            className: form.className,
        };
        if (classLayoutPosition) {
            requestBody.classLayoutPosition = classLayoutPosition;
        }

        return classStore.addClass(
            form.workspaceName,
            form.schemaName,
            requestBody,
        );
    }

    function updateEditorSelection(form, classUUID) {
        editorState.selectedWorkspace.updateValue(form.workspaceName);
        editorState.selectedGraph.updateValue(form.schemaName);
        editorState.selectedDiagram.updateValue({
            type: DiagramType.PACKAGE,
            id: form.packageUUID,
        });
        editorState.selectedClassWorkspace.updateValue(form.workspaceName);
        editorState.selectedClassGraph.updateValue(form.schemaName);
        editorState.selectedClass.updateValue({
            type: ClassType.SINGLE_CLASS,
            id: classUUID,
        });
    }

    function handleClassCreated(form, classUUID) {
        onClassCreated({
            classUUID,
            workspaceName: form.workspaceName,
            schemaName: form.schemaName,
            packageUUID: form.packageUUID,
            className: form.className,
        });
        updateEditorSelection(form, classUUID);
        crossProfileStore.invalidateWorkspace(form.workspaceName);
    }

    async function newClass() {
        const form = snapshotFormState();

        const { data, error } = await postNewClass(form);
        if (!error) {
            handleClassCreated(form, data);
        }
        forceReloadTrigger.trigger();
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {onClose}
    primaryLabel="Create Class"
    onPrimary={newClass}
    disablePrimary={disableSubmit}
    title="New Class"
>
    <div class="mx-2 flex h-full flex-col">
        <WorkspaceAndGraphSelection
            bind:workspace={workspaceName}
            bind:graph={schemaName}
            {lockedWorkspaceName}
            {lockedSchemaName}
            allowSelectionOfReadonlyWorkspaces={false}
            displayAsCard={false}
        />
        <label for={domIds.classPackage} class="mt-3 mb-1 block text-sm">
            Package
        </label>
        <PackageSelect
            id={domIds.classPackage}
            value={packageValue}
            {packages}
            {namespaces}
            callOnChange={packageUuid => (packageValue = packageUuid)}
            warn={!classPackage}
            disabled={packageSelectionLocked ||
                loading ||
                !workspaceName ||
                !schemaName}
            placeholder={workspaceName && schemaName
                ? "default"
                : "Select a schema first"}
        />

        <label for={domIds.classURINamespace} class="mt-3 mb-1 block text-sm">
            Namespace
        </label>
        {#if className && classURINamespace}
            <NamespaceSelect
                id={domIds.classURINamespace}
                value={classURINamespace.value}
                {namespaces}
                callOnChange={namespace =>
                    (classURINamespace.value = namespace)}
                warn={!classURINamespace.isValid}
                disabled={!workspaceName || loading}
                placeholder={workspaceName
                    ? "Select or enter a namespace"
                    : "Select a workspace first"}
            />
            <ViolationMessages violations={classURINamespace.violations} />
            <label for={domIds.className} class="mt-3 mb-1 block text-sm">
                Name
            </label>

            <TextEditControl
                id={domIds.className}
                placeholder="..."
                bind:value={className.value}
                warn={!className.isValid}
            />
            <ViolationMessages violations={className.violations} />
        {/if}
    </div>
</ActionDialog>
