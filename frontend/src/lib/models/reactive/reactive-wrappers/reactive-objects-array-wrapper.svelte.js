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

export class ReactiveObjectsArrayWrapper {
    /**
     * @template T
     * @param {T[] | ReactiveObjectsArrayWrapper} values - The initial array of values to be wrapped, or a wrapper whose entries are copied. Each value must implement isModified, isInvalid, and reset()
     * @param EntryClass - A Class implementing .equals(other), .reset(), save(), .isModified and .isValid
     * @param {function} initializeEntryClassValidationChecks - Optional custom initialization function for the EntryClass's violation checks
     */
    constructor(
        values,
        EntryClass,
        initializeEntryClassValidationChecks = () => {},
    ) {
        if (values instanceof ReactiveObjectsArrayWrapper) {
            values = values.values;
        }
        this.#EntryClass = EntryClass;
        this.backup = values.map(value => new EntryClass(value));
        this.values = [...this.backup];
        this.#entryClassViolationChecksInit = (entry, allEntries) => {
            initializeEntryClassValidationChecks?.(entry, allEntries);
        };
        for (const entry of this.values) {
            this.#entryClassViolationChecksInit(entry, this.values);
        }
    }

    #EntryClass;

    #entryClassViolationChecksInit;

    backup = $state();

    values = $state();

    // noinspection JSUnresolvedFunction
    /**
     * Indicates whether this array has changes compared to its initial values
     * @type {boolean}
     */
    isModified = $derived.by(() => {
        if (this.values.length !== this.backup.length) {
            // Length has changed -> entry was added or removed
            return true;
        }
        for (const backupEntry of this.backup) {
            if (backupEntry.isModified) {
                // one of the original entries has changes
                return true;
            }
            if (!this.values.some(entry => entry.equals(backupEntry))) {
                // one of the original entries is missing (accounts for possible new entry that is equal to the old one (but a different instance))
                return true;
            }
        }
        return false;
    });

    // noinspection JSUnresolvedFunction
    /**
     * Indicates whether all entries in the array are valid
     * @type {boolean}
     */
    isValid = $derived.by(() => !this.values.some(entry => !entry.isValid));

    /**
     * The saved entries marked for removal. They are not part of {@link values}, so validation and
     * saving leave them out.
     * @type {Array<*>}
     */
    #removed = $state([]);

    /**
     * All entries in display order. An entry marked for removal is shown before the saved entry
     * that followed it.
     * @type {Array<*>}
     */
    entries = $derived.by(() => {
        const all = [...this.values];
        let next = all.findLastIndex(entry => this.backup.includes(entry)) + 1;
        for (const entry of this.backup.toReversed()) {
            const index = all.indexOf(entry);
            if (index >= 0) {
                next = index;
            } else if (this.#removed.includes(entry)) {
                all.splice(next, 0, entry);
            }
        }
        return all;
    });

    /**
     * Marks a saved entry for removal, so it stays visible until the next save and can be
     * restored. Removes an entry that was added since the last save right away.
     * @param entry - The entry to remove
     */
    markForRemoval(entry) {
        this.remove(entry, true);
        if (this.backup.includes(entry)) {
            this.#removed.push(entry);
        }
    }

    /**
     * Indicates whether an entry is marked for removal
     * @param entry - The entry to check
     * @returns {boolean} True if the entry is marked for removal
     */
    isMarkedForRemoval(entry) {
        return this.#removed.includes(entry);
    }

    /**
     * Restores an entry marked for removal at its former position
     * @param entry - The entry to restore
     */
    restore(entry) {
        const order = this.entries;
        this.#removed = this.#removed.filter(removed => removed !== entry);
        const restored = order.filter(
            candidate => candidate === entry || this.values.includes(candidate),
        );
        this.values.length = 0;
        this.values.push(...restored);
    }

    /**
     * Checks whether the array contains a specific value
     * @param value
     * @returns {boolean}
     */
    contains(value) {
        return this.values.some(v => v.equals(value));
    }

    /**
     * Adds a value to the end of the array
     * @param value - The value to be added
     */
    append(value) {
        const newEntry = new this.#EntryClass(value);
        this.values.push(newEntry);
        this.#entryClassViolationChecksInit(newEntry, this.values);
    }

    /**
     * Adds a value without wrapping into a new class to the end of the array
     * @param value - The value to be added
     */
    appendClass(value) {
        this.values.push(value);
        this.#entryClassViolationChecksInit(value, this.values);
    }

    /**
     * Adds a value to the beginning of the array
     * @param value - The value to be added
     */
    prepend(value) {
        const newEntry = new this.#EntryClass(value);
        this.values.unshift(newEntry);
        this.#entryClassViolationChecksInit(newEntry, this.values);
    }

    /**
     * Removes a value from the array
     * @param value - The value to be removed
     * @param {boolean} removeExactMatch - If true, removes the exact instance; if false, removes by equality check
     */
    remove(value, removeExactMatch = false) {
        const filtered = this.values.filter(v =>
            removeExactMatch ? v !== value : !v.equals(value),
        );
        this.values.length = 0;
        this.values.push(...filtered);
    }

    /**
     * Resets the array to its initial values
     */
    reset() {
        for (const entry of this.backup) {
            entry.reset();
        }
        this.values.length = 0;
        this.values.push(...this.backup);
        this.#removed = [];
    }

    /**
     * Applies changes made to the array and its entries as the new baseline
     */
    save() {
        for (const entry of this.values) {
            entry.save();
        }
        this.backup.length = 0;
        this.backup.push(...this.values);
        this.#removed = [];
    }

    getPlainObject() {
        return this.values.map(entry => entry.getPlainObject());
    }
}
