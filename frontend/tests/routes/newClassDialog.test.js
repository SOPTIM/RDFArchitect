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

import { classStore } from "$lib/stores/classStore.ts";
import { packageStore } from "$lib/stores/packageStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import NewClassDialog from "../../src/routes/NewClassDialog.svelte";
import { comboBoxDriver } from "../components/comboBoxDriver.js";

const NAMESPACE = "http://iec.ch/TC57/CIM100#";
const WIRES = { uuid: "uuid-wires", prefix: NAMESPACE, label: "Package_Wires" };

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
    vi.clearAllMocks();
});

test("newClass_filledInBeforePackageIsLoaded_createsClassInPackage", async () => {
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
    field("Namespace").type(NAMESPACE);
    field("Namespace").blur();
    field("Name").type("Breaker");
    expect(createButton().disabled).toBe(true);

    await vi.waitFor(() => expect(createButton().disabled).toBe(false));
    await Promise.all(
        workspaceStore.getSelectableNamespaces.mock.results.map(
            result => result.value,
        ),
    );
    createButton().click();

    expect(field("Package").input().value).toBe("Wires");
    expect(classStore.addClass).toHaveBeenCalledWith("cgmes", "Equipment", {
        packageDTO: WIRES,
        classURIPrefix: NAMESPACE,
        className: "Breaker",
    });
});
