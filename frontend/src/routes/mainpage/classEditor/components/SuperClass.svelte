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
    import { getContext, onMount, untrack } from "svelte";
    import { v4 as uuid } from "uuid";

    import { claimFocus } from "$lib/actions/claimFocus.js";
    import ResourceSelect from "$lib/components/ResourceSelect.svelte";
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import { getControlButtonsForReactiveObject } from "$lib/models/reactive/utils/reactive-objects-control-button-utils.js";
    import { superClassFocusRequest } from "$lib/propertyEditorRequest.svelte.js";
    import { editorState } from "$lib/sharedState.svelte.js";
    import { shortenIri } from "$lib/utils/iri.js";

    let { superClass, furtherSuperClasses = [] } = $props();

    const classEditorContext = getContext("classEditor");
    const id = uuid();
    let focusToken = $state(null);

    let classes = $derived(classEditorContext.classes);
    let readonly = $derived(classEditorContext.readOnly);
    let selectedIri = $derived.by(() => {
        const cls = classEditorContext.getClassByUuid(superClass.value);
        return cls ? cls.prefix + cls.label : superClass.value;
    });
    let furtherNames = $derived(
        furtherSuperClasses
            .map(({ prefix, label }) => prefix + label)
            .filter(iri => iri !== selectedIri)
            .map(iri => shortenIri(classEditorContext.namespaces, iri)),
    );

    $effect(() => {
        const request = superClassFocusRequest.current;
        if (
            request &&
            request.classUuid === classEditorContext.reactiveClass?.uuid?.value
        ) {
            focusToken = request.token;
            untrack(() => superClassFocusRequest.close());
        }
    });

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        readonly = classEditorContext.readOnly;
    });

    onMount(() => {
        readonly = classEditorContext.readOnly;
    });
</script>

<tr>
    <td class="text-blue pt-1 align-top whitespace-nowrap">
        <label for={id}>Derived from</label>
    </td>
    <td class="flex w-full flex-col space-x-1" use:claimFocus={focusToken}>
        <ResourceSelect
            {id}
            value={superClass.value}
            highlight={superClass.isModified}
            warn={!superClass.isValid}
            resources={classes}
            namespaces={classEditorContext.namespaces}
            getValue={cls => cls.uuid}
            getIri={cls => cls.prefix + cls.label}
            findByValue={classEditorContext.getClassByUuid}
            callOnChange={newSuperClass => (superClass.value = newSuperClass)}
            {readonly}
            buttons={getControlButtonsForReactiveObject(superClass, readonly)}
        />
        <ViolationMessages violations={superClass.violations} />
        {#if furtherNames.length > 0}
            <p class="text-text-subtle text-sm wrap-anywhere">
                Also derived from {furtherNames.join(", ")}
            </p>
        {/if}
    </td>
</tr>
