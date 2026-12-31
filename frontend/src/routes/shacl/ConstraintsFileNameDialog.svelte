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
    import ViolationMessages from "$lib/components/ViolationMessages.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import { isInvalidConstraintsFileName } from "$lib/models/reactive/validity-rules/validityFunctions.js";

    let {
        showDialog = $bindable(),
        title,
        initialName = "",
        otherNames = [],
        onSubmit,
    } = $props();

    const inputId = `constraints-file-name-${crypto.randomUUID()}`;

    let name = $state("");

    const violations = $derived(isInvalidConstraintsFileName(name, otherNames));

    function onOpen() {
        name = initialName;
    }
</script>

<ActionDialog
    bind:showDialog
    {onOpen}
    {title}
    primaryLabel={title}
    disablePrimary={violations.length > 0 || name.trim() === initialName}
    onPrimary={() => onSubmit(name.trim())}
>
    <div class="mx-2 flex h-full flex-col">
        <label for={inputId} class="mb-1">Name</label>
        <input
            class="border-border bg-window-background focus:border-blue ring-none h-9 w-full rounded border-2 p-2 outline-none"
            type="text"
            id={inputId}
            placeholder="EQ-constraints.ttl"
            autocomplete="off"
            bind:value={name}
        />
        <ViolationMessages {violations} />
    </div>
</ActionDialog>
