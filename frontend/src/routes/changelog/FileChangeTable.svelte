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
    import ButtonControl from "$lib/components/ButtonControl.svelte";

    import { describeFileChange } from "./fileChanges.js";

    const { files, onShowChanges } = $props();
</script>

<table class="w-full table-auto text-left text-xs">
    <thead class="text-default-text font-semibold">
        <tr>
            <th class="px-4 py-2">File</th>
            <th class="px-4 py-2">Change</th>
            <th class="w-0"></th>
        </tr>
    </thead>
    <tbody>
        {#each files as file (file.id)}
            {@const { name, operation, textChanged } = describeFileChange(file)}
            <tr class="border-border text-default-text border-t">
                <td class="px-4 py-2 break-all">{name}</td>
                <td class="px-4 py-2">{operation}</td>
                <td class="px-4 py-2">
                    {#if textChanged}
                        <ButtonControl callOnClick={() => onShowChanges(file)}>
                            Show changes
                        </ButtonControl>
                    {/if}
                </td>
            </tr>
        {/each}
    </tbody>
</table>
