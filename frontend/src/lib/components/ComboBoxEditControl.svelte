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
    import InputWithButtonsControl from "$lib/components/InputWithButtonsControl.svelte";

    let {
        label,
        placeholder = "",
        value = $bindable(),
        callOnInput = () => {},
        /** Called with the option picked from the list, after `callOnInput`. */
        callOnSelect = () => {},
        optionValues = [],
        getOptionIsDisabled = () => false,
        id = crypto.randomUUID(),
        highlight = false,
        warn = false,
        disabled = false,
        readonly = false,
        buttons = [],
        tooltip = "",
        /**
         * How one option reads in the list, for a list whose entries say more than their value.
         * Left out, an option is its own text.
         */
        item = undefined,
    } = $props();

    const listId = crypto.randomUUID();

    let containerRef = $state(null);
    let listPosition = $state({ left: 0, top: 0, width: 0, clipTop: 0 });
    let listRequested = $state(false);
    let anchorVisible = $state(true);
    let highlightedIndex = $state(-1);

    let searchTerm = $derived(
        String(value ?? "")
            .trim()
            .toLowerCase(),
    );
    let suggestions = $derived(
        optionValues.filter(option =>
            String(option).toLowerCase().includes(searchTerm),
        ),
    );
    let inputIsOnlySuggestion = $derived(
        suggestions.length === 1 &&
            String(suggestions[0]).toLowerCase() === searchTerm,
    );
    let listActive = $derived(
        listRequested && suggestions.length > 0 && !inputIsOnlySuggestion,
    );
    let listOpen = $derived(listActive && anchorVisible);

    // Keeps listening while the list is hidden, so it shows again when the input scrolls back.
    $effect(() => {
        if (!listActive) {
            return;
        }
        const reposition = () => positionList();
        document.addEventListener("scroll", reposition, {
            capture: true,
            passive: true,
        });
        return () =>
            document.removeEventListener("scroll", reposition, {
                capture: true,
            });
    });

    function positionList() {
        const rect = containerRef?.getBoundingClientRect();
        if (!rect) {
            return;
        }
        const top = rect.bottom + 4;
        const visibleArea = scrollContainersVisibleArea();
        anchorVisible = rect.bottom <= visibleArea.bottom + 1;
        listPosition = {
            left: rect.left,
            top,
            width: rect.width,
            clipTop: Math.max(0, visibleArea.top - top),
        };
    }

    /**
     * Returns the vertical area that all scroll containers around the input show. The list is
     * portalled to the body, so they do not clip it themselves.
     * - Skips containers with hidden overflow, such as a dialog, because the list may overlap them.
     * - Stops before the body, because the list is fixed to the viewport.
     */
    function scrollContainersVisibleArea() {
        const area = { top: -Infinity, bottom: Infinity };
        for (
            let element = containerRef.parentElement;
            element && element !== document.body;
            element = element.parentElement
        ) {
            if (/auto|scroll/.test(getComputedStyle(element).overflowY)) {
                const bounds = element.getBoundingClientRect();
                area.top = Math.max(area.top, bounds.top);
                area.bottom = Math.min(area.bottom, bounds.bottom);
            }
        }
        return area;
    }

    function openList() {
        if (disabled || readonly) {
            return;
        }
        positionList();
        listRequested = true;
    }

    function closeList() {
        listRequested = false;
        highlightedIndex = -1;
    }

    function selectSuggestion(option) {
        if (option === undefined || getOptionIsDisabled(option)) {
            return;
        }
        value = option;
        callOnInput(option);
        callOnSelect(option);
        closeList();
    }

    function moveHighlight(step) {
        if (!listOpen) {
            openList();
            return;
        }
        const count = suggestions.length;
        let index =
            highlightedIndex === -1
                ? step > 0
                    ? 0
                    : count - 1
                : (highlightedIndex + step + count) % count;

        for (let tries = 0; tries < count; tries++) {
            if (!getOptionIsDisabled(suggestions[index])) {
                highlightedIndex = index;
                return;
            }
            index = (index + step + count) % count;
        }
        highlightedIndex = -1;
    }

    function handleInput(newValue) {
        openList();
        highlightedIndex = -1;
        callOnInput(newValue);
    }

    function handleKeyDown(event) {
        if (event.key === "ArrowDown" || event.key === "ArrowUp") {
            event.preventDefault();
            moveHighlight(event.key === "ArrowDown" ? 1 : -1);
            return;
        }
        if (!listOpen) {
            return;
        }
        if (event.key === "Enter" && highlightedIndex >= 0) {
            event.preventDefault();
            selectSuggestion(suggestions[highlightedIndex]);
            return;
        }
        if (event.key === "Escape") {
            event.preventDefault();
            event.stopPropagation();
            closeList();
        }
    }

    function handleFocusOut(event) {
        if (!containerRef?.contains(event.relatedTarget)) {
            closeList();
        }
    }

    function portalToBody(node) {
        document.body.appendChild(node);
        return {
            destroy: () => node.remove(),
        };
    }
</script>

<svelte:window onresize={() => listOpen && positionList()} />

<div class="block h-full w-full">
    <label for={id} class="text-default-text w-full font-semibold">
        {#if label}
            {label}
        {/if}
    </label>
    <div
        bind:this={containerRef}
        onfocusin={openList}
        onfocusout={handleFocusOut}
        onkeydown={handleKeyDown}
        role="none"
    >
        <InputWithButtonsControl
            type="text"
            {id}
            {highlight}
            {warn}
            {placeholder}
            bind:value
            callOnInput={handleInput}
            {disabled}
            {readonly}
            {buttons}
            title={tooltip}
            role="combobox"
            aria-autocomplete="list"
            aria-expanded={listOpen}
            aria-controls={listId}
            aria-activedescendant={highlightedIndex >= 0
                ? `${listId}-${highlightedIndex}`
                : undefined}
        />
    </div>
</div>

{#if listOpen}
    <ul
        use:portalToBody
        id={listId}
        role="listbox"
        data-dialog-layer
        class="menu-surface combobox-menu pointer-events-auto fixed snap-y snap-mandatory scroll-py-[0.35rem] overflow-y-auto scroll-smooth"
        style:left="{listPosition.left}px"
        style:top="{listPosition.top}px"
        style:width="{listPosition.width}px"
        style:clip-path={listPosition.clipTop > 0
            ? `inset(${listPosition.clipTop}px 0 0 0)`
            : undefined}
        data-state="open"
        onmousedown={event => event.preventDefault()}
    >
        {#each suggestions as option, index}
            <li
                id="{listId}-{index}"
                role="option"
                aria-selected={index === highlightedIndex}
                aria-disabled={getOptionIsDisabled(option)}
                class="menu-item h-9 snap-start truncate"
                class:menu-item--interactive={!getOptionIsDisabled(option)}
                class:menu-item--disabled={getOptionIsDisabled(option)}
                class:menu-item--highlighted={index === highlightedIndex}
                onclick={() => selectSuggestion(option)}
            >
                {#if item}
                    {@render item(option)}
                {:else}
                    {option}
                {/if}
            </li>
        {/each}
    </ul>
{/if}

<style>
    /* Stands out from the dialog, whose background the shared menu surface uses. */
    .combobox-menu {
        /* Six entries of 2.25rem plus padding and border, so no entry is cut off at the bottom. */
        max-height: calc(6 * 2.25rem + 0.7rem + 2px);
        background: var(--color-input-default-background);
        border-color: var(--color-button-border);
        box-shadow:
            0 10px 20px -5px rgb(0 0 0 / 0.15),
            0 4px 8px -4px rgb(0 0 0 / 0.1);
    }

    .menu-item--highlighted {
        background: var(--color-button-hover-background);
        color: var(--color-button-hover-text);
    }
</style>
