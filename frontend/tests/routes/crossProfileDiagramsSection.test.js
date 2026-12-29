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

import { mount, tick, unmount } from "svelte";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import {
    forceReloadTrigger,
    multiSelectState,
} from "$lib/sharedState.svelte.js";
import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";

import CrossProfileDiagramsSection from "../../src/routes/mainpage/packageNavigation/CrossProfileDiagramsSection.svelte";

let mounted = null;
let target = null;

async function settle() {
    await tick();
    await new Promise(resolve => setTimeout(resolve));
    await tick();
}

async function render() {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(CrossProfileDiagramsSection, {
        target,
        props: {
            workspaceNavEntry: { id: "cgmes", label: "cgmes" },
            crossProfileID: "merged",
        },
    });
    await settle();
}

async function toggle() {
    target
        .querySelector(".nav-entry__chevron")
        .dispatchEvent(new MouseEvent("click", { bubbles: true }));
    await settle();
}

async function destroy() {
    await unmount(mounted);
    mounted = null;
    await settle();
}

function entryLabels() {
    return [...target.querySelectorAll(".nav-entry__label")].map(label =>
        label.textContent.trim(),
    );
}

function clickEntry(label, modifiers) {
    [...target.querySelectorAll(".nav-entry")]
        .find(entry => entry.textContent.trim() === label)
        .dispatchEvent(
            new MouseEvent("click", { bubbles: true, detail: 1, ...modifiers }),
        );
}

function classNamed(label) {
    return { uuid: label, label };
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/stores/crossProfileStore.ts", () => ({
    crossProfileStore: { getDiagram: vi.fn() },
}));

describe("CrossProfileDiagramsSection", () => {
    beforeEach(() => {
        vi.mocked(crossProfileStore.getDiagram)
            .mockReset()
            .mockResolvedValue({ classes: [classNamed("Terminal")] });
    });

    afterEach(async () => {
        if (mounted) await destroy();
        target?.remove();
        target = null;
        multiSelectState.clear();
    });

    test("expand_workspaceWithClasses_listsThemBelowTheMergedView", async () => {
        await render();
        await toggle();

        expect(entryLabels()).toEqual(["Merged View", "Terminal"]);

        vi.mocked(crossProfileStore.getDiagram).mockResolvedValue({
            classes: [classNamed("Substation")],
        });
        forceReloadTrigger.trigger();
        await settle();

        expect(entryLabels()).toEqual(["Merged View", "Substation"]);
    });

    test("expand_unsortedClasses_listsThemByLabel", async () => {
        vi.mocked(crossProfileStore.getDiagram).mockResolvedValue({
            classes: ["Equipment", "ActivePower", "Terminal"].map(classNamed),
        });
        await render();
        await toggle();

        expect(entryLabels()).toEqual([
            "Merged View",
            "ActivePower",
            "Equipment",
            "Terminal",
        ]);
    });

    test("shiftClick_afterCtrlClick_selectsTheListedRange", async () => {
        vi.mocked(crossProfileStore.getDiagram).mockResolvedValue({
            classes: ["Equipment", "ActivePower", "Terminal", "Switch"].map(
                classNamed,
            ),
        });
        await render();
        await toggle();

        clickEntry("ActivePower", { ctrlKey: true });
        clickEntry("Switch", { shiftKey: true });

        expect(multiSelectState.getSelected().map(e => e.classLabel)).toEqual([
            "ActivePower",
            "Equipment",
            "Switch",
        ]);
    });

    test("reload_listCollapsed_requestsNothingUntilExpanded", async () => {
        await render();
        forceReloadTrigger.trigger();
        await settle();

        expect(crossProfileStore.getDiagram).not.toHaveBeenCalled();

        await toggle();
        await toggle();
        forceReloadTrigger.trigger();
        await settle();

        expect(crossProfileStore.getDiagram).toHaveBeenCalledTimes(1);
    });

    test("reload_earlierLoadAnswersLast_keepsTheNewerClasses", async () => {
        let answerEarlierLoad;
        vi.mocked(crossProfileStore.getDiagram).mockReturnValueOnce(
            new Promise(resolve => (answerEarlierLoad = resolve)),
        );
        await render();
        await toggle();
        forceReloadTrigger.trigger();
        await settle();

        answerEarlierLoad({ classes: [classNamed("Deleted")] });
        await settle();

        expect(entryLabels()).toEqual(["Merged View", "Terminal"]);
    });

    test("unmount_workspaceRenamedOrDeleted_requestsNothing", async () => {
        await render();
        await toggle();
        vi.mocked(crossProfileStore.getDiagram).mockClear();

        await destroy();

        expect(crossProfileStore.getDiagram).not.toHaveBeenCalled();
    });
});
