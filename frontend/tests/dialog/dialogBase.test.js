/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

import { createRawSnippet, flushSync, mount, unmount } from "svelte";
import { afterEach, describe, expect, test, vi } from "vitest";

import ActionDialog from "$lib/dialog/ActionDialog.svelte";

import NestedDialogs from "./NestedDialogs.svelte";

let mounted = null;
let target = null;

function dialogs() {
    return [...document.querySelectorAll("[role='dialog']")];
}

function render(component = NestedDialogs, props = {}) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(component, { target, props });
    flushSync();
    return mounted;
}

function pressEnter(element) {
    const enter = new KeyboardEvent("keydown", {
        key: "Enter",
        bubbles: true,
        cancelable: true,
    });
    element.dispatchEvent(enter);
    return enter;
}

function nextFrame() {
    return new Promise(resolve => requestAnimationFrame(resolve));
}

afterEach(() => {
    vi.restoreAllMocks();
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
});

describe("DialogBase", () => {
    test("marks its content as a layer of its own", () => {
        // What keeps the dialog underneath from taking an interaction with the one above it for
        // one that happened outside, closing itself and the other with it.
        render();

        expect(dialogs()[0].hasAttribute("data-dialog-layer")).toBe(true);
    });

    test("opens one within another without closing the one it opened from", () => {
        const host = render();

        host.openInner();
        flushSync();

        expect(dialogs()).toHaveLength(2);
        expect(host.isOuterOpen()).toBe(true);
        for (const dialog of dialogs()) {
            expect(dialog.closest("[data-dialog-layer]")).not.toBeNull();
        }
    });
});

test("enter_newConfirmationDialog_runsPrimaryAction", async () => {
    let confirmed = false;
    render(ActionDialog, {
        showDialog: true,
        onPrimary: () => (confirmed = true),
    });
    await nextFrame();
    expect(document.activeElement).toBe(dialogs()[0]);
    pressEnter(document.activeElement);
    expect(confirmed).toBe(true);
});

test("enter_focusedCloseButton_leavesActivationToTheButton", () => {
    render(ActionDialog, { showDialog: true, onPrimary: () => {} });
    const close = dialogs()[0].querySelector("button");
    expect(pressEnter(close).defaultPrevented).toBe(false);
});

test("enter_focusedFieldRemoved_doesNotReachTheCloseButton", async () => {
    // jsdom has no layout. Without a size, the focus trap takes the X for hidden and skips it.
    vi.spyOn(Element.prototype, "getClientRects").mockReturnValue([{}]);
    const onPrimary = vi.fn();
    render(ActionDialog, {
        showDialog: true,
        closeOnPrimary: false,
        onPrimary,
        children: createRawSnippet(() => ({
            render: () => "<div><input /></div>",
        })),
    });
    const input = dialogs()[0].querySelector("input");
    input.focus();
    await nextFrame();

    input.replaceWith(document.createElement("p"));
    await nextFrame();

    expect(document.activeElement).toBe(dialogs()[0]);
    pressEnter(document.activeElement);
    expect(onPrimary).toHaveBeenCalledOnce();
});

test("enter_editableDialogWithoutPrimaryButton_staysOpen", async () => {
    const onClose = vi.fn();
    render(ActionDialog, { showDialog: true, primaryLabel: null, onClose });
    await nextFrame();

    pressEnter(document.activeElement);
    flushSync();

    expect(onClose).not.toHaveBeenCalled();
    expect(dialogs()).toHaveLength(1);
});

test("enter_readonlyDialog_closesIt", async () => {
    const onClose = vi.fn();
    render(ActionDialog, { showDialog: true, readonly: true, onClose });
    await nextFrame();

    pressEnter(document.activeElement);
    flushSync();

    expect(onClose).toHaveBeenCalledOnce();
    await vi.waitFor(() => expect(dialogs()).toHaveLength(0));
});
