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
import { afterEach, expect, test, vi } from "vitest";

import ModifyDataDialog from "$lib/dialog/ModifyDataDialog.svelte";

import { beforeNavigate } from "$app/navigation";

let mounted;

vi.mock("$app/navigation", () => ({ beforeNavigate: vi.fn() }));

afterEach(() => {
    unmount(mounted);
    vi.clearAllMocks();
});

test.each([
    {
        name: "openAnotherPage_unsavedChanges_staysAndAsks",
        hasChanges: true,
        path: "/changelog",
        asks: true,
    },
    {
        name: "openAnotherPage_noChanges_leaves",
        hasChanges: false,
        path: "/changelog",
        asks: false,
    },
    {
        name: "openLinkWithinThePage_unsavedChanges_doesNotAsk",
        hasChanges: true,
        path: "/mainpage?class=c1",
        asks: false,
    },
])("$name", ({ hasChanges, path, asks }) => {
    mounted = mount(ModifyDataDialog, {
        target: document.body,
        props: { showDialog: true, hasChanges, title: "Edit" },
    });
    flushSync();
    const cancel = vi.fn();

    vi.mocked(beforeNavigate).mock.calls[0][0]({
        from: { url: new URL("/mainpage", "http://localhost") },
        to: { url: new URL(path, "http://localhost") },
        cancel,
    });
    flushSync();

    expect(cancel).toHaveBeenCalledTimes(asks ? 1 : 0);
    expect(!!document.querySelector("[role=alertdialog]")).toBe(asks);
    expect(document.querySelector("[role=dialog]")).not.toBeNull();
});
