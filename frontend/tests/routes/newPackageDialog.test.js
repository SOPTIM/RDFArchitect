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

import { classStore } from "$lib/stores/classStore.ts";
import { graphStore } from "$lib/stores/graphStore.ts";
import { packageStore } from "$lib/stores/packageStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import NewPackageDialog from "../../src/routes/NewPackageDialog.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";

const NAMESPACE = "http://iec.ch/TC57/CIM100#";
const DUPLICATE_MESSAGE = "IRI already exists as a class or package";

let mounted = null;
let target = null;

async function open() {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(NewPackageDialog, {
        target,
        props: {
            showDialog: true,
            lockedWorkspaceName: "cgmes",
            lockedSchemaName: "Equipment",
        },
    });
    await vi.waitFor(() => expect(namespaceInput().disabled).toBe(false));
    await vi.waitFor(() =>
        expect(workspaceStore.getSelectableNamespaces).toHaveBeenCalled(),
    );
}

function namespaceInput() {
    return document.querySelector(
        'input[placeholder="Select or enter a namespace"]',
    );
}

async function selectNamespace() {
    const namespaceField = comboBoxDriver(() => namespaceInput().parentElement);
    namespaceField.type("cim");
    namespaceField.blur();
    await vi.waitFor(() => expect(namespaceInput().value).toBe("cim"));
}

async function typeLabel(value) {
    const input = document.querySelector('input[placeholder="Add a label"]');
    input.value = value;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await vi.waitFor(() => expect(input.value).toBe(value));
}

function createButton() {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === "Create Package",
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/actions/packageActions.js", () => ({
    createPackageAndSelect: vi.fn(),
}));

vi.mock("$lib/stores/packageStore.ts", () => ({
    packageStore: { getPackages: vi.fn() },
}));

vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: { getClasses: vi.fn() },
}));

vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: { getGraphs: vi.fn() },
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        getWorkspaces: vi.fn(),
        getSelectableNamespaces: vi.fn(),
    },
}));

beforeEach(() => {
    workspaceStore.getWorkspaces.mockResolvedValue([
        { label: "cgmes", readOnly: false },
    ]);
    workspaceStore.getSelectableNamespaces.mockResolvedValue([
        { prefix: "cim", uri: NAMESPACE },
    ]);
    graphStore.getGraphs.mockResolvedValue([{ name: "Equipment" }]);
    classStore.getClasses.mockResolvedValue([]);
    packageStore.getPackages.mockResolvedValue({
        internal: [
            { uuid: "uuid-core", prefix: NAMESPACE, label: "Package_Core" },
        ],
        external: [
            {
                uuid: "uuid-wires",
                prefix: NAMESPACE,
                label: "Package_Wires",
            },
        ],
    });
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

describe("NewPackageDialog", () => {
    test("newPackage_labelWithoutPrefixOfExistingPackage_disablesCreate", async () => {
        await open();
        await selectNamespace();

        await typeLabel("Core");

        expect(document.body.textContent).toContain(DUPLICATE_MESSAGE);
        expect(createButton().disabled).toBe(true);
    });

    test("newPackage_iriOfExternalPackage_allowsCreate", async () => {
        await open();
        await selectNamespace();

        await typeLabel("Wires");

        expect(document.body.textContent).not.toContain(DUPLICATE_MESSAGE);
        expect(document.body.textContent).toContain(
            "An external package has this IRI",
        );
        expect(createButton().disabled).toBe(false);
    });

    test("newPackage_namespaceTypedBeforeNamespacesAreLoaded_keepsNamespace", async () => {
        let answer;
        workspaceStore.getSelectableNamespaces.mockReturnValue(
            new Promise(resolve => (answer = resolve)),
        );
        await open();
        const namespaceField = comboBoxDriver(
            () => namespaceInput().parentElement,
        );
        namespaceField.type(NAMESPACE);
        namespaceField.blur();

        answer([{ prefix: "cim", uri: NAMESPACE }]);

        await vi.waitFor(() => expect(namespaceInput().value).toBe("cim"));
    });
});
