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

const CORE_PACKAGE_LABEL = "Package_Core";

/**
 * Lists the IRIs of the Core packages among the packages of a schema.
 *
 * @param {{internal?: Array<{prefix: string, label: string}>, external?: Array<{prefix: string, label: string}>}} packages the packages of the schema
 * @returns {string[]} the IRIs of the internal and external Core packages
 */
export function corePackageIris(packages) {
    return [...(packages?.internal ?? []), ...(packages?.external ?? [])]
        .filter(pkg => pkg.label === CORE_PACKAGE_LABEL)
        .map(pkg => (pkg.prefix ?? "") + pkg.label);
}
