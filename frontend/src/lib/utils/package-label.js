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

import { userSettings } from "$lib/userSettings.svelte.js";

export const PACKAGE_LABEL_PREFIX = "Package_";

export function getPackageDisplayLabel(label) {
    if (typeof label !== "string" || label === "default") {
        return label;
    }
    if (!userSettings.get("showPackagePrefix", false)) {
        if (
            label.startsWith(PACKAGE_LABEL_PREFIX) &&
            label.length > PACKAGE_LABEL_PREFIX.length
        ) {
            return label.slice(PACKAGE_LABEL_PREFIX.length);
        }
    }
    return label;
}

/**
 * Returns the label with the package prefix in front, unless it already starts with it.
 *
 * @param {string} label the label as entered
 * @returns {string} the label as stored
 */
export function withPackageLabelPrefix(label) {
    if (typeof label !== "string" || label.startsWith(PACKAGE_LABEL_PREFIX)) {
        return label;
    }
    return PACKAGE_LABEL_PREFIX + label;
}

export function restorePackageLabelPrefix(label, originalLabel) {
    if (typeof label !== "string") {
        return label;
    }
    if (
        typeof originalLabel !== "string" ||
        !originalLabel.startsWith(PACKAGE_LABEL_PREFIX) ||
        originalLabel.length <= PACKAGE_LABEL_PREFIX.length ||
        label.startsWith(PACKAGE_LABEL_PREFIX)
    ) {
        return label;
    }
    return PACKAGE_LABEL_PREFIX + label;
}
