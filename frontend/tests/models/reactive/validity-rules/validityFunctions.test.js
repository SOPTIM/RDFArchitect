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
import { describe, expect, it } from "vitest";

import {
    isInvalidGitRepositoryUrl,
    isInvalidSchemaName,
    isInvalidSuperClass,
    isManuallyEnteredConcreteStereotype,
    SCHEMA_NAME_MAX_LENGTH,
    schemaNameFromFileName,
} from "../../../../src/lib/models/reactive/validity-rules/validityFunctions.js";
import { CONCRETE_STEREOTYPE } from "../../../../src/lib/models/stereotype-constants.js";

describe("isManuallyEnteredConcreteStereotype", () => {
    it("flags a modified entry set to the concrete URI", () => {
        expect(
            isManuallyEnteredConcreteStereotype(CONCRETE_STEREOTYPE, true),
        ).toHaveLength(1);
    });

    it("does not flag a persisted (unmodified) concrete entry", () => {
        // A class loaded as non-abstract carries the concrete stereotype; it is
        // surfaced via the "Abstract" checkbox and must stay valid.
        expect(
            isManuallyEnteredConcreteStereotype(CONCRETE_STEREOTYPE, false),
        ).toEqual([]);
    });

    it("does not flag a regular stereotype, modified or not", () => {
        const regular = "http://example.org/some#stereotype";
        expect(isManuallyEnteredConcreteStereotype(regular, true)).toEqual([]);
        expect(isManuallyEnteredConcreteStereotype(regular, false)).toEqual([]);
    });
});

describe("isInvalidSuperClass", () => {
    it("accepts the uuid of a class of this schema", () => {
        expect(
            isInvalidSuperClass("2c9916ee-a33e-4a2a-a0b8-ad1ba1322ffd"),
        ).toEqual([]);
    });

    it("accepts the uri of a superclass that this schema only references", () => {
        expect(
            isInvalidSuperClass("http://iec.ch/TC57/CIM100#LimitSet"),
        ).toEqual([]);
    });

    it("flags anything that is neither a uuid nor a uri", () => {
        expect(isInvalidSuperClass("LimitSet")).toHaveLength(1);
    });
});

describe("isInvalidSchemaName", () => {
    const FORBIDDEN = [
        'A schema name must not contain any of \\ / : * ? " < > | ; and must not be a name reserved by the file system',
    ];

    it.each(["my-profile", "Equipment Core", "a%b#c&d+e"])(
        "accepts %j",
        name => {
            expect(isInvalidSchemaName(name, [])).toEqual([]);
        },
    );

    it("ignores whitespace around the name", () => {
        expect(isInvalidSchemaName("  Equipment  ", [])).toEqual([]);
    });

    it("flags an empty name", () => {
        expect(isInvalidSchemaName("", [])).toEqual(["must not be empty"]);
    });

    it("flags a name of whitespace only", () => {
        expect(isInvalidSchemaName("   ", [])).toEqual(["must not be empty"]);
    });

    it("flags a missing name", () => {
        expect(isInvalidSchemaName(undefined, [])).toEqual([
            "must not be empty",
        ]);
    });

    it.each(["\\", "/", ":", "*", "?", '"', "<", ">", "|", ";"])(
        "flags a name containing %j",
        character => {
            expect(isInvalidSchemaName(`a${character}b`, [])).toEqual(
                FORBIDDEN,
            );
        },
    );

    it("accepts a name of maximum length", () => {
        expect(
            isInvalidSchemaName("a".repeat(SCHEMA_NAME_MAX_LENGTH), []),
        ).toEqual([]);
    });

    it("flags a name longer than the maximum", () => {
        expect(
            isInvalidSchemaName("a".repeat(SCHEMA_NAME_MAX_LENGTH + 1), []),
        ).toEqual([
            `A schema name must not be longer than ${SCHEMA_NAME_MAX_LENGTH} characters`,
        ]);
    });

    it("counts the length without surrounding whitespace", () => {
        expect(
            isInvalidSchemaName(
                `  ${"a".repeat(SCHEMA_NAME_MAX_LENGTH)}  `,
                [],
            ),
        ).toEqual([]);
    });

    it("flags a name the file system reserves", () => {
        expect(isInvalidSchemaName("CON", [])).toEqual(FORBIDDEN);
    });

    it("flags a name another schema of the workspace already has", () => {
        expect(isInvalidSchemaName("Equipment", ["Equipment"])).toEqual([
            "A schema with this name already exists",
        ]);
    });

    it("compares the trimmed name against the other schemas", () => {
        expect(isInvalidSchemaName(" Equipment ", ["Equipment"])).toEqual([
            "A schema with this name already exists",
        ]);
    });

    it("accepts a name when there are no other schemas to compare against", () => {
        expect(isInvalidSchemaName("Equipment", undefined)).toEqual([]);
    });
});

describe("schemaNameFromFileName", () => {
    it.each([
        ["EQ", "EQ"],
        ["EQ#2", "EQ#2"],
        ["中文", "中文"],
        ["a:b", "a_b"],
        ["what?", "what_"],
        ["a;b", "a_b"],
        ["a<b>|c*", "a_b__c_"],
        ["a\u0001b", "a_b"],
        ["CON", "CON_"],
        ["con", "con_"],
        ["LPT1.v2", "LPT1_.v2"],
        ["  EQ ", "EQ"],
    ])("turns %j into %j", (fileName, expected) => {
        expect(schemaNameFromFileName(fileName, "graph")).toBe(expected);
    });

    it.each(["", "   ", ".", "..", undefined])(
        "takes the fallback for %j",
        fileName => {
            expect(schemaNameFromFileName(fileName, "graph")).toBe("graph");
        },
    );

    it("cuts a name that is too long to the maximum", () => {
        expect(schemaNameFromFileName("a".repeat(300), "graph")).toBe(
            "a".repeat(SCHEMA_NAME_MAX_LENGTH),
        );
    });

    it("does not cut a character in half", () => {
        const name = `${"a".repeat(SCHEMA_NAME_MAX_LENGTH - 1)}😀`;
        expect(schemaNameFromFileName(name, "graph")).toBe(
            "a".repeat(SCHEMA_NAME_MAX_LENGTH - 1),
        );
    });
});

describe("isInvalidGitRepositoryUrl", () => {
    it("isInvalidGitRepositoryUrl_httpsCloneUrl_returnsNoViolation", () => {
        expect(
            isInvalidGitRepositoryUrl("https://github.com/entsoe/CGMES-AP.git"),
        ).toEqual([]);
    });

    it.each([
        "file:///srv/git/profiles.git",
        "git@github.com:entsoe/CGMES-AP.git",
        "github.com/entsoe/CGMES-AP",
        "http:github.com/entsoe/CGMES-AP.git",
    ])("isInvalidGitRepositoryUrl_noHttpUrl_isRejected", url => {
        expect(isInvalidGitRepositoryUrl(url)).toEqual([
            "must be an https:// or http:// URL",
        ]);
    });

    it.each([
        "https://github.com/entsoe/CGMES-AP.git#main",
        "https://gitlab.example.com/group/project.git?private_token=secret",
        "https://github.com/entsoe/CGMES-AP.git?",
    ])("isInvalidGitRepositoryUrl_queryOrFragment_isRejected", url => {
        expect(isInvalidGitRepositoryUrl(url)).toEqual([
            "must not contain a query or fragment",
        ]);
    });

    it.each([
        "https://oauth2:glpat-secret@gitlab.example.com/group/project.git",
        "https://glpat-secret@gitlab.example.com/group/project.git",
    ])("isInvalidGitRepositoryUrl_credentialsInUrl_pointsToTokenField", url => {
        expect(isInvalidGitRepositoryUrl(url)).toEqual([
            "must not contain a user name or token, enter the token in the Token field",
        ]);
    });
});
