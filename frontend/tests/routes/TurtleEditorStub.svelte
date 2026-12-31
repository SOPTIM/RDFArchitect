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

<script module>
    /** The lines `reveal` was asked to show, across all instances. */
    export const revealed = [];
</script>

<script>
    // Stands in for TurtleEditor, whose Monaco does not run in jsdom.
    let { value = $bindable(), readOnly = false } = $props();

    export function reveal(line) {
        revealed.push(line);
    }
</script>

<textarea aria-label="Turtle" readonly={readOnly} bind:value></textarea>
