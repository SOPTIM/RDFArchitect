/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

import { ReactiveObjectsArrayWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-objects-array-wrapper.svelte.js";
import { ReactiveValueWrapper } from "$lib/models/reactive/reactive-wrappers/reactive-value-wrapper.svelte.js";

/**
 * Remembers the current values of a reactive object, for example when they are sent to the backend.
 * @param {Object} object - The reactive object
 * @returns {function(): void} Makes the remembered values the saved ones. Values entered since then stay as unsaved changes.
 */
export function rememberSentValues(object) {
    const saves = collectSaves(object);
    return () => saves.forEach(save => save());
}

function collectSaves(object) {
    if (object instanceof ReactiveValueWrapper) {
        const { value, backup } = object;
        return [
            () => {
                // A dialog may have saved a newer value meanwhile.
                if (object.backup === backup) object.backup = value;
            },
        ];
    }
    if (object instanceof ReactiveObjectsArrayWrapper) {
        const values = [...object.values];
        return [
            ...values.flatMap(collectSaves),
            () => (object.backup = [...values]),
        ];
    }
    return object && typeof object === "object"
        ? Object.values(object).flatMap(collectSaves)
        : [];
}
