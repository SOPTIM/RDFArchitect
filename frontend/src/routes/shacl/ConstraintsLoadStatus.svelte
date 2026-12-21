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
    import LoadingSpinner from "$lib/components/LoadingSpinner.svelte";

    /** "loading" or "failed". */
    let { status } = $props();
</script>

<!--
  @component
  What a constraints view shows while its shapes are being loaded, or when they could not be loaded.
-->

{#if status === "failed"}
    <p class="text-red-text" role="alert">
        The constraints could not be loaded.
    </p>
{:else}
    <div class="text-text-subtle flex items-center gap-2" role="status">
        <LoadingSpinner size={16} stroke={2} ariaLabel="Loading constraints" />
        Loading constraints…
    </div>
{/if}
