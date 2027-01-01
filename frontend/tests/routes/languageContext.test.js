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

import { expect, test, vi } from "vitest";

import { loadLanguageContext } from "../../src/routes/shacl/languageContext.js";

const api = vi.hoisted(() => ({ getConstraintsVocabulary: vi.fn() }));

vi.mock("$lib/api/generated/index.ts", () => api);
vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        getNamespaces: async () => [
            { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" },
        ],
    },
}));
vi.mock("$lib/stores/xsdDatatypesStore.ts", () => ({
    getXsdPrimitives: async () => [
        { prefix: "http://www.w3.org/2001/XMLSchema#", suffix: "string" },
    ],
}));

test("loadLanguageContext_termInTwoSchemas_namesItsSchemas", async () => {
    const iri = "http://iec.ch/TC57/CIM100#Terminal";
    api.getConstraintsVocabulary.mockResolvedValue({
        data: {
            schemas: ["EQ", "OP", "TP"],
            terms: [{ iri, kind: "CLASS", schemas: [0, 2] }],
        },
    });

    const { terms, prefixes } = await loadLanguageContext("ws");

    expect(terms.get(iri).schemas).toEqual(["EQ", "TP"]);
    expect(terms.get("http://www.w3.org/2001/XMLSchema#string").kind).toBe(
        "DATATYPE",
    );
    expect(prefixes).toEqual([
        { prefix: "cim:", uri: "http://iec.ch/TC57/CIM100#" },
    ]);
});

test("loadLanguageContext_requestFails_throws", async () => {
    api.getConstraintsVocabulary.mockResolvedValue({
        error: { detail: "No such workspace" },
    });

    await expect(loadLanguageContext("ws")).rejects.toThrow(
        "No such workspace",
    );
});
