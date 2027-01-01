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

import ComboBoxEditControl from "$lib/components/ComboBoxEditControl.svelte";

let mounted = null;
let dialog = null;
let scroller = null;
let inputRect = null;

function openList() {
    scroller
        .querySelector("input")
        .dispatchEvent(new FocusEvent("focusin", { bubbles: true }));
    flushSync();
}

function scrollInputTo(top) {
    inputRect = { ...inputRect, top, bottom: top + 30 };
    scroller.dispatchEvent(new Event("scroll"));
    flushSync();
}

function list() {
    return document.querySelector('[role="listbox"]');
}

beforeEach(() => {
    // Mirrors an open dialog: the body has no height and hides its overflow, the dialog hides its
    // overflow and contains the scrolling table.
    document.body.style.overflow = "hidden";
    dialog = document.createElement("div");
    dialog.style.overflow = "hidden";
    scroller = document.createElement("div");
    scroller.style.overflowY = "auto";
    dialog.appendChild(scroller);
    document.body.appendChild(dialog);
    inputRect = { left: 0, top: 10, bottom: 40, height: 30, width: 200 };
    vi.spyOn(Element.prototype, "getBoundingClientRect").mockImplementation(
        function () {
            if (this === document.body) {
                return { left: 0, top: 0, bottom: 0, width: 0 };
            }
            if (this === dialog) {
                return { left: 0, top: 0, bottom: 30, width: 300 };
            }
            return this === scroller
                ? { left: 0, top: 0, bottom: 100, width: 300 }
                : inputRect;
        },
    );
    mounted = mount(ComboBoxEditControl, {
        target: scroller,
        props: { value: "", optionValues: ["http://example.org/a#"] },
    });
});

afterEach(() => {
    unmount(mounted);
    dialog.remove();
    document.body.style.overflow = "";
    vi.restoreAllMocks();
});

test("focus_insideDialogWithHiddenOverflow_showsList", () => {
    openList();

    expect(list()).not.toBeNull();
});

test("focus_littleSpaceBelow_opensAboveWithinTheViewport", () => {
    inputRect = { ...inputRect, top: 60, bottom: 90 };
    vi.stubGlobal("innerHeight", 100);
    try {
        openList();
        expect(list().style.bottom).toBe("44px");
        expect(list().style.getPropertyValue("--available-height")).toBe(
            "52px",
        );
    } finally {
        vi.unstubAllGlobals();
    }
});

test("scroll_inputBelowScrollContainer_hidesList", () => {
    openList();
    expect(list()).not.toBeNull();

    scrollInputTo(120);

    expect(list()).toBeNull();
});

test("scroll_inputReturnsIntoScrollContainer_showsListAgain", () => {
    openList();
    scrollInputTo(120);

    scrollInputTo(20);

    expect(list()).not.toBeNull();
    expect(list().style.clipPath).toBe("");
});

test("scroll_inputAboveScrollContainer_clipsListAtTopEdge", () => {
    openList();

    scrollInputTo(-60);

    expect(list()).not.toBeNull();
    expect(list().style.clipPath).toMatch(/^inset\(26px /);
});

test("click_validSelection_selectsTheTextForReplacing", async () => {
    unmount(mounted);
    mounted = mount(ComboBoxEditControl, {
        target: scroller,
        props: {
            value: "main",
            optionValues: ["main", "release"],
            showAllForSelection: true,
        },
    });
    const input = scroller.querySelector("input");
    input.setSelectionRange(4, 4);

    input.click();
    flushSync();

    expect(list().querySelectorAll('[role="option"]')).toHaveLength(2);
    await vi.waitFor(() =>
        expect([input.selectionStart, input.selectionEnd]).toEqual([0, 4]),
    );
});

test("open_moreMatchesThanVisible_showsTheFirstOnesAndAHint", () => {
    unmount(mounted);
    mounted = mount(ComboBoxEditControl, {
        target: scroller,
        props: {
            value: "",
            optionValues: ["release/1", "release/2", "release/3"],
            maxVisibleOptions: 2,
        },
    });

    openList();

    const options = [...list().querySelectorAll('[role="option"]')];
    expect(options.map(option => option.title)).toEqual([
        "release/1",
        "release/2",
    ]);
    expect(list().textContent).toContain("2 of 3 shown");
});
