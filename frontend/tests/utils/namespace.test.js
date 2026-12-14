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

import {
    compareNamespaces,
    resolveNamespace,
} from "../../src/lib/utils/namespace.js";

const CIM = { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" };
const EU = { prefix: "eu", uri: "http://iec.ch/TC57/CIM100-European#" };
const UNNAMED = { prefix: "", uri: "http://example.org/unnamed#" };
const NAMESPACES = [CIM, EU, UNNAMED];

describe("resolveNamespace", () => {
    test.each([
        "cim",
        "cim:",
        " cim: ",
        CIM.uri,
        "cim: http://iec.ch/TC57/CIM100#",
    ])("resolveNamespace_knownPrefixOrUri_returnsUri (%s)", text => {
        expect(resolveNamespace(NAMESPACES, text)).toBe(CIM.uri);
    });

    test("resolveNamespace_unknownUri_returnsTrimmedText", () => {
        expect(resolveNamespace(NAMESPACES, " http://new.example/# ")).toBe(
            "http://new.example/#",
        );
    });
});

describe("compareNamespaces", () => {
    test("compareNamespaces_mixedNamespaces_sortsByPrefixThenUriWithoutPrefixLast", () => {
        const namespaces = [
            { prefix: "", uri: "http://b.example/#" },
            { prefix: "eu", uri: "http://iec.ch/TC57/CIM100-European#" },
            { prefix: "", uri: "http://a.example/#" },
            { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" },
        ];

        const sorted = namespaces.toSorted(compareNamespaces);

        expect(
            sorted.map(namespace => namespace.prefix || namespace.uri),
        ).toEqual(["cim", "eu", "http://a.example/#", "http://b.example/#"]);
    });
});
