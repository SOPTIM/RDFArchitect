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
    compareByLocalName,
    expandIri,
    findResource,
    shortenIri,
} from "../../src/lib/utils/iri.js";

const CIM = { prefix: "cim", uri: "http://iec.ch/TC57/CIM100#" };
const EU = { prefix: "eu", uri: "http://iec.ch/TC57/CIM100-European#" };
const BASE = { prefix: "base", uri: "http://iec.ch/TC57/" };
const UNNAMED = { prefix: "", uri: "http://example.org/unnamed#" };
const NAMESPACES = [BASE, CIM, EU, UNNAMED];

describe("shortenIri", () => {
    test("shortenIri_knownNamespace_returnsPrefixedName", () => {
        expect(shortenIri(NAMESPACES, `${EU.uri}Boundary`)).toBe("eu:Boundary");
    });

    test("shortenIri_nestedNamespaces_usesLongestMatch", () => {
        expect(shortenIri(NAMESPACES, `${CIM.uri}ACLineSegment`)).toBe(
            "cim:ACLineSegment",
        );
    });
});

describe("expandIri", () => {
    test("expandIri_knownPrefix_returnsIri", () => {
        expect(expandIri(NAMESPACES, " cim:ACLineSegment ")).toBe(
            `${CIM.uri}ACLineSegment`,
        );
    });

    test("expandIri_fullIri_returnsIri", () => {
        expect(expandIri(NAMESPACES, `${CIM.uri}ACLineSegment`)).toBe(
            `${CIM.uri}ACLineSegment`,
        );
    });
});

describe("findResource", () => {
    const CLASSES = [
        { uuid: "1", prefix: CIM.uri, label: "ACLineSegment" },
        { uuid: "2", prefix: CIM.uri, label: "Terminal" },
        { uuid: "3", prefix: EU.uri, label: "Terminal" },
    ];
    const find = text =>
        findResource(
            CLASSES,
            text,
            NAMESPACES,
            cls => cls.prefix + cls.label,
            cls => cls.label,
        )?.uuid;

    test("findResource_prefixedName_returnsResource", () => {
        expect(find("eu:Terminal")).toBe("3");
    });

    test("findResource_uniqueLabel_returnsResource", () => {
        expect(find("ACLineSegment")).toBe("1");
    });

    test("findResource_ambiguousLabel_returnsUndefined", () => {
        expect(find("Terminal")).toBeUndefined();
    });
});

describe("compareByLocalName", () => {
    test("compareByLocalName_irisAndLiterals_sortsByLocalNameIgnoringCase", () => {
        const stereotypes = [
            "http://iec.ch/TC57/NonStandard/UML#enumeration",
            "Primitive",
            "http://iec.ch/TC57/NonStandard/UML#attribute",
            "CIMDatatype",
        ];

        expect(stereotypes.toSorted(compareByLocalName)).toEqual([
            "http://iec.ch/TC57/NonStandard/UML#attribute",
            "CIMDatatype",
            "http://iec.ch/TC57/NonStandard/UML#enumeration",
            "Primitive",
        ]);
    });
});
