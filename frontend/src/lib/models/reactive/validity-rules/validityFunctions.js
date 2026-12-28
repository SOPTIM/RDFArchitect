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
import { untrack } from "svelte";
import { validate as uuidValidate } from "uuid";
import isValidFilename from "valid-filename";
import { IriValidationStrategy, validateIri } from "validate-iri";

import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import {
    CONCRETE_STEREOTYPE,
    ENUMERATION_STEREOTYPE,
    RDFS_NAMESPACE_URI,
} from "$lib/models/stereotype-constants.js";
import { getNCNameViolations } from "$lib/rdf-syntax-grammar/namespace/prefix/index.js";

/** Matches `SchemaNames.MAX_LENGTH` in the backend. */
export const SCHEMA_NAME_MAX_LENGTH = 200;

// eslint-disable-next-line no-control-regex -- control characters are what it has to find
const CHARACTERS_NO_SCHEMA_NAME_HOLDS = /[\u0000-\u001F"*/:<>?\\|;]/gu;
const NAME_RESERVED_BY_WINDOWS =
    /^(?:con|prn|aux|nul|conin\$|conout\$|com[\d²³¹]|lpt[\d²³¹])(?= *(?:\..*)?$)/iu;

export function isInvalidUuid(uuid) {
    const violations = [];
    if (validateUuid(uuid)) {
        violations.push("must be a valid input");
    }
    return violations;
}

function validateUuid(uuid) {
    return uuid !== null && (!uuid || !uuidValidate(uuid));
}

export function isInvalidLabel(label) {
    const violations = hasNoSpaces(label);
    if (violations.length > 0) return violations;
    violations.push(...isNotEmptyValidation(label));
    return violations;
}

export function isInvalidClassLabel(
    label,
    reactiveNamespace,
    compareClasses,
    ReactiveStereotypes,
) {
    const violations = hasNoSpaces(label);
    if (violations.length > 0) return violations;
    const namespace = reactiveNamespace?.getPlainObject();
    if (!label || label.trim() === "") {
        violations.push("must not be empty");
    }
    if (typeof namespace === "string" && namespace.trim() !== "") {
        if (
            compareClasses?.some(
                c => c.label === label && c.prefix === namespace,
            )
        ) {
            violations.push("must be unique");
        }
    }

    if (
        label === "Class" &&
        namespace === RDFS_NAMESPACE_URI &&
        ReactiveStereotypes?.getPlainObject().includes(ENUMERATION_STEREOTYPE)
    ) {
        violations.push("enumeration cannot be named rdfs:Class");
    }
    return violations;
}

export function isValidDiagramName(diagramName, compareDiagrams) {
    const violations = hasNoSpaces(diagramName);
    if (violations.length > 0) return violations;
    if (diagramName?.trim() === "") {
        violations.push("must not be empty");
    }

    if (compareDiagrams?.some(d => d.name === diagramName)) {
        violations.push("must be unique");
    }

    return violations;
}

/**
 * What is wrong with a schema name, after leading and trailing whitespace is cut off. A schema is
 * exported to a file named after it and travels in every API path, so its name has to be a file
 * name on every system and must not hold a `;`. Its length is capped well below what a file name
 * may have, so an export can append a suffix such as `-shacl.jsonld`. The backend checks the same.
 *
 * @param {string} name the name as typed
 * @param {string[]} otherNames the names of the other schemas of the workspace
 * @returns {string[]} the violations, empty for a valid name
 */
export function isInvalidSchemaName(name, otherNames) {
    return nameViolations(name, otherNames, "schema");
}

/**
 * What is wrong with the name of a constraints file. The backend applies the schema name rule.
 *
 * @param {string} name the name as typed
 * @param {string[]} otherNames the names of the other constraints files of the workspace
 * @returns {string[]} the violations, empty for a valid name
 */
export function isInvalidConstraintsFileName(name, otherNames) {
    return nameViolations(name, otherNames, "file");
}

function nameViolations(name, otherNames, noun) {
    const trimmed = (name ?? "").trim();
    if (!trimmed) {
        return ["must not be empty"];
    }
    if (trimmed.length > SCHEMA_NAME_MAX_LENGTH) {
        return [
            `A ${noun} name must not be longer than ${SCHEMA_NAME_MAX_LENGTH} characters`,
        ];
    }
    if (trimmed.includes(";") || !isValidFilename(trimmed)) {
        return [
            `A ${noun} name must not contain any of \\ / : * ? " < > | ; and must not be a name reserved by the file system`,
        ];
    }
    if (otherNames?.includes(trimmed)) {
        return [`A ${noun} with this name already exists`];
    }
    return [];
}

/**
 * Turns the name of a file into a valid schema name, the way the backend names the entries of a
 * zip: each character a schema name must not hold becomes `_`, a name Windows reserves gets a `_`
 * appended (`CON` becomes `CON_`), and a name that is too long is cut to the maximum.
 *
 * @param {string} fileName the file name without its extension
 * @param {string} fallback the name to take when nothing usable is left of `fileName`
 * @returns {string} a valid schema name
 */
export function schemaNameFromFileName(fileName, fallback) {
    let name = (fileName ?? "")
        .trim()
        .replace(CHARACTERS_NO_SCHEMA_NAME_HOLDS, "_")
        .replace(NAME_RESERVED_BY_WINDOWS, reserved => `${reserved}_`);
    if (name.length > SCHEMA_NAME_MAX_LENGTH) {
        // not inside a surrogate pair, which would leave half a character behind
        const lastCodeUnit = name.charCodeAt(SCHEMA_NAME_MAX_LENGTH - 1);
        const splitsAPair = lastCodeUnit >= 0xd800 && lastCodeUnit <= 0xdbff;
        name = name.slice(
            0,
            splitsAPair ? SCHEMA_NAME_MAX_LENGTH - 1 : SCHEMA_NAME_MAX_LENGTH,
        );
    }
    name = name.trim();
    return isInvalidSchemaName(name, []).length === 0 ? name : fallback;
}

export function isInvalidAssociationLabel(association, associations) {
    const violations = isNotEmptyValidation(association?.label?.value);
    if (violations.length > 0) return violations;
    violations.push(...hasNoSpaces(association?.label?.value));
    if (violations.length > 0) return violations;
    const assocList = Array.isArray(associations)
        ? associations
        : (associations?.values ?? []);
    if (violations.length === 0) {
        if (
            assocList.some(
                a =>
                    a.label.value === association?.label?.value &&
                    a.namespace.value === association.namespace?.value &&
                    a !== association,
            )
        ) {
            violations.push("must be unique");
        } else if (
            association &&
            association.domain &&
            association.target &&
            association.inverse &&
            association.label
        ) {
            if (
                association.domain?.value === association.target?.value &&
                association.inverse?.label?.value === association.label?.value
            ) {
                violations.push("must be unique");
            }
        }
    }
    return violations;
}

export function isInvalidInverseAssociationLabel(association, getClassByUuid) {
    const violations = isNotEmptyValidation(association?.inverse?.label?.value);
    if (violations.length > 0) return violations;
    violations.push(...hasNoSpaces(association?.inverse?.label?.value));
    if (violations.length > 0) return violations;
    const targetClassDto = getClassByUuid(association.target?.value);
    const assocList = targetClassDto?.associationPairs?.map(pair => pair) ?? [];
    if (violations.length === 0) {
        if (
            assocList.some(
                a =>
                    a.from.label === association?.inverse?.label?.value &&
                    a.from.prefix === association.inverse?.namespace?.value &&
                    a.from.uuid !== association.inverse?.uuid?.value,
            )
        ) {
            violations.push("must be unique");
        } else if (
            association &&
            association.domain &&
            association.target &&
            association.inverse &&
            association.label
        ) {
            if (
                association.domain?.value === association.target?.value &&
                association.inverse?.label?.value === association.label?.value
            ) {
                violations.push("must be unique");
            }
        }
    }
    return violations;
}

export function isInvalidNamespace(
    namespace,
    compareNamespaces,
    ReactiveLabel,
    ReactiveStereotypes,
) {
    const violations = isNotEmptyValidation(namespace);
    if (violations.length > 0) return violations;
    violations.push(...hasNoSpaces(namespace));
    if (violations.length > 0) return violations;
    const isKnownNamespace = compareNamespaces.some(n => n.uri === namespace);
    const hasIriViolation = validateIri(
        namespace,
        IriValidationStrategy.Pragmatic,
    );
    const hasWrongEnding = !namespace.endsWith("#") && !namespace.endsWith("/");

    if (!isKnownNamespace && hasIriViolation) {
        violations.push("must be a valid input or IRI");
    } else if (!isKnownNamespace && hasWrongEnding) {
        violations.push('must end with "#" or "/"');
    }

    if (
        ReactiveLabel?.getPlainObject() === "Class" &&
        namespace === RDFS_NAMESPACE_URI &&
        ReactiveStereotypes?.getPlainObject().includes(ENUMERATION_STEREOTYPE)
    ) {
        violations.push(
            'enumeration called "Class" cannot be in namespace rdfs',
        );
    }
    return violations;
}

export function isInvalidMultiplicityLowerBound(lowerBound, upperBound) {
    const violations = [];
    if (lowerBound < 0) {
        violations.push("must be greater than or equal to 0");
    }
    if (upperBound !== null && lowerBound > upperBound) {
        violations.push("must be less than or equal to upper bound");
    }
    if (lowerBound !== Math.floor(lowerBound)) {
        violations.push("must be an integer");
    }
    return violations;
}

export function isInvalidMultiplicityUpperBound(upperBound, lowerBound) {
    const violations = [];
    if (!upperBound) {
        // not set means unbounded
        return violations;
    }
    if (upperBound < 1) {
        violations.push("must be greater than or equal to 0");
    }
    if (upperBound < lowerBound) {
        violations.push("must be greater than or equal to lower bound");
    }
    if (upperBound !== Math.floor(upperBound)) {
        violations.push("must be an integer");
    }
    return violations;
}

export function isInvalidDatatypeUri(uri, compareDatatypes) {
    const violations = isNotEmptyValidation(uri);
    if (violations.length > 0) return violations;
    violations.push(...hasNoSpaces(uri));
    if (violations.length > 0) return violations;
    if (
        violations.length === 0 &&
        !compareDatatypes.some(
            datatype => datatype.prefix + datatype.label === uri,
        )
    ) {
        violations.push("must be a valid input");
    }

    return violations;
}

export function isInvalidTarget(target) {
    const violations = isNotEmptyValidation(target);

    if (violations.length === 0 && validateUuid(target)) {
        violations.push("must be a valid input");
    }

    return violations;
}

export function isInvalidStereotype(
    stereotype,
    existingStereotypes,
    reactiveNamespace,
    reactiveLabel,
) {
    const violations = hasNoSpaces(stereotype);
    if (violations.length > 0) return violations;
    if (!stereotype || stereotype.trim() === "") {
        violations.push("must not be empty");
    }
    if (
        stereotype !== CONCRETE_STEREOTYPE &&
        existingStereotypes.filter(s => s.equals(stereotype)).length > 1
    ) {
        violations.push("must be unique");
    }
    if (
        stereotype === ENUMERATION_STEREOTYPE &&
        reactiveLabel?.value === "Class" &&
        reactiveNamespace?.getPlainObject() === RDFS_NAMESPACE_URI
    ) {
        untrack(() =>
            toastStore.warning(
                "rdfs:Class cannot be an enum",
                "This is a known limitation",
            ),
        );
        violations.push("Cannot transform rdfs:Class into an enum");
    }
    return violations;
}

/**
 * Flags a stereotype that the user has manually set to the concrete URI. The
 * concrete stereotype is managed exclusively through the "Abstract" checkbox,
 * so it must not be entered as a regular stereotype. Only modified entries are
 * flagged, so a class loaded with a persisted concrete stereotype (which is
 * surfaced via the checkbox and hidden from the list) stays valid.
 * @param {string} stereotype - the current stereotype value
 * @param {boolean} isModified - whether the entry differs from its saved value
 * @returns {string[]} the violations
 */
export function isManuallyEnteredConcreteStereotype(stereotype, isModified) {
    if (isModified && stereotype === CONCRETE_STEREOTYPE) {
        return ['use the "Abstract" checkbox to mark a class as concrete'];
    }
    return [];
}

export function isNotEmptyValidation(value) {
    const violations = [];
    if (!value || value.trim() === "") {
        violations.push("must not be empty");
    }
    return violations;
}

export function hasUniqueLabel(label, reactiveObjectsArray) {
    const violations = [];
    if (
        reactiveObjectsArray.filter(obj => obj.label.value === label).length > 1
    ) {
        violations.push("must be unique");
    }
    return violations;
}

export function hasUniqueIRI(label, namespace, compareArray) {
    const violations = [];
    if (typeof namespace === "string" && namespace.trim() !== "") {
        if (
            compareArray &&
            compareArray.filter(
                c => c.label.value === label && c.namespace.value === namespace,
            ).length > 1
        ) {
            violations.push("must be unique");
        }
    }
    return violations;
}

export function isInvalidNamespaceIri(iri) {
    const violations = hasNoSpaces(iri);
    if (violations.length > 0) return violations;
    if (!iri || iri.trim() === "") {
        violations.push("must not be empty");
    }

    const hasViolation = validateIri(iri, IriValidationStrategy.Pragmatic);
    if (hasViolation) {
        violations.push("must be a valid IRI");
    }

    if (!iri?.endsWith("#") && !iri?.endsWith("/")) {
        violations.push('must end with "#" or "/"');
    }
    return violations;
}

export function isInvalidIri(iri) {
    const violations = isNotEmptyValidation(iri);
    if (violations.length > 0) return violations;
    violations.push(...hasNoSpaces(iri));
    if (validateIri(iri, IriValidationStrategy.Pragmatic)) {
        violations.push("must be a valid IRI");
    }
    return violations;
}

export function isInvalidOntologyValue(value, isIri) {
    const violations = isNotEmptyValidation(value);
    if (
        violations.length === 0 &&
        isIri &&
        validateIri(value, IriValidationStrategy.Pragmatic)
    ) {
        violations.push("must be a valid IRI");
    }
    return violations;
}

export function isInvalidNamespacePrefix(prefix) {
    const violations = [];
    if (!prefix) prefix = "";
    const normalizedNsPrefix = prefix.endsWith(":")
        ? prefix.slice(0, -1)
        : prefix;
    if (normalizedNsPrefix.length === 0) {
        return violations;
    }
    const violationsFromNcName = getNCNameViolations(normalizedNsPrefix);
    if (violationsFromNcName.length > 0) {
        const formattedViolations = violationsFromNcName
            .map(v => `'${v}'`)
            .join(", ");

        violations.push(
            "must not contain invalid characters: " + formattedViolations,
        );
    }
    return violations;
}

export function namespacePrefixesAreUnique(prefix, reactiveNamespacesArray) {
    const violations = [];

    const normalize = p => (p || "").replace(/:$/, "");

    const normalizedPrefix = normalize(prefix);

    const matches = reactiveNamespacesArray.filter(
        namespace => normalize(namespace.prefix.value) === normalizedPrefix,
    );

    if (matches.length > 1) {
        violations.push("must be unique");
    }

    return violations;
}

export function isInvalidPackage(pack) {
    return isInvalidUuid(pack);
}

/**
 * A superclass that is only referenced by this schema instead of being defined
 * in it is identified by its uri, so both a uuid and an iri are accepted.
 */
export function isInvalidSuperClass(superClass) {
    if (
        typeof superClass === "string" &&
        !validateIri(superClass, IriValidationStrategy.Pragmatic)
    ) {
        return [];
    }
    return isInvalidUuid(superClass);
}

export function hasNoSpaces(text) {
    const violations = [];
    if (text && /\s/.test(text)) {
        violations.push("must have no spaces");
    }
    return violations;
}

/**
 * Validates the corner rounding factor entered as free text.
 * The value is a percentage in [0, 100]. Two kinds of violations are possible:
 *  - the input is not a number at all (invalid format)
 *  - the number lies outside the allowed [0, 100] range (out of boundaries)
 * @param {string|number} value - the raw input value
 * @returns {string[]} the violations
 */
export function isInvalidCornerRoundingFactor(value) {
    return isInvalidRangeValue(value, 0, 100);
}

/**
 * Checks a value typed into a slider or another input for a number within bounds.
 *
 * @param value the typed value, a number or its text
 * @param {number} min the lower bound
 * @param {number} max the upper bound
 * @returns {string[]} the violations, empty if the value is valid
 */
export function isInvalidRangeValue(value, min, max) {
    const raw = typeof value === "number" ? String(value) : (value ?? "");
    if (raw.trim() === "") {
        return ["must not be empty"];
    }
    const parsed = Number(raw);
    if (Number.isNaN(parsed)) {
        return ["must be a number"];
    }
    if (parsed < min || parsed > max) {
        return [`must be between ${min} and ${max}`];
    }
    return [];
}

/**
 * Checks the clone URL of a Git repository: an https or http URL with a host, without a query or
 * fragment, and without credentials, which belong into the token field instead. The scheme has to be followed by "//", which the URL parser of the browser would
 * not insist on, but the backend does.
 *
 * @param {string} url the URL as entered
 * @returns {string[]} the violations, empty if the URL is valid
 */
export function isInvalidGitRepositoryUrl(url) {
    const trimmed = url?.trim() ?? "";
    if (trimmed === "") {
        return ["must not be empty"];
    }
    if (!/^https?:\/\//i.test(trimmed)) {
        return ["must be an https:// or http:// URL"];
    }
    let parsed;
    try {
        parsed = new URL(trimmed);
    } catch {
        return ["must be an https:// or http:// URL"];
    }
    if (!["https:", "http:"].includes(parsed.protocol) || !parsed.hostname) {
        return ["must be an https:// or http:// URL"];
    }
    if (parsed.username || parsed.password) {
        return [
            "must not contain a user name or token, enter the token in the Token field",
        ];
    }
    if (/[?#]/.test(trimmed)) {
        return ["must not contain a query or fragment"];
    }
    return [];
}
