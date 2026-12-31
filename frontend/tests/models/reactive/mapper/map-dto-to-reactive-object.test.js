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

import { Class, DataType } from "$lib/models/dto/index.js";
import {
    findSuperClass,
    mapClassDtoToReactiveClass,
} from "$lib/models/reactive/mapper/map-dto-to-reactive-object.js";
import { mapReactiveClassToClassDto } from "$lib/models/reactive/mapper/map-reactive-object-to-dto.js";

const PREFIX = "http://example.org#";

function classes(...labels) {
    return labels.map(
        label =>
            new Class({
                uuid: `uuid-${label}`,
                iri: PREFIX + label,
                prefix: PREFIX,
                label,
            }),
    );
}

describe("findSuperClass()", () => {
    test("stands in for a super class the schema does not contain", () => {
        const given = classes("Child");

        const result = findSuperClass(given, {
            superClass: { prefix: PREFIX, label: "BaseClass" },
        });

        expect(result.label).toBe("BaseClass");
        expect(result.prefix).toBe(PREFIX);
        expect(result.uuid).toBe(PREFIX + "BaseClass");
        expect(given).toHaveLength(1);
    });

    test("returns the known class when the super class is among them", () => {
        const given = classes("Child", "BaseClass");

        const result = findSuperClass(given, {
            superClass: { prefix: PREFIX, label: "BaseClass" },
        });

        expect(result).toBe(given[1]);
    });

    test("returns null without a super class", () => {
        const given = classes("Child");

        expect(findSuperClass(given, {})).toBeNull();
        expect(findSuperClass(given, { superClass: null })).toBeNull();
    });

    test("tells apart classes of the same name in different namespaces", () => {
        const result = findSuperClass(classes("BaseClass"), {
            superClass: { prefix: "http://other.org#", label: "BaseClass" },
        });

        expect(result.uuid).toBe("http://other.org#BaseClass");
    });
});

describe("classes whose label differs from their IRI", () => {
    const CHILD_UUID = "0c9d8e7f-6a5b-4c3d-8e2f-1a0b9c8d7e6f";
    const ZONE_UUID = "6b1e0f3a-4a55-4f8e-9a3c-1d2e3f4a5b6c";
    const child = new Class({
        uuid: CHILD_UUID,
        iri: `${PREFIX}Child`,
        prefix: PREFIX,
        label: "Child",
    });
    const zone = new Class({
        uuid: ZONE_UUID,
        iri: `${PREFIX}DemoZone`,
        prefix: PREFIX,
        label: "Bereich",
    });
    const size = new DataType({
        iri: `${PREFIX}DemoSize`,
        prefix: PREFIX,
        label: "Menge",
        type: "PRIMITIVE",
    });
    const known = [child, zone];

    test.each([
        ["namedByIri", { iri: zone.iri, prefix: PREFIX, label: "Bereich" }],
        ["namedByPrefixAndLabel", { prefix: PREFIX, label: "DemoZone" }],
    ])("findSuperClass_%s_returnsKnownClass", (_, superClass) => {
        expect(findSuperClass(known, { superClass })).toBe(zone);
    });

    test("mapReactiveClassToClassDto_referencesToThem_namesThemByIri", () => {
        const dto = {
            uuid: CHILD_UUID,
            prefix: PREFIX,
            label: "Child",
            superClass: { iri: zone.iri, prefix: PREFIX, label: "Bereich" },
            stereotypes: [],
            attributes: [
                {
                    label: "size",
                    prefix: PREFIX,
                    multiplicity: "M:0..1",
                    dataType: { prefix: PREFIX, label: "DemoSize" },
                    stereotypes: [],
                },
            ],
            associationPairs: [
                {
                    from: {
                        label: "zone",
                        prefix: PREFIX,
                        multiplicity: "M:0..1",
                        domain: child.iri,
                    },
                    to: {
                        label: "child",
                        prefix: PREFIX,
                        multiplicity: "M:0..n",
                        domain: zone.iri,
                    },
                },
            ],
            enumEntries: [],
        };
        const getClassByUuid = uuid => known.find(cls => cls.uuid === uuid);

        const reactiveClass = mapClassDtoToReactiveClass(
            dto,
            {
                classes: known,
                namespaces: [{ prefix: "ex", uri: PREFIX }],
                datatypes: [size],
            },
            getClassByUuid,
        );
        const saved = mapReactiveClassToClassDto(
            reactiveClass,
            getClassByUuid,
            iri => (iri === size.iri ? size : undefined),
            () => undefined,
        );

        const zoneReference = { prefix: PREFIX, label: "DemoZone" };
        expect(reactiveClass.superClass.value).toBe(ZONE_UUID);
        expect(reactiveClass.attributes.isValid).toBe(true);
        expect(reactiveClass.associations.isValid).toBe(true);
        expect(saved.superClass).toEqual(zoneReference);
        expect(saved.attributes[0].dataType).toEqual({
            prefix: PREFIX,
            label: "DemoSize",
            type: "PRIMITIVE",
        });
        expect(saved.associationPairs[0].from.range).toMatchObject(
            zoneReference,
        );
        expect(saved.associationPairs[0].to.domain).toBe(zone.iri);
    });

    test("mapReactiveClassToClassDto_renamedClassWithSelfAssociation_namesTargetByIri", () => {
        const end = label => ({
            uuid: `uuid-${label}`,
            prefix: PREFIX,
            label,
            multiplicity: "M:1",
            domain: zone.iri,
        });
        const getClassByUuid = uuid => known.find(cls => cls.uuid === uuid);
        const reactiveClass = mapClassDtoToReactiveClass(
            {
                uuid: ZONE_UUID,
                prefix: PREFIX,
                label: "Bereich",
                stereotypes: [],
                attributes: [],
                associationPairs: [{ from: end("next"), to: end("previous") }],
                enumEntries: [],
            },
            { classes: known, namespaces: [], datatypes: [] },
            getClassByUuid,
        );

        reactiveClass.label.value = "New";
        const saved = mapReactiveClassToClassDto(
            reactiveClass,
            getClassByUuid,
            () => undefined,
            () => undefined,
        );

        expect(saved.label).toBe("New");
        expect(saved.associationPairs[0].from.range).toMatchObject({
            prefix: PREFIX,
            label: "DemoZone",
        });
        expect(saved.associationPairs[0].to.domain).toBe(zone.iri);
    });
});

describe("mapClassDtoToReactiveClass()", () => {
    const associationEnd = (label, domain) => ({
        uuid: `uuid-${label}`,
        prefix: PREFIX,
        label,
        domain,
        multiplicity: "M:1",
        associationUsed: true,
    });

    test("mapClassDtoToReactiveClass_labelDiffersFromIri_findsOwnClassOfAssociations", () => {
        const context = { classes: classes("Label", "Target") };
        const iri = PREFIX + "DiffersFromLabel";
        const classDto = {
            uuid: "uuid-Label",
            prefix: PREFIX,
            label: "Label",
            stereotypes: [],
            attributes: [],
            enumEntries: [],
            associationPairs: [
                {
                    from: associationEnd("target", iri),
                    to: associationEnd("source", PREFIX + "Target"),
                },
                {
                    from: associationEnd("next", iri),
                    to: associationEnd("previous", iri),
                },
            ],
        };

        const result = mapClassDtoToReactiveClass(classDto, context, uuid =>
            context.classes.find(cls => cls.uuid === uuid),
        );

        const ends = result.associations.values.map(association => [
            association.domain.value,
            association.target.value,
        ]);
        expect(ends).toEqual([
            ["uuid-Label", "uuid-Target"],
            ["uuid-Label", "uuid-Label"],
        ]);
    });
});

describe("mapReactiveClassToClassDto()", () => {
    const superClass = label => ({ prefix: PREFIX, label });
    const known = classes("Child", "Bay", "Line", "Zone");
    const getClassByUuid = uuid => known.find(cls => cls.uuid === uuid);

    function openChild() {
        return mapClassDtoToReactiveClass(
            {
                uuid: "uuid-Child",
                prefix: PREFIX,
                label: "Child",
                superClass: superClass("Bay"),
                furtherSuperClasses: [superClass("Line"), superClass("Zone")],
                stereotypes: [],
                attributes: [],
                associationPairs: [],
                enumEntries: [],
            },
            { classes: known, namespaces: [], datatypes: [] },
            getClassByUuid,
        );
    }

    function superClassesOf(reactiveClass) {
        const dto = mapReactiveClassToClassDto(
            reactiveClass,
            getClassByUuid,
            () => undefined,
            () => undefined,
        );
        return [dto.superClass, ...(dto.furtherSuperClasses ?? [])].map(
            cls => cls?.label,
        );
    }

    test.each([
        ["untouched", "uuid-Bay", ["Bay", "Line", "Zone"]],
        ["another one of them picked", "uuid-Zone", ["Line", "Zone"]],
        ["cleared", null, ["Line", "Zone"]],
        ["IRI outside the schema", `${PREFIX}New`, ["Line", "New", "Zone"]],
        [
            "IRI without # and /",
            "urn:example:Parent",
            ["Line", "Zone", "urn:example:Parent"],
        ],
    ])(
        "mapReactiveClassToClassDto_severalSuperClasses_%s_keepsTheOthersInIriOrder",
        (_, selected, expected) => {
            const child = openChild();

            child.superClass.value = selected;

            expect(superClassesOf(child)).toEqual(expected);
        },
    );
});
