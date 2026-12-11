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

import { describe, expect, test, vi } from "vitest";

import {
    DiagramType,
    editorState,
    SelectionLevel,
} from "$lib/sharedState.svelte.js";
import { packageStore } from "$lib/stores/packageStore.ts";

import { createPackageAndSelect } from "../../src/lib/actions/packageActions.js";

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/stores/packageStore.ts", () => ({
    packageStore: { savePackage: vi.fn(), invalidateGraph: vi.fn() },
}));

vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: { invalidateGraph: vi.fn() },
}));

vi.mock("$lib/stores/crossProfileStore.ts", () => ({
    crossProfileStore: { invalidateWorkspace: vi.fn() },
}));

vi.mock("$lib/stores/graphStore.ts", () => ({
    graphStore: { invalidateWorkspace: vi.fn() },
}));

describe("createPackageAndSelect", () => {
    test("createPackageAndSelect_classInEditor_selectsPackageAndKeepsClassInEditor", async () => {
        // given
        packageStore.savePackage.mockResolvedValue({
            error: null,
            data: "uuid-core",
        });
        editorState.editClass("cgmes", "Equipment", "uuid-terminal");

        // when
        await createPackageAndSelect("cgmes", "Equipment", {
            prefix: "http://iec.ch/TC57/CIM100#",
            label: "Package_Core",
        });

        // then
        expect(editorState.activeSelectionKind.getValue()).toBe(
            SelectionLevel.PACKAGE,
        );
        expect(editorState.selectedDiagram.getValue()).toEqual({
            type: DiagramType.PACKAGE,
            id: "uuid-core",
        });
        expect(editorState.selectedClass.getValue().id).toBe("uuid-terminal");
    });
});
