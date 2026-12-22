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
    import { schemaWithTokens } from "../profiles.js";

    let { schemaName, tokens = [] } = $props();
</script>

<!--
  @component
  Marks a constraints file that profiles of the schema name. Nothing for a file that only mentions
  the class or property.
-->

{#if tokens.length}
    <span
        class="bg-green-background border-green-border text-green-text ml-2 inline-block rounded border px-2 text-sm"
        title="A profile of the schema names this file."
    >
        Applies to {schemaWithTokens(schemaName, tokens)}
    </span>
{/if}
