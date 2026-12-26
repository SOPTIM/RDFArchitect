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

import { beforeEach, describe, expect, test, vi } from "vitest";

import { saveApiAssociationToBackend } from "../../src/routes/mainpage/classEditor/components/associations/save-association-to-backend.js";
import { saveApiAttributeToBackend } from "../../src/routes/mainpage/classEditor/components/attributes/save-attribute-to-backend.js";

const { classStore, reloadClass } = vi.hoisted(() => ({
    classStore: {
        replaceAttribute: vi.fn(),
        replaceAssociationPair: vi.fn(),
    },
    reloadClass: vi.fn(),
}));

vi.mock("$lib/stores/classStore.ts", () => ({ classStore }));
vi.mock("$lib/sharedState.svelte.js", () => ({
    editorState: {
        selectedClass: { trigger: reloadClass },
        selectedDiagram: { trigger: vi.fn() },
    },
}));

vi.spyOn(console, "log").mockImplementation(() => {});
vi.spyOn(console, "error").mockImplementation(() => {});

describe("saving a member in its dialog", () => {
    const saves = [
        ["attribute", saveApiAttributeToBackend, classStore.replaceAttribute],
        [
            "association",
            saveApiAssociationToBackend,
            classStore.replaceAssociationPair,
        ],
    ];

    beforeEach(() => vi.clearAllMocks());

    test.each(saves)(
        "%s_refused_doesNotReloadClassAndLoseInput",
        async (_, save, storeSave) => {
            storeSave.mockResolvedValue({ error: { status: 409 } });

            const result = await save("ws", "schema", "class", {}, false);

            expect(result.ok).toBe(false);
            expect(reloadClass).not.toHaveBeenCalled();
        },
    );

    test.each(saves)("%s_saved_reloadsClass", async (_, save, storeSave) => {
        storeSave.mockResolvedValue({ error: null, data: "uuid" });

        const result = await save("ws", "schema", "class", {}, false);

        expect(result.ok).toBe(true);
        expect(reloadClass).toHaveBeenCalledOnce();
    });
});
