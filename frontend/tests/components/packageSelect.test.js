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

import PackageSelect from "$lib/components/PackageSelect.svelte";

import { comboBoxDriver } from "./comboBoxDriver.js";

const CIM = { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" };
const PACKAGES = [
    { uuid: "uuid-wires", prefix: CIM.uri, label: "Package_Wires" },
    { uuid: null, prefix: null, label: "default" },
];
const { input, type, blur } = comboBoxDriver(() => target);

let mounted = null;
let target = null;
let callOnChange = null;

function render(value) {
    mounted = mount(PackageSelect, {
        target,
        props: {
            value,
            packages: PACKAGES,
            namespaces: [CIM],
            callOnChange,
        },
    });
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

test("focusout_typedPrefixedName_passesUuidAndShowsLabelWithoutPackagePrefix", () => {
    render(null);
    type("cim:Package_Wires");

    blur();

    expect(callOnChange).toHaveBeenLastCalledWith("uuid-wires");
    expect(input().value).toBe("Wires");
});

test("focusout_typedDefault_passesNullAndShowsPlaceholder", () => {
    render("uuid-wires");
    type("default");

    blur();

    expect(callOnChange).toHaveBeenLastCalledWith(null);
    expect(input().value).toBe("");
    expect(input().placeholder).toBe("default");
});
