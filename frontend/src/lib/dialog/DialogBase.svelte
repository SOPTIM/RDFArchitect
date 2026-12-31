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
    import { Dialog as BitsUiDialog } from "bits-ui";
    import { onDestroy } from "svelte";
    import { untrack } from "svelte";

    import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";

    let {
        showDialog = $bindable(),
        onOpen = () => {},
        onClose = () => {},
        size = "w-2/5 max-w-2/5",
        closeOnInteractOutside = true,
        onkeydown,
        onclickcapture,
        children,
    } = $props();

    let dialog = $state.raw(null);
    let dialogWasOpen = false;
    let lastFocused = null;

    $effect(() => {
        if (showDialog) {
            if (!dialogWasOpen) {
                eventStack.addEvent(closeDialog);
                untrack(onOpen);
                dialogWasOpen = true;
            }
        } else if (dialogWasOpen) {
            eventStack.removeEvent(closeDialog);
            dialogWasOpen = false;
        }
    });

    onDestroy(() => {
        eventStack.removeEvent(closeDialog);
    });

    // Keep an explicitly focused field. Otherwise Enter should confirm instead of clicking the X.
    function focusDialog() {
        if (!dialog.contains(document.activeElement))
            dialog.focus({ preventScroll: true });
    }

    /**
     * Moves the focus to the dialog when the focused element is removed. The focus trap of bits-ui
     * would move it to the X, where the next Enter closes the dialog. An attachment runs before the
     * trap is set up, so this observer is notified first.
     */
    function keepFocusOnRemoval(node) {
        const observer = new MutationObserver(() => {
            if (
                lastFocused &&
                !node.contains(lastFocused) &&
                document.activeElement === document.body
            ) {
                node.focus({ preventScroll: true });
            }
        });
        observer.observe(node, { childList: true, subtree: true });
        return () => {
            observer.disconnect();
            lastFocused = null;
        };
    }

    function closeDialog() {
        const onCloseReturn = onClose();
        if (onCloseReturn === undefined) {
            showDialog = false;
        } else {
            showDialog = !onCloseReturn;
        }
        return !showDialog;
    }

    function handleEscapeKeydown(event) {
        event.preventDefault();
        closeDialog();
    }

    /**
     * Closes on an interaction that is genuinely outside. A layer lying over the dialog — the list
     * of a combo box, or another dialog — is not: without this the dialog underneath would close
     * on the first click into the one above it and take it down with it.
     */
    function handleInteractOutside(event) {
        event.preventDefault();
        if (
            !closeOnInteractOutside ||
            event.target?.closest?.("[data-dialog-layer]")
        ) {
            return;
        }
        closeDialog();
    }
</script>

<BitsUiDialog.Root bind:open={showDialog}>
    <BitsUiDialog.Portal>
        <BitsUiDialog.Overlay class="bg-dialog-backlight fixed inset-0 z-40" />
        <BitsUiDialog.Content
            bind:ref={dialog}
            onOpenAutoFocus={focusDialog}
            data-dialog-layer
            class="border-border bg-window-background fixed top-1/2 left-1/2 z-40 flex -translate-x-1/2 -translate-y-1/2 flex-col overflow-hidden rounded border border-solid p-2 shadow outline-none {size}"
            {onkeydown}
            {onclickcapture}
            onfocusin={event => (lastFocused = event.target)}
            {@attach keepFocusOnRemoval}
            onEscapeKeydown={handleEscapeKeydown}
            onInteractOutside={handleInteractOutside}
        >
            {@render children?.()}
        </BitsUiDialog.Content>
    </BitsUiDialog.Portal>
</BitsUiDialog.Root>
