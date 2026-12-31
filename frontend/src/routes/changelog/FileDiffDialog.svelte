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
    import { faArrowDown, faArrowUp } from "@fortawesome/free-solid-svg-icons";

    import CheckBoxEditControl from "$lib/components/CheckBoxEditControl.svelte";
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import ActionDialog from "$lib/dialog/ActionDialog.svelte";
    import TurtleDiffEditor from "$lib/monaco/TurtleDiffEditor.svelte";

    import { readFileRevision } from "../shacl/constraintsFiles.js";
    import { describeFileChange } from "./fileChanges.js";

    const { file, workspaceName, onClose } = $props();

    let showDialog = $state(true);
    let inline = $state(false);
    let result = $state(null);
    let diffEditor = $state();

    const { name, operation } = $derived(describeFileChange(file));

    const texts = $derived(
        Promise.all(
            [file.revisionBefore, file.revisionAfter].map(revision =>
                revision
                    ? readFileRevision(workspaceName, file.id, revision)
                    : "",
            ),
        ),
    );

    const hasChangedLines = $derived(result?.added > 0 || result?.removed > 0);

    function summarize(before, after) {
        if (!before && !after) {
            return "The file is empty.";
        }
        if (!result) {
            return "Comparing…";
        }
        if (result.failure) {
            return result.failure;
        }
        if (result.incomplete) {
            return "The comparison reached its time limit and is incomplete: lines shown as changed may be the same in both texts.";
        }
        return hasChangedLines
            ? `+${result.added} −${result.removed} lines`
            : "No line changed. The texts differ only in line endings, the byte order mark or the final line break.";
    }
</script>

<!--
  @component
  Shows the text of a constraints file before and after a change. Mount it to open it.
-->

<ActionDialog
    bind:showDialog
    {onClose}
    size="w-11/12 h-11/12"
    title={`${name}: ${operation}`}
    primaryLabel={null}
>
    {#await texts}
        <p class="p-2 text-sm">Loading…</p>
    {:then [before, after]}
        <div class="flex h-full flex-col gap-2 p-2">
            <div class="flex shrink-0 items-center gap-2 text-sm">
                <p class="grow" role="status">{summarize(before, after)}</p>
                <CheckBoxEditControl
                    label="Inline"
                    labelFirst={false}
                    disabled={!result?.canBeInline}
                    title={result?.canBeInline === false
                        ? "Too many removed lines to show inline"
                        : undefined}
                    bind:value={inline}
                />
                {#each [["previous", faArrowUp], ["next", faArrowDown]] as [direction, icon] (direction)}
                    <div>
                        <FaIconButton
                            {icon}
                            title={`Go to the ${direction} change`}
                            disabled={!hasChangedLines}
                            callOnClick={() => diffEditor.goToChange(direction)}
                        />
                    </div>
                {/each}
            </div>
            <div class="min-h-0 flex-1">
                <TurtleDiffEditor
                    bind:this={diffEditor}
                    original={before}
                    modified={after}
                    {inline}
                    onResult={next => (result = next)}
                />
            </div>
        </div>
    {:catch error}
        <p class="text-red-text p-2 text-sm">{error.message}</p>
    {/await}
</ActionDialog>
