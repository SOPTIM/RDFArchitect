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
    import ResourceSelect from "$lib/components/ResourceSelect.svelte";
    import {
        compareNamespaces,
        formatNamespace,
        formatNamespaceOption,
        resolveNamespace,
    } from "$lib/utils/namespace.js";

    /**
     * Selects a namespace from a list or takes it as typed text, see `ResourceSelect`. The list
     * shows "cim: http://...", the field shows "cim" and the URI as tooltip. Typed prefixes, with
     * or without colon, and URIs of known namespaces resolve to the namespace URI.
     */
    let {
        /** The namespace URI, or the typed text if it matches no namespace. */
        value,
        /** The namespaces to offer, each with `prefix` and `uri`, listed by prefix and then URI. */
        namespaces = [],
        /** Called with the namespace URI, the typed text if it matches no namespace, or null if empty. */
        callOnChange = () => {},
        ...rest
    } = $props();

    let namespacesByOption = $derived(
        new Map(
            (namespaces ?? []).map(namespace => [
                formatNamespaceOption(namespace),
                namespace,
            ]),
        ),
    );
</script>

{#snippet namespaceOption(option)}
    {@const namespace = namespacesByOption.get(option)}
    {#if namespace?.prefix}
        <span class="font-semibold">{namespace.prefix}:</span>
        <span class="text-text-subtle truncate">{namespace.uri}</span>
    {:else}
        {option}
    {/if}
{/snippet}

<ResourceSelect
    {...rest}
    {value}
    resources={namespaces}
    compare={compareNamespaces}
    {namespaces}
    getValue={namespace => namespace.uri}
    getIri={namespace => namespace.uri}
    getLabel={formatNamespace}
    getOption={formatNamespaceOption}
    getTooltip={namespace => namespace.uri}
    resolveText={text => resolveNamespace(namespaces, text)}
    item={namespaceOption}
    {callOnChange}
/>
