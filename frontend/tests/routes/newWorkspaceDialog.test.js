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
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import NewWorkspaceDialog, {
    Tab,
} from "../../src/routes/NewWorkspaceDialog.svelte";

let mounted = null;
let target = null;

function isOpen() {
    return document.querySelector("[role='dialog']") !== null;
}

function button(label) {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === label,
    );
}

/** Clicks like a browser does, which counts the clicks of a double click in `detail`. */
async function click(element, detail) {
    element.dispatchEvent(new MouseEvent("click", { bubbles: true, detail }));
    await settle();
}

/** bits-ui reports a click outside after a short delay. */
async function settle() {
    await new Promise(resolve => setTimeout(resolve, 50));
    flushSync();
}

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: { getWorkspaces: vi.fn().mockResolvedValue([]) },
}));

beforeEach(async () => {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(NewWorkspaceDialog, {
        target,
        props: { showDialog: true, initialTab: Tab.GIT },
    });
    await settle();
});

afterEach(async () => {
    await unmount(mounted);
    target.remove();
});

test("clickOutside_openDialog_staysOpen", async () => {
    // jsdom has no layout, so every position except 0,0 is outside the dialog.
    target.dispatchEvent(
        new PointerEvent("pointerdown", {
            bubbles: true,
            cancelable: true,
            clientX: 1,
        }),
    );
    await settle();

    expect(isOpen()).toBe(true);
});

test("clickButton_secondClickOfDoubleClick_isIgnored", async () => {
    await click(button("Empty Workspace"), 2);
    expect(button("Cancel")).toBeDefined();

    await click(button("Cancel"), 2);
    expect(isOpen()).toBe(true);

    await click(button("Cancel"), 1);
    expect(isOpen()).toBe(false);
});
