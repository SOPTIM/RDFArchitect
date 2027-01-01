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

import { editorState } from "$lib/sharedState.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";
import { graphStore } from "$lib/stores/graphStore.ts";
import { packageStore } from "$lib/stores/packageStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import NewPackageDialog from "../../src/routes/NewPackageDialog.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";
import { reactiveProps } from "../monaco/reactiveProps.svelte.js";

const NAMESPACE = "http://iec.ch/TC57/CIM100#";
const DUPLICATE_MESSAGE = "IRI already exists as a class or package";

let mounted = null;
let target = null;

async function open(
    props = {
        showDialog: true,
        lockedWorkspaceName: "cgmes",
        lockedSchemaName: "Equipment",
    },
) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(NewPackageDialog, { target, props });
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
        { label: "cgmes-2.4.15", readOnly: false },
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
    editorState.reset();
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

    test("newPackage_switchedWorkspaceStillLoading_disablesNamespace", async () => {
        const otherNamespace = "http://iec.ch/TC57/2013/CIM-schema-cim16#";
        let answer;
        editorState.selectGraph("cgmes", "Equipment");
        await open({ showDialog: true });
        workspaceStore.getSelectableNamespaces.mockReturnValue(
            new Promise(resolve => (answer = resolve)),
        );
        const workspaceSelect = document.querySelector("select");
        await vi.waitFor(() =>
            expect(workspaceSelect.options[2]).toBeDefined(),
        );
        workspaceSelect.selectedIndex = 2;
        workspaceSelect.dispatchEvent(new Event("change", { bubbles: true }));
        await vi.waitFor(() => expect(answer).toBeDefined());
        await tick();
        expect(namespaceInput().disabled).toBe(true);

        answer([{ prefix: "cim", uri: otherNamespace }]);
        await vi.waitFor(() => expect(namespaceInput().disabled).toBe(false));
        await selectNamespace();

        expect(namespaceInput().title).toBe(otherNamespace);
    });

    test("onOpen_lockedSchema_loadsOnce", async () => {
        await open();
        await selectNamespace();

        expect(workspaceStore.getSelectableNamespaces).toHaveBeenCalledOnce();
        expect(packageStore.getPackages).toHaveBeenCalledOnce();
        expect(classStore.getClasses).toHaveBeenCalledOnce();
    });

    test("onOpen_sameSchemaAfterCreatingPackage_rejectsLabelOfThatPackage", async () => {
        const props = reactiveProps({
            showDialog: true,
            lockedWorkspaceName: "cgmes",
            lockedSchemaName: "Equipment",
        });
        await open(props);
        await selectNamespace();
        await typeLabel("Topology");
        createButton().click();
        await vi.waitFor(() => expect(createButton()).toBeUndefined());
        packageStore.getPackages.mockResolvedValue({
            internal: [
                {
                    uuid: "uuid-topology",
                    prefix: NAMESPACE,
                    label: "Package_Topology",
                },
            ],
            external: [],
        });
        props.showDialog = true;
        await vi.waitFor(() => expect(namespaceInput()?.disabled).toBe(false));
        await selectNamespace();
        await typeLabel("Topology");

        expect(document.body.textContent).toContain(DUPLICATE_MESSAGE);
        expect(createButton().disabled).toBe(true);
    });
});
