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
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
import { editorState } from "$lib/sharedState.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";
import { packageStore } from "$lib/stores/packageStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import NewClassDialog from "../../src/routes/NewClassDialog.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";
import { reactiveProps } from "../monaco/reactiveProps.svelte.js";

const NAMESPACE = "http://iec.ch/TC57/CIM100#";
const WIRES = { uuid: "uuid-wires", prefix: NAMESPACE, label: "Package_Wires" };
const TOPOLOGY = {
    uuid: "uuid-topology",
    prefix: NAMESPACE,
    label: "Package_Topology",
};

let mounted = null;
let target = null;

function field(label) {
    const caption = [...document.querySelectorAll("label")].find(
        candidate => candidate.textContent.trim() === label,
    );
    return comboBoxDriver(
        () => document.getElementById(caption.htmlFor).parentElement,
    );
}

/** Waits until the dialog offers the namespaces, then selects one. */
async function selectNamespace() {
    await vi.waitFor(() =>
        expect(field("Namespace").input().disabled).toBe(false),
    );
    field("Namespace").type("cim");
    field("Namespace").blur();
}

function createButton() {
    return [...document.querySelectorAll("button")].find(
        candidate => candidate.textContent.trim() === "Create Class",
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: { getClasses: vi.fn(async () => []), addClass: vi.fn() },
}));

vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: { getGraphs: vi.fn(async () => [{ name: "Equipment" }]) },
}));

vi.mock("$lib/stores/packageStore.ts", () => ({
    packageStore: { getPackages: vi.fn() },
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        getWorkspaces: vi.fn(async () => [{ label: "cgmes" }]),
        getSelectableNamespaces: vi.fn(),
    },
}));

beforeEach(() => {
    packageStore.getPackages.mockResolvedValue({
        internal: [WIRES],
        external: [],
    });
    classStore.getClasses.mockResolvedValue([]);
    classStore.addClass.mockResolvedValue({ error: "not relevant" });
    // Every request is answered on its own, after the dialog is open.
    workspaceStore.getSelectableNamespaces.mockImplementation(
        () =>
            new Promise(resolve =>
                setTimeout(
                    () => resolve([{ prefix: "cim", uri: NAMESPACE }]),
                    20,
                ),
            ),
    );
    target = document.createElement("div");
    document.body.appendChild(target);
});

afterEach(() => {
    unmount(mounted);
    target.remove();
    editorState.reset();
    vi.clearAllMocks();
});

test("newClass_nameTypedBeforePackageIsLoaded_createsClassInPackage", async () => {
    mounted = mount(NewClassDialog, {
        target,
        props: {
            showDialog: true,
            lockedWorkspaceName: "cgmes",
            lockedSchemaName: "Equipment",
            lockedPackage: WIRES,
        },
    });
    await vi.waitFor(() => expect(createButton()).toBeDefined());
    field("Name").type("Breaker");
    expect(createButton().disabled).toBe(true);

    await selectNamespace();
    createButton().click();

    expect(field("Package").input().value).toBe("Wires");
    expect(classStore.addClass).toHaveBeenCalledWith("cgmes", "Equipment", {
        packageDTO: WIRES,
        classURIPrefix: NAMESPACE,
        className: "Breaker",
    });
});

test("onOpen_packagesOfPreviousSchemaAnswerLast_keepsPackageOfNewSchema", async () => {
    const answers = {};
    packageStore.getPackages.mockImplementation(
        (_, schemaName) =>
            new Promise(resolve => {
                const answerBefore = answers[schemaName];
                answers[schemaName] = packages => {
                    answerBefore?.(packages);
                    resolve({ internal: packages, external: [] });
                };
            }),
    );
    const props = reactiveProps({
        showDialog: true,
        lockedWorkspaceName: "cgmes",
        lockedSchemaName: "Equipment",
    });
    editorState.selectPackage("cgmes", "Equipment", WIRES.uuid);
    mounted = mount(NewClassDialog, { target, props });
    await vi.waitFor(() => expect(answers.Equipment).toBeDefined());
    eventStack.executeNewestEvent();
    await vi.waitFor(() => expect(createButton()).toBeUndefined());
    props.lockedSchemaName = "Topology";
    editorState.selectPackage("cgmes", "Topology", TOPOLOGY.uuid);
    props.showDialog = true;
    await vi.waitFor(() => expect(answers.Topology).toBeDefined());

    answers.Topology([TOPOLOGY]);
    await selectNamespace();
    answers.Equipment([WIRES]);
    await new Promise(resolve => setTimeout(resolve));
    field("Name").type("Node");
    createButton().click();

    expect(field("Package").input().value).toBe("Topology");
    expect(classStore.addClass).toHaveBeenCalledWith(
        "cgmes",
        "Topology",
        expect.objectContaining({ packageDTO: TOPOLOGY }),
    );
});

test("onOpen_lockedSchema_loadsOnce", async () => {
    mounted = mount(NewClassDialog, {
        target,
        props: {
            showDialog: true,
            lockedWorkspaceName: "cgmes",
            lockedSchemaName: "Equipment",
        },
    });
    await selectNamespace();

    expect(workspaceStore.getSelectableNamespaces).toHaveBeenCalledOnce();
    expect(packageStore.getPackages).toHaveBeenCalledOnce();
    expect(classStore.getClasses).toHaveBeenCalledOnce();
});

test("onOpen_sameSchemaAfterCreatingClass_rejectsNameOfThatClass", async () => {
    const props = reactiveProps({
        showDialog: true,
        lockedWorkspaceName: "cgmes",
        lockedSchemaName: "Equipment",
    });
    mounted = mount(NewClassDialog, { target, props });
    await selectNamespace();
    field("Name").type("Breaker");
    createButton().click();
    await vi.waitFor(() => expect(createButton()).toBeUndefined());
    classStore.getClasses.mockResolvedValue([
        { uuid: "uuid-breaker", prefix: NAMESPACE, label: "Breaker" },
    ]);
    props.showDialog = true;
    await selectNamespace();
    field("Name").type("Breaker");

    expect(document.body.textContent).toContain("must be unique");
    expect(createButton().disabled).toBe(true);
});
