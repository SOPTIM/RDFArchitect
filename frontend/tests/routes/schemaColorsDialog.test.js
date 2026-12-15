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

import { schemaColors } from "$lib/graphColors.svelte.js";
import { graphStore } from "$lib/stores/graphStore.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import SchemaColorsDialog from "../../src/routes/mainpage/workspaceActions/SchemaColorsDialog.svelte";

const CURRENT = {
    name: "Equipment",
    keyword: "EQ",
    label: "Core Equipment Vocabulary",
};

/** Two legacy profiles reading alike, as the official equipment profiles do. */
const LEGACY_CORE = {
    name: "EquipmentCore",
    keyword: "EQ",
    label: "EquipmentProfile",
};

const LEGACY_OPERATION = {
    name: "EquipmentOperation",
    keyword: "EQ",
    label: "EquipmentProfile",
};

let mounted = null;
let target = null;

async function open() {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(SchemaColorsDialog, {
        target,
        props: { showDialog: true, workspaceName: "cgmes" },
    });
    await vi.waitFor(() => expect(names().length).toBe(3));
}

function names() {
    return [...document.querySelectorAll("p.font-medium")].map(p =>
        p.textContent.trim(),
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/graphColors.svelte.js", () => ({
    schemaColors: { reload: vi.fn(), replaceAll: vi.fn() },
}));

vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: { getGraphs: vi.fn() },
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: { isReadOnly: vi.fn() },
}));

beforeEach(() => {
    workspaceStore.isReadOnly.mockResolvedValue(false);
    schemaColors.reload.mockResolvedValue({
        EquipmentOperation: "#112233",
        Equipment: "#445566",
        EquipmentCore: "#778899",
    });
    graphStore.getGraphs.mockResolvedValue([
        CURRENT,
        LEGACY_CORE,
        LEGACY_OPERATION,
    ]);
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

describe("SchemaColorsDialog", () => {
    /**
     * A color is picked for a schema, so the schema has to be named the way the tree names it —
     * the graph name is a different name for the same thing.
     */
    test("names and orders the schemas the way the navigation does", async () => {
        await open();

        expect(names()).toEqual([
            "Core Equipment Vocabulary",
            "EquipmentProfile (EquipmentCore)",
            "EquipmentProfile (EquipmentOperation)",
        ]);
    });

    test("onOpen_readOnlyWorkspace_locksTheColorInputs", async () => {
        workspaceStore.isReadOnly.mockResolvedValue(true);

        await open();

        const colorInputs = [
            ...document.querySelectorAll('input[type="color"]'),
        ];
        expect(colorInputs).toHaveLength(3);
        expect(colorInputs.every(input => input.disabled)).toBe(true);
        const hexInputs = [...document.querySelectorAll('input[type="text"]')];
        expect(hexInputs.every(input => input.readOnly)).toBe(true);
    });

    test("falls back to the graph for a schema the list does not know", async () => {
        graphStore.getGraphs.mockResolvedValue([]);

        await open();

        expect(names()).toEqual([
            "Equipment",
            "EquipmentCore",
            "EquipmentOperation",
        ]);
    });
});
