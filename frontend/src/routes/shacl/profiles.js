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

import { listProfiles } from "$lib/api/generated/index.ts";

/** The most profiles named next to a schema. */
const MAX_TOKENS = 3;

/**
 * Reads the profiles that the PROF files of a workspace describe.
 *
 * @param {string} workspaceName the workspace
 * @returns {Promise<object[] | null>} the `ProfileDTO`s, or null if they could not be read
 */
export async function readProfiles(workspaceName) {
    const { data, error } = await listProfiles({ path: { workspaceName } });
    return error ? null : data;
}

/**
 * Names a schema with the profiles it belongs to, the first few if there are many.
 *
 * @param {string} schemaName the schema
 * @param {string[]} tokens the tokens of its profiles
 * @returns {string} such as "Equipment (EQ)"
 */
export function schemaWithTokens(schemaName, tokens) {
    const unique = [...new Set(tokens)];
    const shown = unique.slice(0, MAX_TOKENS);
    if (unique.length > MAX_TOKENS) {
        shown.push("…");
    }
    return `${schemaName} (${shown.join(", ")})`;
}

/**
 * Lists the schemas that belong to a profile, ordered by name.
 *
 * @param {object[]} profiles the `ProfileDTO`s of the workspace
 * @returns {{name: string, label: string}[]} the schemas, each labelled with its profiles
 */
export function profiledSchemas(profiles) {
    const names = new Set(profiles.flatMap(profile => profile.schemaNames));
    return [...names].sort().map(name => ({
        name,
        label: schemaWithTokens(
            name,
            profilesOf(profiles, name).map(profile => profile.token),
        ),
    }));
}

/**
 * Lists the files that the profiles of a schema name, each list ordered by name.
 *
 * @param {object[]} profiles the `ProfileDTO`s of the workspace
 * @param {string} schemaName the schema
 * @param {object[]} files the `ConstraintsFileDTO`s of the workspace, ordered by name
 * @returns {{applying: object[], missing: string[], notes: Map<string, string>}} the files, the
 *     names of the ones the workspace lacks, and the roles of a file by its id
 */
export function filesOfSchema(profiles, schemaName, files) {
    const missing = new Set();
    const roles = new Map();
    for (const file of profilesOf(profiles, schemaName).flatMap(
        profile => profile.files,
    )) {
        if (file.fileId) {
            const ofFile = roles.get(file.fileId) ?? new Set();
            file.roles.forEach(role => ofFile.add(role));
            roles.set(file.fileId, ofFile);
        } else {
            missing.add(file.name);
        }
    }
    return {
        applying: files.filter(file => roles.has(file.id)),
        missing: [...missing].sort(),
        notes: new Map(
            [...roles].map(([id, names]) => [id, [...names].sort().join(", ")]),
        ),
    };
}

/**
 * Lists the files that no profile of the workspace names. PROF files are left out.
 *
 * @param {object[]} profiles the `ProfileDTO`s of the workspace
 * @param {object[]} files the `ConstraintsFileDTO`s of the workspace
 * @returns {object[]} the files
 */
export function filesWithoutProfile(profiles, files) {
    const known = new Set(
        profiles.flatMap(profile => [
            profile.profFileId,
            ...profile.files.map(file => file.fileId),
        ]),
    );
    return files.filter(file => !known.has(file.id));
}

function profilesOf(profiles, schemaName) {
    return profiles.filter(profile => profile.schemaNames.includes(schemaName));
}
