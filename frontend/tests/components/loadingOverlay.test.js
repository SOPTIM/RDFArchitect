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

import LoadingOverlayHost from "./LoadingOverlayHost.svelte";

let mounted = null;
let target = null;

function render({ active, mode }) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(LoadingOverlayHost, {
        target,
        props: { initiallyActive: active, mode },
    });
    flushSync();
}

function setActive(value) {
    mounted.setActive(value);
    flushSync();
}

function overlay() {
    return target.querySelector('[data-testid="loading-overlay"]');
}

function spinner() {
    return target.querySelector('[aria-label="Loading"]');
}

function advance(ms) {
    vi.advanceTimersByTime(ms);
    flushSync();
}

beforeEach(() => {
    vi.useFakeTimers();
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.useRealTimers();
});

describe("LoadingOverlay", () => {
    test("cover_active_showsTheSpinnerAtOnce", () => {
        render({ active: true, mode: "cover" });

        expect(overlay()).not.toBeNull();
        expect(spinner()).not.toBeNull();
    });

    test("light_shortWork_blocksInputWithoutShowingTheSpinner", () => {
        render({ active: true, mode: "light" });
        expect(overlay()).not.toBeNull();

        advance(300);
        setActive(false);

        expect(spinner()).toBeNull();
        expect(overlay()).toBeNull();
    });

    test("light_workLongerThanTheDelay_showsTheSpinner", () => {
        render({ active: true, mode: "light" });

        advance(399);
        expect(spinner()).toBeNull();
        advance(1);

        expect(spinner()).not.toBeNull();
    });

    test("light_workEndingRightAfterTheDelay_keepsTheSpinnerForTheMinimumTime", () => {
        render({ active: true, mode: "light" });
        advance(450);

        setActive(false);
        advance(400);
        expect(spinner()).not.toBeNull();
        advance(50);

        expect(spinner()).toBeNull();
        expect(overlay()).toBeNull();
    });
});
