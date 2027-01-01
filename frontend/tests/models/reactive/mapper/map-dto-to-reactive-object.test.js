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

import { Class } from "$lib/models/dto/index.js";
import {
    findSuperClass,
    mapClassDtoToReactiveClass,
} from "$lib/models/reactive/mapper/map-dto-to-reactive-object.js";
import { mapReactiveClassToClassDto } from "$lib/models/reactive/mapper/map-reactive-object-to-dto.js";

const PREFIX = "http://example.org#";

function classes(...labels) {
    return labels.map(
        label => new Class({ uuid: `uuid-${label}`, prefix: PREFIX, label }),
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
