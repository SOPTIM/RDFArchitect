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
    import { untrack } from "svelte";

    import ComboBoxEditControl from "$lib/components/ComboBoxEditControl.svelte";
    import { expandIri, findResource, shortenIri } from "$lib/utils/iri.js";

    /**
     * Selects a resource, such as a class or a datatype, from a list or takes it as typed text.
     * The list shows prefixed names, e.g. "cim:ACLineSegment", followed by the label if they do not
     * end in it. The field shows the label and the list text as tooltip. Typed prefixed names, IRIs
     * and unique labels resolve to the resource, other text is passed on with a known prefix
     * expanded.
     *
     * The value changes when an option is picked, on Enter and when the field loses focus, not on
     * every key press.
     */
    let {
        label,
        placeholder = "",
        /** The value of the selected resource as `getValue` returns it, or the typed text. */
        value,
        /** The resources to offer. */
        resources = [],
        /** The namespaces to shorten and expand IRIs with, each with `prefix` and `uri`. */
        namespaces = [],
        /** Returns the value that identifies a resource, e.g. its UUID. */
        getValue,
        /** Returns the IRI of a resource. */
        getIri,
        /** Returns the label the field shows for a resource. */
        getLabel = resource => resource.label,
        /** Returns the text of a resource in the list. */
        getOption = resource => {
            const name = shortenIri(namespaces, getIri(resource));
            const label = getLabel(resource);
            return name.endsWith(label) ? name : `${name} (${label})`;
        },
        /** Returns the tooltip of a resource. */
        getTooltip = getOption,
        /** Orders the resources in the list, by label and then by list text unless given. */
        compare = (one, other) =>
            getLabel(one).localeCompare(getLabel(other), undefined, {
                sensitivity: "base",
            }) || getOption(one).localeCompare(getOption(other)),
        /** Returns the resource of a value, also one that is not offered. */
        findByValue = value =>
            resources.find(resource => getValue(resource) === value),
        /** Returns the value typed text stands for. */
        resolveText = text => {
            const resource = findResource(
                resources,
                text,
                namespaces,
                getIri,
                getLabel,
            );
            return resource ? getValue(resource) : expandIri(namespaces, text);
        },
        /** Renders an option of the list, see `ComboBoxEditControl`. */
        item = undefined,
        /** Called with the value of the resource, the typed text if it matches none, or null if empty. */
        callOnChange = () => {},
        id = crypto.randomUUID(),
        highlight = false,
        warn = false,
        disabled = false,
        readonly = false,
        buttons = [],
    } = $props();

    let text = $state(untrack(() => formatValue(value)));

    /** The text last shown for a value, to tell it apart from typed text. */
    let shownText = untrack(() => text);

    let resourcesByOption = $derived(
        new Map(
            (resources ?? [])
                .toSorted(compare)
                .map(resource => [getOption(resource), resource]),
        ),
    );

    let tooltip = $derived.by(() => {
        const resource = value ? findByValue(value) : undefined;
        return resource ? getTooltip(resource) : (value ?? "");
    });

    $effect(() => {
        show(value);
    });

    function formatValue(currentValue) {
        const resource = currentValue ? findByValue(currentValue) : undefined;
        return resource
            ? getLabel(resource)
            : shortenIri(namespaces, currentValue);
    }

    function show(currentValue) {
        shownText = formatValue(currentValue);
        text = shownText;
    }

    // Skips text that was not edited: a label shared by several resources does not resolve back.
    function commit(committedText) {
        if (committedText === shownText) {
            return;
        }
        select(resolveText(committedText));
    }

    function select(newValue) {
        const selected = newValue || null;
        if (selected !== (value ?? null)) {
            callOnChange(selected);
        }
        show(selected);
    }

    function handleKeyDown(event) {
        if (event.key === "Enter" && !event.defaultPrevented) {
            commit(text);
        }
    }

    function handleFocusOut(event) {
        if (!event.currentTarget.contains(event.relatedTarget)) {
            commit(text);
        }
    }

    /** Splits an option into its prefix with colon, or its namespace URI, and its local name. */
    function splitOption(option) {
        const iri = getIri(resourcesByOption.get(option));
        const end = option.startsWith(iri)
            ? Math.max(iri.lastIndexOf("#"), iri.lastIndexOf("/")) + 1
            : option.indexOf(":") + 1;
        return [option.slice(0, end), option.slice(end)];
    }
</script>

{#snippet resourceOption(option)}
    {@const [namespace, localName] = splitOption(option)}
    {#if namespace && localName}
        <span class="flex min-w-0">
            <span class="text-text-subtle">{namespace}</span>
            <span class="truncate">{localName}</span>
        </span>
    {:else}
        {option}
    {/if}
{/snippet}

<div
    class="w-full"
    onfocusout={handleFocusOut}
    onkeydown={handleKeyDown}
    role="none"
>
    <ComboBoxEditControl
        {id}
        {label}
        {placeholder}
        bind:value={text}
        optionValues={[...resourcesByOption.keys()]}
        item={item ?? resourceOption}
        callOnSelect={option => select(getValue(resourcesByOption.get(option)))}
        {tooltip}
        {highlight}
        {warn}
        {disabled}
        {readonly}
        {buttons}
    />
</div>
