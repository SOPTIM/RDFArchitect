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

import { flushSync, mount, unmount } from "svelte";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import DiscardCancelConfirmDialog from "$lib/dialog/DiscardCancelConfirmDialog.svelte";

const answers = { onCancel: vi.fn(), onDiscard: vi.fn(), onSave: vi.fn() };

let mounted = null;
let target = null;

function question() {
    return document.querySelector("[role='alertdialog']");
}

function button(label) {
    return [...question().querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === label,
    );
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

beforeEach(() => {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(DiscardCancelConfirmDialog, {
        target,
        props: { showDialog: true, ...answers },
    });
    flushSync();
});

afterEach(() => {
    unmount(mounted);
    target.remove();
    vi.clearAllMocks();
});

describe("Enter in the question about unsaved changes", () => {
    test.each(["Cancel", "Discard", "Save"])(
        "handleKeyDown_focusOn%s_leavesEnterToTheButton",
        label => {
            const enter = pressEnter(button(label));

            expect(enter.defaultPrevented).toBe(false);
            expect(answers.onSave).not.toHaveBeenCalled();
        },
    );

    test("handleKeyDown_noButtonFocused_saves", () => {
        pressEnter(question());

        expect(answers.onSave).toHaveBeenCalledOnce();
    });
});
