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
    import ImportProgressPanel from "$lib/components/ImportProgressPanel.svelte";
    import NamespacePrefixComparison from "$lib/components/NamespacePrefixComparison.svelte";
    import SkippedFilesNotice from "$lib/components/SkippedFilesNotice.svelte";

    /** The running import job of the dialog (`ImportJobRunner`). */
    let { job } = $props();

    const progress = $derived(job.progress);
</script>

{#if progress?.awaitingPrefixResolution}
    <SkippedFilesNotice
        heading="These files could not be read and will not be imported:"
        names={progress.failed.map(file => file.fileName)}
        placement="mx-2 mt-2"
    />
    <NamespacePrefixComparison
        comparison={progress.prefixComparison}
        bind:resolutions={job.prefixResolutions}
        bind:isValid={job.prefixResolutionsValid}
    />
{:else if progress}
    <ImportProgressPanel {progress} />
{/if}
