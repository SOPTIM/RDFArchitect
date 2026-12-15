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

import { Package } from "$lib/models/dto";
import { editorState, forceReloadTrigger } from "$lib/sharedState.svelte.js";
import { classStore } from "$lib/stores/classStore.ts";
import { crossProfileStore } from "$lib/stores/crossProfileStore.ts";
import { graphStore } from "$lib/stores/graphStore.ts";
import { packageStore } from "$lib/stores/packageStore.ts";

/**
 * Creates a package and selects it. A package on the IRI of an external package, or with the uuid
 * of an external package, turns that external package into a real one.
 *
 * @param {string} workspaceName the workspace of the schema
 * @param {string} schemaName the schema to create the package in
 * @param {{uuid?: string, prefix: string, label: string, comment?: string|null}} pkg uuid of an external package, namespace, label as stored, and comment
 * @returns {Promise<{error: unknown, data?: string}>} the uuid of the package, or the error
 */
export async function createPackageAndSelect(workspaceName, schemaName, pkg) {
    const result = await packageStore.savePackage(
        workspaceName,
        schemaName,
        new Package({
            uuid: pkg.uuid,
            prefix: pkg.prefix,
            label: pkg.label,
            comment: pkg.comment,
        }),
    );
    if (result.error) {
        return result;
    }

    // Classes that referenced an external package now belong to a real one.
    packageStore.invalidateGraph(workspaceName, schemaName);
    classStore.invalidateGraph(workspaceName, schemaName);
    crossProfileStore.invalidateWorkspace(workspaceName);
    graphStore.invalidateWorkspace(workspaceName);

    editorState.selectPackage(workspaceName, schemaName, result.data);
    forceReloadTrigger.trigger();
    return result;
}
