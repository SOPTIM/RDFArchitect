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
    import { faXmark } from "@fortawesome/free-solid-svg-icons";
    import { Fa } from "svelte-fa";

    import Badge from "$lib/components/Badge.svelte";
    import FaIconButton from "$lib/components/FaIconButton.svelte";
    import DialogBase from "$lib/dialog/DialogBase.svelte";

    let {
        showDialog = $bindable(),
        readonly,
        title,
        titleIcon,
        titleIconStyle,
        titleBadge,
        secondaryLabel,
        secondaryVariant = "contrast",
        disableSecondary,
        onSecondary = () => {},
        secondaryIcon,
        primaryLabel = "Submit",
        primaryIcon,
        primaryVariant,
        disablePrimary,
        closeOnPrimary = true,
        // Whether Enter triggers the primary action while no button has the focus. Without it,
        // Enter only activates the focused button.
        confirmOnEnter = true,
        onPrimary,
        onOpen = () => {},
        onClose = () => {},
        children,
        ...restProps
    } = $props();

    let secondaryButtonExists = $derived(secondaryLabel || secondaryIcon);
    let primaryButtonExists = $derived(primaryLabel || primaryIcon);
    let boundToDialog = $derived(showDialog !== undefined);

    function closeDialog() {
        if (boundToDialog) {
            showDialog = false;
        }
    }

    function closeUnlessRefused() {
        const onCloseResult = onClose();
        if (onCloseResult || onCloseResult === undefined) closeDialog();
    }

    /** Runs the primary action on Enter, or closes a read-only dialog. */
    function handleConfirmShortcut(event) {
        if (!showDialog || !confirmOnEnter) {
            return;
        }

        if (
            event.defaultPrevented ||
            event.key !== "Enter" ||
            event.repeat ||
            event.isComposing
        ) {
            return;
        }

        if (event.metaKey || event.ctrlKey || event.altKey) {
            return;
        }

        if (!primaryButtonExists || readonly) {
            if (readonly && event.target === event.currentTarget) {
                event.preventDefault();
                closeUnlessRefused();
            }
            return;
        }

        const target = event.target;
        if (
            target instanceof HTMLTextAreaElement ||
            target instanceof HTMLAnchorElement ||
            (target instanceof HTMLElement &&
                (target.isContentEditable ||
                    target.closest("button, [data-enter-skip]")))
        ) {
            return;
        }

        event.preventDefault();
        event.stopPropagation();

        if (disablePrimary) {
            return;
        }

        if (onPrimary instanceof Function) {
            onPrimary();
        }
        if (closeOnPrimary) {
            closeDialog();
        }
    }
</script>

<DialogBase
    bind:showDialog
    {onOpen}
    {onClose}
    {...restProps}
    onkeydown={handleConfirmShortcut}
>
    <div class="flex min-h-0 flex-1 flex-col">
        <div class="flex min-h-0 w-full flex-1 flex-col">
            <div class="mb-1 ml-2 flex shrink-0 items-start justify-between">
                <div class="flex min-w-0 items-center space-x-2">
                    <p
                        class="text-default-text mr-2 flex min-w-0 items-center gap-2 text-lg break-all"
                    >
                        {#if titleIcon}
                            <Fa
                                class="{titleIconStyle} mr-2 inline"
                                icon={titleIcon}
                            />
                        {/if}
                        {#if title}
                            {title}
                        {/if}
                        {#if titleBadge}
                            <Badge
                                text={titleBadge.text}
                                variant={titleBadge.variant}
                            />
                        {/if}
                    </p>
                </div>
                <div class="size-8">
                    <FaIconButton
                        variant="contrast"
                        callOnClick={closeUnlessRefused}
                        icon={faXmark}
                    />
                </div>
            </div>
            <div class="min-h-0 flex-1">
                {@render children?.()}
            </div>
            {#if !readonly && (secondaryButtonExists || primaryButtonExists)}
                <div class="mx-2 my-1 mt-4 flex shrink-0 justify-end space-x-2">
                    {#if secondaryButtonExists}
                        <div>
                            <FaIconButton
                                callOnClick={() => {
                                    if (!readonly) onSecondary();
                                }}
                                variant={secondaryVariant}
                                disabled={disableSecondary}
                                text={secondaryLabel}
                                icon={secondaryIcon}
                            />
                        </div>
                    {/if}
                    {#if primaryButtonExists}
                        <div>
                            <FaIconButton
                                callOnClick={() => {
                                    if (
                                        !readonly &&
                                        onPrimary instanceof Function
                                    )
                                        onPrimary();
                                    if (closeOnPrimary) closeDialog();
                                }}
                                variant={primaryVariant}
                                disabled={disablePrimary}
                                text={primaryLabel}
                                icon={primaryIcon}
                            />
                        </div>
                    {/if}
                </div>
            {/if}
        </div>
    </div>
</DialogBase>
