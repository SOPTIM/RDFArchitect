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

import ResourceSelect from "$lib/components/ResourceSelect.svelte";

import { comboBoxDriver } from "./comboBoxDriver.js";

const CIM = { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" };
const EU = { prefix: "eu", uri: "http://iec.ch/TC57/CIM100-European#" };
const UNNAMED = { prefix: "", uri: "http://example.org/unnamed#" };
const CLASSES = [
    { uuid: "uuid-line", prefix: CIM.uri, label: "ACLineSegment" },
    { uuid: "uuid-terminal", prefix: CIM.uri, label: "Terminal" },
    { uuid: "uuid-eu-terminal", prefix: EU.uri, label: "Terminal" },
    { uuid: "uuid-thing", prefix: UNNAMED.uri, label: "Thing" },
];
const { input, type, blur, openList, options } = comboBoxDriver(() => target);

let mounted = null;
let target = null;
let callOnChange = null;

function render(value) {
    mounted = mount(ResourceSelect, {
        target,
        props: {
            value,
            resources: CLASSES,
            namespaces: [CIM, EU, UNNAMED],
            getValue: cls => cls.uuid,
            getIri: cls => cls.prefix + cls.label,
            callOnChange,
        },
    });
    flushSync();
}

function press(keys) {
    input().dispatchEvent(
        new KeyboardEvent("keydown", { ...keys, bubbles: true }),
    );
    flushSync();
}

beforeEach(() => {
    target = document.createElement("div");
    document.body.appendChild(target);
    callOnChange = vi.fn();
});

afterEach(() => {
    unmount(mounted);
    target.remove();
});

test("render_knownValue_showsLabelAndPrefixedNameAsTooltip", () => {
    render("uuid-eu-terminal");

    expect(input().value).toBe("Terminal");
    expect(input().title).toBe("eu:Terminal");
});

test.each([
    ["focusout", blur],
    ["enter", () => press({ key: "Enter" })],
    ["ctrlS", () => press({ key: "s", code: "KeyS", ctrlKey: true })],
])("%s_typedPrefixedName_passesValueOfResourceAndShowsLabel", (_, commit) => {
    render(null);
    type("eu:Terminal");

    commit();

    expect(callOnChange).toHaveBeenLastCalledWith("uuid-eu-terminal");
    expect(input().value).toBe("Terminal");
});

test("ctrlAltS_unfinishedText_keepsText", () => {
    render(null);
    type("eu:Term");

    press({ key: "ś", code: "KeyS", ctrlKey: true, altKey: true });

    expect(callOnChange).not.toHaveBeenCalled();
    expect(input().value).toBe("eu:Term");
});

test("focusout_emptyText_passesNull", () => {
    render("uuid-line");
    type("");

    blur();

    expect(callOnChange).toHaveBeenLastCalledWith(null);
});

test("focusout_afterPickingResourceWithSharedLabel_keepsPickedResource", () => {
    render(null);
    openList();
    options()[2].click();
    flushSync();

    blur();

    expect(callOnChange).toHaveBeenCalledTimes(1);
    expect(callOnChange).toHaveBeenLastCalledWith("uuid-eu-terminal");
    expect(input().value).toBe("Terminal");
});

test("open_unsortedResources_listsThemByLabelThenListText", () => {
    mounted = mount(ResourceSelect, {
        target,
        props: {
            value: null,
            resources: [
                { uuid: "3", prefix: EU.uri, label: "terminal" },
                { uuid: "2", prefix: CIM.uri, label: "Terminal" },
                { uuid: "1", prefix: EU.uri, label: "Boundary" },
            ],
            namespaces: [CIM, EU],
            getValue: cls => cls.uuid,
            getIri: cls => cls.prefix + cls.label,
            callOnChange,
        },
    });
    flushSync();

    openList();

    expect(
        options().map(option => option.textContent.replace(/\s+/g, "")),
    ).toEqual(["eu:Boundary", "cim:Terminal", "eu:terminal"]);
});
