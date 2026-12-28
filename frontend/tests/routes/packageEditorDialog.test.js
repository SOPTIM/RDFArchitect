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
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";

import { createPackageAndSelect } from "$lib/actions/packageActions.js";
import { packageStore } from "$lib/stores/packageStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import PackageEditorDialog from "../../src/routes/mainpage/packageEditorDialog.svelte";

const NAMESPACE = "http://iec.ch/TC57/CIM100#";
const EXTERNAL_PACKAGE = {
    uuid: "0f5c8e1a-3b7d-4c2e-9a61-2d4b8f7e9c10",
    prefix: NAMESPACE,
    label: "Package_Wires",
    external: true,
};

let mounted = null;
let target = null;

async function open(
    readonly,
    pack = EXTERNAL_PACKAGE,
    title = 'Package "Wires"',
) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(PackageEditorDialog, {
        target,
        props: {
            showDialog: true,
            workspaceName: "cgmes",
            schemaName: "Equipment",
            pack,
            readonly,
        },
    });
    await vi.waitFor(() => expect(document.body.textContent).toContain(title));
}

function type(input, value) {
    input.value = value;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new FocusEvent("focusout", { bubbles: true }));
}

function button(label) {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === label,
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/actions/packageActions.js", () => ({
    createPackageAndSelect: vi.fn(),
}));

vi.mock("$lib/stores/packageStore.ts", () => ({
    packageStore: { getPackages: vi.fn(), savePackage: vi.fn() },
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: { getSelectableNamespaces: vi.fn() },
}));

beforeEach(() => {
    workspaceStore.getSelectableNamespaces.mockResolvedValue([
        { prefix: "cim", uri: NAMESPACE },
    ]);
    packageStore.getPackages.mockResolvedValue({
        internal: [],
        external: [EXTERNAL_PACKAGE],
    });
    createPackageAndSelect.mockResolvedValue({
        error: null,
        data: "0f5c8e1a-3b7d-4c2e-9a61-2d4b8f7e9c10",
    });
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

describe("PackageEditorDialog", () => {
    test("editPackage_externalPackageWithNewLabel_createsPackageWithNewLabel", async () => {
        await open(false);
        expect(button("Save")).toBeUndefined();

        const labelInput = document.querySelector(
            'input[placeholder="package label..."]',
        );
        labelInput.value = "Topology";
        labelInput.dispatchEvent(new Event("input", { bubbles: true }));
        await vi.waitFor(() => expect(labelInput.value).toBe("Topology"));

        button("Create Package").click();

        await vi.waitFor(() =>
            expect(createPackageAndSelect).toHaveBeenCalledWith(
                "cgmes",
                "Equipment",
                expect.objectContaining({
                    uuid: "0f5c8e1a-3b7d-4c2e-9a61-2d4b8f7e9c10",
                    prefix: NAMESPACE,
                    label: "Package_Topology",
                }),
            ),
        );
    });

    test("saveOnClose_newPackageAccepted_closesTheDialog", async () => {
        packageStore.savePackage.mockResolvedValue({ error: null, data: "p" });
        await open(false, null, "New Package");
        await vi.waitFor(() => expect(button("Save")).toBeDefined());
        const [label, namespace] = document.querySelectorAll("input");
        type(label, "Topology");
        type(namespace, "cim");
        await vi.waitFor(() => expect(button("Save").disabled).toBe(false));

        document.querySelector('[role="dialog"] button').click();
        await vi.waitFor(() =>
            expect(
                document.querySelector('[title="Save changes"]')?.disabled,
            ).toBe(false),
        );
        document.querySelector('[title="Save changes"]').click();

        await vi.waitFor(() =>
            expect(document.querySelector('[role="dialog"]')).toBeNull(),
        );
        expect(packageStore.savePackage).toHaveBeenCalledTimes(1);
    });

    test("viewPackage_externalPackageInReadOnlyWorkspace_hasNoCreateButton", async () => {
        await open(true);

        expect(button("Create Package")).toBeUndefined();
    });

    test("viewPackage_defaultPackage_showsInfoWithoutFields", async () => {
        await open(false, { label: "default" }, "Default package");

        expect(document.body.textContent).toContain(
            "Holds the classes of this schema that belong to no package",
        );
        expect(document.querySelector("input")).toBeNull();
        expect(button("Save")).toBeUndefined();
    });
});
