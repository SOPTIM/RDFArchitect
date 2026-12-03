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

import { describe, expect, test } from "vitest";

import { ReactiveNamespace } from "$lib/models/reactive/models/reactive-namespace.svelte.js";

describe("ReactiveNamespace", () => {
    test("markedForRemoval_unchangedNamespace_isModified", () => {
        const namespace = new ReactiveNamespace({
            iri: "http://example.org/a#",
            prefix: "a:",
        });

        namespace.markedForRemoval = true;

        expect(namespace.isModified).toBe(true);
    });

    test("markedForRemoval_invalidNamespace_isValid", () => {
        const namespace = new ReactiveNamespace({ iri: "no iri", prefix: "1" });
        expect(namespace.isValid).toBe(false);

        namespace.markedForRemoval = true;

        expect(namespace.isValid).toBe(true);
    });

    test("reset_markedNamespace_unmarksIt", () => {
        const namespace = new ReactiveNamespace({
            iri: "http://example.org/a#",
            prefix: "a:",
        });
        namespace.markedForRemoval = true;

        namespace.reset();

        expect(namespace.markedForRemoval).toBe(false);
        expect(namespace.isModified).toBe(false);
    });
});
