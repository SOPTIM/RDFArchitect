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
import { getConstraintsVocabulary } from "$lib/api/generated/index.ts";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";
import { getXsdPrimitives } from "$lib/stores/xsdDatatypesStore.ts";
import { withColon } from "$lib/utils/namespace.js";

/**
 * Loads what completion and hover offer in the constraints files of a workspace: the terms of its
 * schemas, the SHACL vocabulary, the XSD datatypes and the workspace's prefixes.
 *
 * @param {string} workspaceName the workspace
 * @returns {Promise<import("$lib/monaco/turtleLanguageFeatures.js").LanguageContext>} the context
 * @throws {Error} if the vocabulary cannot be loaded
 */
export async function loadLanguageContext(workspaceName) {
    const [{ data, error }, namespaces, datatypes] = await Promise.all([
        getConstraintsVocabulary({ path: { workspaceName } }),
        workspaceStore.getNamespaces(workspaceName),
        getXsdPrimitives(),
    ]);
    if (error) {
        throw new Error(error.detail ?? "The vocabulary could not be loaded.");
    }
    const terms = [
        ...datatypes.map(({ prefix, suffix }) => ({
            iri: prefix + suffix,
            kind: "DATATYPE",
            schemas: [],
        })),
        ...data.terms.map(term => ({
            ...term,
            schemas: term.schemas.map(index => data.schemas[index]),
        })),
    ];
    return {
        terms: new Map(terms.map(term => [term.iri, term])),
        prefixes: namespaces.map(({ prefix, uri }) => ({
            prefix: withColon(prefix),
            uri,
        })),
    };
}
