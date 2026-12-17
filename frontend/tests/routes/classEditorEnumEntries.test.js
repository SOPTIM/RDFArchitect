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

import { ReactiveEnumEntry } from "$lib/models/reactive/models/reactive-enum-entry.svelte.js";
import { ReactiveObjectsArrayWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-objects-array-wrapper.svelte.js";

import EnumEntries from "../../src/routes/mainpage/classEditor/components/enum-entries/EnumEntries.svelte";

const classEditorContext = {
    readOnly: false,
    namespaces: [],
    reactiveClass: { namespace: { value: "http://example.org/#" } },
};

let mounted = null;
let target = null;

function render(labels) {
    const enumEntries = new ReactiveObjectsArrayWrapper(
        labels.map(label => ({ label })),
        ReactiveEnumEntry,
    );
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(EnumEntries, {
        target,
        context: new Map([["classEditor", classEditorContext]]),
        props: { enumEntries },
    });
    flushSync();
    return enumEntries;
}

function labelInputs() {
    return [...target.querySelectorAll("tbody input")];
}

function button(title) {
    return target.querySelector(`button[title="${title}"]`);
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

afterEach(() => {
    unmount(mounted);
    target.remove();
});

test("render_noEnumEntries_showsLegendWithoutToggle", () => {
    render([]);

    expect(target.textContent).toContain("Enum entries");
    expect(target.querySelector("fieldset button[type=button]")).toBeNull();
    expect(target.querySelector("table")).toBeNull();
});

test("remove_savedEnumEntry_keepsItStruckThroughUntilSaved", () => {
    const enumEntries = render(["Red", "Green"]);

    button("Remove enum entry").click();
    flushSync();

    expect(labelInputs().map(input => input.value)).toEqual(["Red", "Green"]);
    expect(labelInputs()[0].readOnly).toBe(true);
    expect(button("Restore enum entry")).not.toBeNull();
    expect(button("Edit enum entry").disabled).toBe(true);
    expect(enumEntries.getPlainObject().map(entry => entry.label)).toEqual([
        "Green",
    ]);
});

test("restore_removedEnumEntry_makesItEditableAgain", () => {
    const enumEntries = render(["Red"]);
    button("Remove enum entry").click();
    flushSync();

    button("Restore enum entry").click();
    flushSync();

    expect(labelInputs()[0].readOnly).toBe(false);
    expect(enumEntries.isModified).toBe(false);
});

test("render_noEnumEntries_marksSectionAsEmpty", () => {
    render([]);

    expect(target.querySelector('[title="No entries"]')).not.toBeNull();
});
