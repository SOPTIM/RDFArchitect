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

import { ReactiveValueWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-value-wrapper.svelte.js";
import {
    isInvalidPackage,
    isInvalidSuperClass,
} from "$lib/models/reactive/validity-rules/validityFunctions.js";

import Namespace from "../../src/routes/mainpage/classEditor/components/Namespace.svelte";
import Package from "../../src/routes/mainpage/classEditor/components/Package.svelte";
import SuperClass from "../../src/routes/mainpage/classEditor/components/SuperClass.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";

const CIM = { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" };
const EU = { prefix: "eu", uri: "http://iec.ch/TC57/CIM100-European#" };
const CLASSES = [
    {
        uuid: "6b1e0f3a-4a55-4f8e-9a3c-1d2e3f4a5b6c",
        iri: `${CIM.uri}ConductingEquipment`,
        prefix: CIM.uri,
        label: "ConductingEquipment",
    },
    {
        uuid: "7c2f1a4b-5b66-4a9f-8b4d-2e3f4a5b6c7d",
        iri: `${EU.uri}DemoZone`,
        prefix: EU.uri,
        label: "Bereich",
    },
];
const PACKAGES = [
    {
        uuid: "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f",
        prefix: CIM.uri,
        label: "Package_Core",
    },
];

const classEditorContext = {
    readOnly: false,
    classes: CLASSES,
    packages: PACKAGES,
    namespaces: [CIM, EU],
    reactiveClass: { uuid: { value: "class-uuid" } },
    getClassByUuid: uuid => CLASSES.find(cls => cls.uuid === uuid),
    getPackageByUuid: uuid => PACKAGES.find(pkg => pkg.uuid === uuid),
};
const { input, type, blur, openList, options } = comboBoxDriver(() => target);

let mounted = null;
let target = null;

function render(component, props, context = classEditorContext) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(component, {
        target,
        context: new Map([["classEditor", context]]),
        props,
    });
    flushSync();
}

function typeAndBlur(text) {
    type(text);
    blur();
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

afterEach(() => {
    unmount(mounted);
    target.remove();
});

test("superClass_typedUniqueLabel_storesUuidOfClass", () => {
    const superClass = new ReactiveValueWrapper(null, isInvalidSuperClass);
    render(SuperClass, { superClass });

    typeAndBlur("ConductingEquipment");

    expect(superClass.value).toBe(CLASSES[0].uuid);
    expect(superClass.isValid).toBe(true);
});

test("superClass_labelDiffersFromIri_listsNameOfIriWithLabel", () => {
    const superClass = new ReactiveValueWrapper(null, isInvalidSuperClass);
    render(SuperClass, { superClass });

    type("bereich");
    const listed = options().map(option =>
        option.textContent.trim().replace(/:\s+/, ":"),
    );
    options()[0].click();
    flushSync();

    expect(listed).toEqual(["eu:DemoZone (Bereich)"]);
    expect(superClass.value).toBe(CLASSES[1].uuid);
    expect(input().value).toBe("Bereich");
});

test("superClass_severalSuperClasses_namesTheOthers", () => {
    const superClass = new ReactiveValueWrapper(
        CLASSES[0].uuid,
        isInvalidSuperClass,
    );
    render(SuperClass, {
        superClass,
        furtherSuperClasses: [
            { prefix: CIM.uri, label: "Equipment" },
            { prefix: EU.uri, label: "Asset" },
        ],
    });

    expect(target.textContent).toContain(
        "Also derived from cim:Equipment, eu:Asset",
    );
});

test("package_openList_showsPrefixedNameWithColon", () => {
    const pack = new ReactiveValueWrapper(null, isInvalidPackage);
    render(Package, { pack });

    openList();

    expect(
        options().map(option => option.textContent.replace(/\s+/g, "")),
    ).toEqual(["cim:Package_Core"]);
});

test("namespace_retypedWhileEditing_movesOnlyPropertiesOfOldNamespace", () => {
    const inClassNamespace = { namespace: { value: CIM.uri } };
    const inOtherNamespace = { namespace: { value: EU.uri } };
    classEditorContext.reactiveClass = {
        uuid: { value: "class-uuid" },
        attributes: { values: [inClassNamespace, inOtherNamespace] },
        associations: { values: [] },
        enumEntries: { values: [] },
    };
    const namespace = new ReactiveValueWrapper(CIM.uri);
    render(Namespace, { namespace });

    for (const text of ["e", "eu", "e", "", "c", "ci", "cim", "cim:"]) {
        type(text);
    }
    blur();

    expect(namespace.value).toBe(CIM.uri);
    expect(input().value).toBe("cim");
    expect(inClassNamespace.namespace.value).toBe(CIM.uri);
    expect(inOtherNamespace.namespace.value).toBe(EU.uri);
});
