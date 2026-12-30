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

import { ReactiveAssociation } from "$lib/models/reactive/models/reactive-association.svelte.js";
import { ReactiveAttribute } from "$lib/models/reactive/models/reactive-attribute.svelte.js";
import { ReactiveEnumEntry } from "$lib/models/reactive/models/reactive-enum-entry.svelte.js";
import { ReactiveObjectsArrayWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-objects-array-wrapper.svelte.js";
import { ReactiveValueWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-value-wrapper.svelte.js";
import {
    hasUniqueIRI,
    hasUniqueLabel,
    isInvalidAssociationLabel,
    isInvalidInverseAssociationLabel,
    isInvalidClassLabel,
    isInvalidNamespace,
    isInvalidStereotype,
    isManuallyEnteredConcreteStereotype,
    isInvalidUuid,
    isInvalidPackage,
    isInvalidSuperClass,
    isInvalidDatatypeUri,
} from "$lib/models/reactive/validity-rules/validityFunctions.js";

function initializeStereotypeViolationChecks(
    stereotype,
    stereotypesArray,
    reactiveNamespace,
    reactiveLabel,
) {
    stereotype.violationChecks.push(
        value =>
            isInvalidStereotype(
                value,
                stereotypesArray,
                reactiveNamespace,
                reactiveLabel,
            ),
        value =>
            isManuallyEnteredConcreteStereotype(value, stereotype.isModified),
    );
}

function initializeAttributeViolationChecks(
    attribute,
    attributesArray,
    namespaces,
    datatypes,
) {
    attribute.label.violationChecks.push(label =>
        hasUniqueIRI(label, attribute.namespace.value, attributesArray),
    );

    attribute.namespace.violationChecks.push(namespace =>
        isInvalidNamespace(namespace, namespaces),
    );

    attribute.datatype.violationChecks.push(datatype =>
        isInvalidDatatypeUri(datatype, datatypes),
    );
}

function initializeAssociationViolationChecks(
    association,
    associationsArray,
    getClassByUuid,
    compareNamespaces,
) {
    association.label.violationChecks.push(() =>
        isInvalidAssociationLabel(association, associationsArray),
    );
    association.inverse.label.violationChecks.push(() =>
        isInvalidInverseAssociationLabel(association, getClassByUuid),
    );
    association.namespace.violationChecks.push(namespace =>
        isInvalidNamespace(namespace, compareNamespaces),
    );
    association.inverse.namespace.violationChecks.push(namespace =>
        isInvalidNamespace(namespace, compareNamespaces),
    );
}

function initializeEnumEntryViolationChecks(
    enumEntry,
    enumEntriesArray,
    namespaces,
) {
    enumEntry.label.violationChecks.push(label =>
        hasUniqueLabel(label, enumEntriesArray),
    );

    enumEntry.namespace.violationChecks.push(namespace =>
        isInvalidNamespace(namespace, namespaces),
    );
}

export class ReactiveClass {
    constructor(
        uuid = null,
        namespace = "",
        label = "",
        pack = null,
        superClass = null,
        comment = null,
        stereotypes = [],
        attributes = [],
        associations = [],
        enumEntries = [],
        getClassByUuid = () => undefined,
        context = [],
        furtherSuperClasses = [],
    ) {
        let compareClasses = context.classes.filter(c => c.uuid !== uuid);
        this.uuid = new ReactiveValueWrapper(uuid, isInvalidUuid);
        this.namespace = new ReactiveValueWrapper(namespace, namespace =>
            isInvalidNamespace(
                namespace,
                context.namespaces,
                this.label,
                this.stereotypes,
            ),
        );
        this.label = new ReactiveValueWrapper(label, label =>
            isInvalidClassLabel(
                label,
                this.namespace,
                compareClasses,
                this.stereotypes,
            ),
        );

        this.package = new ReactiveValueWrapper(pack, isInvalidPackage);
        this.superClass = new ReactiveValueWrapper(
            superClass,
            isInvalidSuperClass,
        );
        this.furtherSuperClasses = furtherSuperClasses;
        this.comment = new ReactiveValueWrapper(comment);
        this.stereotypes = new ReactiveObjectsArrayWrapper(
            stereotypes,
            ReactiveValueWrapper,
            (stereotype, stereotypesArray) =>
                initializeStereotypeViolationChecks(
                    stereotype,
                    stereotypesArray,
                    this.namespace,
                    this.label,
                ),
        );
        this.attributes = new ReactiveObjectsArrayWrapper(
            attributes,
            ReactiveAttribute,
            (attribute, attributesArray) =>
                initializeAttributeViolationChecks(
                    attribute,
                    attributesArray,
                    context.namespaces,
                    context.datatypes,
                ),
        );
        this.associations = new ReactiveObjectsArrayWrapper(
            associations,
            ReactiveAssociation,
            (association, associationsArray) =>
                initializeAssociationViolationChecks(
                    association,
                    associationsArray,
                    getClassByUuid,
                    context.namespaces,
                ),
        );
        this.enumEntries = new ReactiveObjectsArrayWrapper(
            enumEntries,
            ReactiveEnumEntry,
            (enumEntry, enumEntriesArray) =>
                initializeEnumEntryViolationChecks(
                    enumEntry,
                    enumEntriesArray,
                    context.namespaces,
                ),
        );
    }

    /**
     * The uuid of the class or null if the class is not yet persisted
     * @type {ReactiveValueWrapper<string | null>}
     */
    uuid;

    /**
     * The namespace of the class, if this value is not set the class is considered invalid
     * @type {ReactiveValueWrapper<string>}
     */
    namespace;

    /**
     * The label of the class
     * @type {ReactiveValueWrapper}
     */
    label;

    /**
     * The package this class belongs to or null if no package is assigned
     * @type {ReactiveValueWrapper<ReactiveClass | null>}
     */
    package;

    /**
     * The uuid of the superclass or null if no superclass is present
     * @type {ReactiveValueWrapper<string | null>}
     */
    superClass;

    /**
     * The superclasses besides the editable one, kept when the class is saved
     * @type {Array<{prefix: string, label: string}>}
     */
    furtherSuperClasses;

    /**
     * A comment describing the class null if no comment is present
     * @type {ReactiveValueWrapper<string | null>}
     */
    comment;

    /**
     * An array of stereotypes in string representation applied to the class
     * @type {ReactiveObjectsArrayWrapper<ReactiveValueWrapper<string>>}
     */
    stereotypes;

    /**
     * An array of attributes belonging to this class
     * @type {ReactiveObjectsArrayWrapper<ReactiveAttribute>}
     */
    attributes;

    /**
     * An array of associations belonging to this class
     * @type {ReactiveObjectsArrayWrapper<ReactiveAssociation>}
     */
    associations;

    /**
     * An array of enum entries belonging to this class
     * @type {ReactiveObjectsArrayWrapper<ReactiveEnumEntry>}
     */
    enumEntries;

    /**
     * Indicates whether this class has changes
     * @type {boolean}
     */
    isModified = $derived(
        this.uuid.isModified ||
            this.namespace.isModified ||
            this.label.isModified ||
            this.package.isModified ||
            this.superClass.isModified ||
            this.comment.isModified ||
            this.stereotypes.isModified ||
            this.attributes.isModified ||
            this.associations.isModified ||
            this.enumEntries.isModified,
    );

    /**
     * Indicates whether this class is valid
     * @type {boolean}
     */
    isValid = $derived(
        this.uuid.isValid &&
            this.namespace.isValid &&
            this.label.isValid &&
            this.package.isValid &&
            this.superClass.isValid &&
            this.comment.isValid &&
            this.stereotypes.isValid &&
            this.attributes.isValid &&
            this.associations.isValid &&
            this.enumEntries.isValid,
    );

    /**
     * Resets this class to its initial values
     */
    reset() {
        this.uuid.reset();
        this.namespace.reset();
        this.label.reset();
        this.package.reset();
        this.superClass.reset();
        this.comment.reset();
        this.stereotypes.reset();
        this.attributes.reset();
        this.associations.reset();
        this.enumEntries.reset();
    }

    /**
     * Saves the current values as the new initial values
     */
    save() {
        this.uuid.save();
        this.namespace.save();
        this.label.save();
        this.package.save();
        this.superClass.save();
        this.comment.save();
        this.stereotypes.save();
        this.attributes.save();
        this.associations.save();
        this.enumEntries.save();
    }

    /**
     * Checks if this class is equal to another class
     * @param {ReactiveClass} other - The other class to compare to
     * @returns {boolean} True if the classes are equal
     */
    equals(other) {
        return (
            !!other &&
            this.namespace.equals(other.namespace) &&
            this.label.equals(other.label) &&
            this.package.equals(other.package) &&
            this.superClass.equals(other.superClass) &&
            this.comment.equals(other.comment) &&
            this.stereotypes.equals(other.stereotypes) &&
            this.attributes.equals(other.attributes) &&
            this.associations.equals(other.associations) &&
            this.enumEntries.equals(other.enumEntries)
        );
    }

    /**
     * Converts this class to a plain object
     * @returns {Object} Plain object representation of this class
     */
    getPlainObject() {
        return {
            uuid: this.uuid.getPlainObject(),
            namespace: this.namespace.getPlainObject(),
            label: this.label.getPlainObject(),
            package: this.package.getPlainObject(),
            superClass: this.superClass.getPlainObject(),
            furtherSuperClasses: this.furtherSuperClasses,
            comment: this.comment.getPlainObject(),
            stereotypes: this.stereotypes.getPlainObject(),
            attributes: this.attributes.getPlainObject(),
            associations: this.associations.getPlainObject(),
            enumEntries: this.enumEntries.getPlainObject(),
        };
    }
}
