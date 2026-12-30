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

import { Class } from "$lib/models/dto/index.ts";
import { ReactiveAssociation } from "$lib/models/reactive/models/reactive-association.svelte.js";
import { ReactiveAttribute } from "$lib/models/reactive/models/reactive-attribute.svelte.js";
import { ReactiveClass } from "$lib/models/reactive/models/reactive-class.svelte.js";
import { ReactiveEnumEntry } from "$lib/models/reactive/models/reactive-enum-entry.svelte.js";
import { withColon } from "$lib/utils/namespace.js";

/**
 * A class can be derived from a class the schema does not contain, for example after pasting
 * without copying the super class along. It has no entry in the class list, so a stand-in
 * identified by its uri is returned instead - without it the editor would neither show the
 * inheritance nor keep it when the class is saved.
 *
 * @param {Array} classes - The classes of the schema
 * @param {Object} classDto - The class data transfer object from the API
 * @returns {Object|null} The super class of the class, or null if it has none
 */
export function findSuperClass(classes, classDto) {
    const superClass = classDto?.superClass;
    if (!superClass) {
        return null;
    }
    const uri = superClass.prefix + superClass.label;
    return (
        classes.find(cls => cls.prefix + cls.label === uri) ??
        new Class({
            uuid: uri,
            prefix: superClass.prefix,
            label: superClass.label,
        })
    );
}

/**
 * Maps a class DTO to a ReactiveClass instance
 * @param {Object} classDto - The class data transfer object from the API
 * @param {Array} context - Mixed context data required for resolving references (e.g. classes, namespaces, etc.)
 * @param {function} getClassByUuid - A function that returns the class with the given uuid
 * @returns {ReactiveClass} The reactive class instance
 */
export function mapClassDtoToReactiveClass(classDto, context, getClassByUuid) {
    const superClass = findSuperClass(context.classes, classDto);
    const superClassUUID = superClass ? superClass.uuid : null;
    const attributes = mapAttributeDtoListToReactiveAttributeList(
        classDto.attributes,
    );
    const associations = mapAssociationDtoListToReactiveAssociationList(
        classDto.associationPairs,
        context.classes,
        classDto.uuid,
    );

    const enumEntries = mapEnumEntryListToReactiveEnumEntryList(
        classDto.enumEntries,
    );
    return new ReactiveClass(
        classDto.uuid,
        classDto.prefix,
        classDto.label,
        classDto.package?.uuid,
        superClassUUID,
        classDto.comment,
        classDto.stereotypes,
        attributes,
        associations,
        enumEntries,
        getClassByUuid,
        context,
        classDto.furtherSuperClasses,
    );
}

export function mapSuperClassesToInherited(rootSuperClass, classes = []) {
    const flat = [];
    const visited = new Set();
    let node = rootSuperClass;
    while (node && !(node.uuid != null && visited.has(node.uuid))) {
        if (node.uuid != null) {
            visited.add(node.uuid);
        }
        flat.push(node);
        node = node.superClass;
    }
    flat.reverse();

    const toGroup = node => ({
        sourceClassUuid: node.uuid,
        sourceClassPrefix: node.prefix,
        sourceClassLabel: node.label,
    });

    const attributeGroups = flat
        .filter(node => (node.attributes ?? []).length > 0)
        .map(node => ({
            ...toGroup(node),
            attributes: node.attributes.map(
                attr =>
                    new ReactiveAttribute(
                        mapAttributeDtoToReactiveAttribute(attr),
                    ),
            ),
        }));

    const associationGroups = flat
        .filter(node => (node.associationPairs ?? []).length > 0)
        .map(node => ({
            ...toGroup(node),
            associations: node.associationPairs.map(
                association =>
                    new ReactiveAssociation(
                        mapAssociationDtoToReactiveAssociation(
                            association,
                            classes,
                            node.uuid,
                        ),
                    ),
            ),
        }));

    const enumEntryGroups = flat
        .filter(node => (node.enumEntries ?? []).length > 0)
        .map(node => ({
            ...toGroup(node),
            enumEntries: node.enumEntries.map(
                entry =>
                    new ReactiveEnumEntry(
                        mapEnumEntryDtoToReactiveEnumEntry(entry),
                    ),
            ),
        }));

    return { attributeGroups, associationGroups, enumEntryGroups };
}

/**
 * Maps an array of attribute DTOs to an array of reactive attributes
 * @param {Array<Object>} attributes - Array of attribute DTOs
 * @returns {Array<ReactiveAttribute>} Array of reactive attribute objects
 */
function mapAttributeDtoListToReactiveAttributeList(attributes) {
    return attributes.map(attr => mapAttributeDtoToReactiveAttribute(attr));
}

/**
 * Maps a single attribute DTO to a reactive attribute object
 * @param {Object} attributeDto - The attribute data transfer object
 * @returns {ReactiveAttribute} The reactive attribute object with parsed properties
 */
function mapAttributeDtoToReactiveAttribute(attributeDto) {
    const multiplicity = parseMultiplicity(attributeDto.multiplicity);
    const datatypeUri =
        attributeDto.dataType.prefix + attributeDto.dataType.label;
    return {
        uuid: attributeDto.uuid,
        label: attributeDto.label,
        namespace: attributeDto.prefix,
        datatype: datatypeUri,
        multiplicityLowerBound: multiplicity.lowerBound,
        multiplicityUpperBound: multiplicity.upperBound,
        isDerived: attributeDto.isDerived,
        comment: attributeDto.comment,
        fixedValue: attributeDto.fixedValue,
        defaultValue: attributeDto.defaultValue,
        stereotypes: attributeDto.stereotypes,
    };
}

/**
 * Maps an array of association pair DTOs to an array of reactive associations
 * @param {Array<Object>} associationPairs - Array of association pair DTOs
 * @param {Array} classes - Array of existing classes for resolving references
 * @param {string} classUuid - The uuid of the class the associations belong to
 * @returns {Array<ReactiveAssociation>} Array of reactive association objects
 */
function mapAssociationDtoListToReactiveAssociationList(
    associationPairs,
    classes,
    classUuid,
) {
    return associationPairs.map(association =>
        mapAssociationDtoToReactiveAssociation(association, classes, classUuid),
    );
}

/**
 * Maps a single association DTO to a reactive association object
 * @param {Object} associationDto - The association data transfer object containing 'from' and 'to' properties
 * @param {Array} classes - Array of existing classes for resolving the target UUID
 * @param {string} classUuid - The uuid of the class the association belongs to
 * @returns {ReactiveAssociation} The reactive association object with parsed properties and inverse
 */
function mapAssociationDtoToReactiveAssociation(
    associationDto,
    classes,
    classUuid,
) {
    const fromMultiplicity = parseMultiplicity(
        associationDto.from.multiplicity,
    );
    const toMultiplicity = parseMultiplicity(associationDto.to.multiplicity);
    const isSelfAssociation =
        associationDto.to.domain === associationDto.from.domain;
    const targetUuid = isSelfAssociation
        ? classUuid
        : classes.find(
              cls => cls.prefix + cls.label === associationDto.to.domain,
          )?.uuid;
    return {
        uuid: associationDto.from.uuid,
        label: associationDto.from.label,
        namespace: associationDto.from.prefix,
        domain: classUuid,
        target: targetUuid,
        multiplicityLowerBound: fromMultiplicity.lowerBound,
        multiplicityUpperBound: fromMultiplicity.upperBound,
        comment: associationDto.from.comment,
        isUsed: associationDto.from.associationUsed,
        inverse: {
            uuid: associationDto.to.uuid,
            label: associationDto.to.label,
            namespace: associationDto.to.prefix,
            multiplicityLowerBound: toMultiplicity.lowerBound,
            multiplicityUpperBound: toMultiplicity.upperBound,
            comment: associationDto.to.comment,
            isUsed: associationDto.to.associationUsed,
        },
    };
}

/**
 * Maps an array of enum entry DTOs to an array of reactive enum entries
 * @param {Array<Object>} enumEntries - Array of enum entry DTOs
 * @returns {Array<ReactiveNamespace>} Array of reactive enum entry objects
 */
function mapEnumEntryListToReactiveEnumEntryList(enumEntries) {
    return enumEntries.map(entry => mapEnumEntryDtoToReactiveEnumEntry(entry));
}

/**
 * Maps a single enum entry DTO to a reactive enum entry object
 * @param {Object} enumEntryDto - The enum entry data transfer object
 * @returns {ReactiveNamespace} The reactive enum entry object with parsed properties
 */
function mapEnumEntryDtoToReactiveEnumEntry(enumEntryDto) {
    return {
        uuid: enumEntryDto.uuid,
        label: enumEntryDto.label,
        namespace: enumEntryDto.prefix,
        comment: enumEntryDto.comment,
        stereotype: enumEntryDto.stereotype,
    };
}

/**
 * Maps a namespace DTO to a reactive namespace object
 * @param namespaceDto - The namespace data transfer object from the API
 * @returns {{iri: string, prefix: string}} The reactive namespace object, with the prefix ending in a colon
 */
export function mapNamespaceDtoToReactiveNamespace(namespaceDto) {
    return {
        iri: namespaceDto.uri,
        prefix: withColon(namespaceDto.prefix),
    };
}

/**
 * Parses a multiplicity string into lower and upper bounds
 * @param {string} multiplicityString - The multiplicity string (e.g., "M:1..5", "M:*", "M:1")
 * @returns {{lowerBound: number, upperBound: number|null}} Object containing the parsed bounds
 * @example
 * parseMultiplicity("M:1..5") // { lowerBound: 1, upperBound: 5 }
 * parseMultiplicity("M:*")    // { lowerBound: 0, upperBound: null }
 * parseMultiplicity("M:1")    // { lowerBound: 1, upperBound: 1 }
 */
function parseMultiplicity(multiplicityString) {
    if (!multiplicityString) {
        return { lowerBound: null, upperBound: null };
    }

    const trimmed = multiplicityString.replace("M:", "");
    const parts = trimmed.split("..");

    const isFirstPartNumber = /^\d+$/.test(parts[0]);
    let lowerBound;
    let upperBound;
    if (parts.length === 1) {
        // Format: "5" or "*"/"n"
        if (isFirstPartNumber) {
            // Format: "5"
            lowerBound = Number.parseInt(parts[0]);
            upperBound = lowerBound;
            return { lowerBound, upperBound };
        }
        // Format: "*"/"n"
        return { lowerBound: 0, upperBound: null };
    }
    // Format: "1..5" or "1..*"
    if (isFirstPartNumber) {
        lowerBound = Number.parseInt(parts[0]);
    } else {
        // invalid format, log error and set default
        console.error(
            `Invalid multiplicity format: "${multiplicityString}". Expected number before "..", got "${parts[0]}"`,
        );
        lowerBound = 0;
    }
    const isSecondPartNumber = /^\d+$/.test(parts[1]);
    upperBound = isSecondPartNumber ? Number.parseInt(parts[1]) : null;

    return { lowerBound, upperBound };
}
