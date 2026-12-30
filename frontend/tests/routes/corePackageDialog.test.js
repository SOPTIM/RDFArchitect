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

import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import CorePackageDialog from "../../src/routes/mainpage/packageNavigation/CorePackageDialog.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";

const CIM = "http://iec.ch/TC57/CIM100#";
const EU = "http://iec.ch/TC57/CIM100-European#";
const SUPER_CLASS_IRIS = [
    CIM + "IdentifiedObject",
    CIM + "PowerSystemResource",
];

let mounted = null;
let target = null;

async function open(onPick, { corePackageIris = [], packageIris = [] } = {}) {
    workspaceStore.getSelectableNamespaces.mockResolvedValue([
        { prefix: "cim", uri: CIM },
        { prefix: "eu", uri: EU },
    ]);
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(CorePackageDialog, {
        target,
        props: {
            showDialog: true,
            workspaceName: "cgmes",
            targetLabel: "Equipment",
            superClassIris: SUPER_CLASS_IRIS,
            corePackageIris,
            packageIris,
            onPick,
        },
    });
    await vi.waitFor(() =>
        expect(document.body.textContent).toContain("IdentifiedObject"),
    );
}

function button(label) {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === label,
    );
}

function labelInput() {
    return document.querySelector('input[id$="-label"]');
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: { getSelectableNamespaces: vi.fn() },
}));

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

describe("CorePackageDialog", () => {
    test("pickCorePackage_defaults_usesCorePackageInSuggestedNamespace", async () => {
        const onPick = vi.fn();
        await open(onPick);

        expect(labelInput().value).toBe("Core");
        button("Extend Class").click();

        expect(onPick).toHaveBeenCalledWith({
            superClassPackage: CIM + "Package_Core",
        });
    });

    test("pickCorePackage_otherNamespaceAndLabel_usesThatPackage", async () => {
        const onPick = vi.fn();
        await open(onPick);

        const namespaceField = comboBoxDriver(
            () =>
                document.querySelector('input[id$="-namespace"]').parentElement,
        );
        namespaceField.type("eu");
        namespaceField.blur();
        labelInput().value = "Base";
        labelInput().dispatchEvent(new Event("input", { bubbles: true }));
        await vi.waitFor(() =>
            expect(document.body.textContent).toContain("eu:Base"),
        );
        button("Extend Class").click();

        expect(onPick).toHaveBeenCalledWith({
            superClassPackage: EU + "Package_Base",
        });
    });

    test("showCorePackage_packageExistsInTarget_marksItExisting", async () => {
        await open(vi.fn(), { packageIris: [CIM + "Package_Core"] });

        await vi.waitFor(() =>
            expect(document.body.textContent).toContain("Existing"),
        );
    });

    test("pickCorePackage_defaultPackage_placesSuperClassesWithoutPackage", async () => {
        const onPick = vi.fn();
        await open(onPick);

        const radios = document.querySelectorAll('input[type="radio"]');
        radios[radios.length - 1].click();
        button("Extend Class").click();

        expect(onPick).toHaveBeenCalledWith({ superClassPackage: null });
    });

    test("pickCorePackage_oneCorePackageExists_preselectsIt", async () => {
        const onPick = vi.fn();
        const cores = [EU + "Package_Core"];
        await open(onPick, { corePackageIris: cores, packageIris: cores });

        button("Extend Class").click();

        expect(onPick).toHaveBeenCalledWith({
            superClassPackage: EU + "Package_Core",
        });
    });

    test("pickCorePackage_severalCorePackagesExist_picksTheClickedOne", async () => {
        const onPick = vi.fn();
        const cores = [CIM + "Package_Core", EU + "Package_Core"];
        await open(onPick, { corePackageIris: cores, packageIris: cores });

        const euCore = [...document.querySelectorAll("button")].find(
            candidate => candidate.textContent.trim() === "eu:Core",
        );
        euCore.click();
        await vi.waitFor(() =>
            expect(
                document.querySelector('input[id$="-namespace"]').value,
            ).toBe("eu"),
        );
        button("Extend Class").click();

        expect(onPick).toHaveBeenCalledWith({
            superClassPackage: EU + "Package_Core",
        });
    });
});
