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

    import ClassEditorButtons from "../../src/routes/mainpage/classEditor/components/ClassEditorButtons.svelte";

    let { reactiveClass: initialClass } = $props();

    let reactiveClass = $state.raw(initialClass);

    let showDiscardSaveConfirmDialog = $state(false);
    let pendingAction = $state(null);

    /** Asks about the unsaved changes, as a click on another class does. */
    export function askBeforeOpening(classUuid) {
        pendingAction = () =>
            editorState.selectedClass.updateValue({
                type: null,
                id: classUuid,
            });
        showDiscardSaveConfirmDialog = true;
    }

    /** Replaces the class, as a reload does. */
    export function reload(reloadedClass) {
        reactiveClass = reloadedClass;
    }
</script>

<ClassEditorButtons
    {reactiveClass}
    bind:showDiscardSaveConfirmDialog
    {pendingAction}
/>
