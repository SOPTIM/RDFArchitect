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
    import { editorState } from "$lib/sharedState.svelte.js";

    import { constraintsFileHref } from "../constraintsFiles.js";

    let { fileId, line = null, label = null } = $props();

    const text = $derived(label ?? (line ? `line ${line}` : null));
</script>

<!--
  @component
  A link to a constraints file on the constraints page, at a line if one is given. Nothing for a
  shape without a file or a line, such as a generated or anonymous one.
-->

{#if fileId && text}
    <a
        data-constraints-file
        class="text-blue ml-2 text-sm underline"
        href={constraintsFileHref(
            editorState.selectedWorkspace.getValue(),
            fileId,
            line,
        )}
    >
        {text}
    </a>
{/if}
