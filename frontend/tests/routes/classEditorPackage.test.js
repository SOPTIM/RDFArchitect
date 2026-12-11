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

import { mount, unmount } from "svelte";
import { afterEach, describe, expect, test, vi } from "vitest";

import { editorState } from "$lib/sharedState.svelte.js";

import { comboBoxDriver } from "../components/comboBoxDriver.js";
import ClassEditorPackageHost from "./ClassEditorPackageHost.svelte";

const NAMESPACE = "http://iec.ch/TC57/CIM100#";

const comboBox = comboBoxDriver(() => target);

let mounted = null;
let target = null;

function optionValues() {
    comboBox.openList();
    return comboBox
        .options()
        .map(option => option.textContent.replace(/\s+/g, ""));
}

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
});

describe("class editor Package", () => {
    test("package_contextReloadedWithNewPackage_offersNewPackage", async () => {
        // given
        const data = {
            packages: [
                { uuid: "uuid-core", prefix: NAMESPACE, label: "Package_Core" },
            ],
        };
        const context = {
            get packages() {
                return data.packages;
            },
            readOnly: false,
            getPackageByUuid: uuid => data.packages.find(p => p.uuid === uuid),
            namespaces: [{ prefix: "cim", uri: NAMESPACE }],
        };
        target = document.createElement("div");
        document.body.appendChild(target);
        mounted = mount(ClassEditorPackageHost, {
            target,
            props: {
                context,
                pack: {
                    value: null,
                    isModified: false,
                    isValid: true,
                    violations: [],
                },
            },
        });
        expect(optionValues()).toEqual(["cim:Package_Core"]);

        // when
        data.packages = [
            ...data.packages,
            { uuid: "uuid-wires", prefix: NAMESPACE, label: "Package_Wires" },
        ];
        editorState.selectedContext.trigger();

        // then
        await vi.waitFor(() =>
            expect(optionValues()).toEqual([
                "cim:Package_Core",
                "cim:Package_Wires",
            ]),
        );
    });
});
