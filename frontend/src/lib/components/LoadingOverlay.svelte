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

    import LoadingSpinner from "./LoadingSpinner.svelte";

    /**
     * Blocks the content underneath while `active`.
     * - `cover` hides the content at once and shows the spinner, e.g. while a diagram is opened.
     * - `light` keeps the content visible and only blocks input. Work that takes longer than
     *   `delayMs` dims the content and shows the spinner, which then stays at least `minVisibleMs`,
     *   so short work shows nothing and longer work never makes the spinner flash.
     *
     * @type {{
     *     active: boolean,
     *     mode?: "cover" | "light",
     *     delayMs?: number,
     *     minVisibleMs?: number,
     *     ariaLabel?: string,
     * }}
     */
    let {
        active,
        mode = "cover",
        delayMs = 400,
        minVisibleMs = 500,
        ariaLabel = "Loading",
    } = $props();

    let spinnerVisible = $state(false);
    let shownAt = 0;

    let blocking = $derived(active || spinnerVisible);

    $effect(() => {
        if (mode === "cover") {
            spinnerVisible = active;
            return;
        }
        return active ? showAfterDelay() : hideAfterMinimum();
    });

    function showAfterDelay() {
        if (untrack(() => spinnerVisible)) {
            return;
        }
        const timer = setTimeout(() => {
            spinnerVisible = true;
            shownAt = Date.now();
        }, delayMs);
        return () => clearTimeout(timer);
    }

    function hideAfterMinimum() {
        if (!untrack(() => spinnerVisible)) {
            return;
        }
        const timer = setTimeout(
            () => {
                spinnerVisible = false;
            },
            Math.max(0, shownAt + minVisibleMs - Date.now()),
        );
        return () => clearTimeout(timer);
    }
</script>

{#if blocking}
    <div
        class="absolute inset-0 z-10 flex w-full items-center justify-center {mode ===
        'cover'
            ? 'bg-window-background'
            : 'cursor-progress'}"
        class:light-overlay--visible={mode === "light" && spinnerVisible}
        data-testid="loading-overlay"
        data-mode={mode}
    >
        {#if spinnerVisible}
            <LoadingSpinner {ariaLabel} />
        {/if}
    </div>
{/if}

<style>
    .light-overlay--visible {
        background-color: rgb(0 0 0 / 0.12);
        transition: background-color 150ms ease-in;
    }
</style>
