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

import {
    getWorkspaceColors,
    updateWorkspaceColors,
} from "$lib/api/generated/index.ts";
import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import { renderOptions } from "$lib/renderOptions.svelte.js";
import {
    editorState,
    forceReloadTrigger,
    isMergedDiagramType,
    SINGLE_SCHEMA_DIAGRAM_TYPES,
} from "$lib/sharedState.svelte.js";
import { normalizeHex } from "$lib/utils/color.js";

/** Fallback colors for schemas that never got one assigned. */
const DEFAULT_COLORS = [
    "#2563eb",
    "#dc2626",
    "#16a34a",
    "#d97706",
    "#9333ea",
    "#0891b2",
    "#db2777",
    "#65a30d",
];

export const schemaColors = createSchemaColors();

function defaultColorFor(index) {
    return DEFAULT_COLORS[index % DEFAULT_COLORS.length];
}

function createSchemaColors() {
    let byWorkspace = $state({});
    const pendingLoads = new Map();

    async function load(workspaceName) {
        const { data, error } = await getWorkspaceColors({
            path: { workspaceName: workspaceName },
        });
        if (error) {
            console.error(
                `Failed to load schema colors for "${workspaceName}"`,
                error,
            );
            return {};
        }

        const stored = data.schemaColors ?? {};

        const resolved = {};
        const seeded = {};
        Object.keys(stored)
            .sort((a, b) => a.localeCompare(b))
            .forEach((schemaName, index) => {
                const existing = normalizeHex(stored[schemaName]);
                resolved[schemaName] = existing ?? defaultColorFor(index);
                if (!existing) {
                    seeded[schemaName] = resolved[schemaName];
                }
            });

        byWorkspace[workspaceName] = resolved;
        await put(workspaceName, seeded);
        return resolved;
    }

    function startLoad(workspaceName) {
        const running = load(workspaceName)
            .catch(err => {
                console.error(
                    `Error fetching schema colors for workspace "${workspaceName}"`,
                    err,
                );
                return {};
            })
            .finally(() => pendingLoads.delete(workspaceName));
        pendingLoads.set(workspaceName, running);
        return running;
    }

    return {
        get(workspaceName, schemaName) {
            return byWorkspace[workspaceName]?.[schemaName] ?? null;
        },

        reload(workspaceName) {
            if (!workspaceName) {
                return Promise.resolve({});
            }
            return pendingLoads.get(workspaceName) ?? startLoad(workspaceName);
        },

        async set(workspaceName, schemaName, color) {
            const hex = normalizeHex(color);
            if (!hex) {
                return false;
            }
            const previous = byWorkspace[workspaceName] ?? {};
            byWorkspace[workspaceName] = { ...previous, [schemaName]: hex };

            const saved = await put(workspaceName, { [schemaName]: hex });
            if (!saved) {
                byWorkspace[workspaceName] = previous;
                toastStore.error(
                    "Save failed",
                    `Could not save the color for "${schemaName}".`,
                );
                return false;
            }
            refreshIfSchemaColorsVisible();
            return true;
        },

        async replaceAll(workspaceName, colorsByGraph) {
            const previous = byWorkspace[workspaceName] ?? {};
            byWorkspace[workspaceName] = {
                ...previous,
                ...normalizeColors(colorsByGraph),
            };

            const saved = await put(workspaceName, colorsByGraph);
            if (!saved) {
                byWorkspace[workspaceName] = previous;
                toastStore.error(
                    "Save failed",
                    `Could not save the schema colors for "${workspaceName}".`,
                );
                return false;
            }
            refreshIfSchemaColorsVisible();
            return true;
        },
    };
}

function normalizeColors(colorsByGraph) {
    return Object.fromEntries(
        Object.entries(colorsByGraph)
            .map(([schemaName, color]) => [schemaName, normalizeHex(color)])
            .filter(([, color]) => color !== null),
    );
}

/**
 * The colors are rendered server-side, so a reload is pointless - and
 * disruptive, since it rebuilds the navigation - unless the diagram on
 * screen actually shows them. A merged diagram always does, a single-schema
 * one only while it merges the other schemas in.
 */
function refreshIfSchemaColorsVisible() {
    const diagramType = editorState.selectedDiagram.getProperty("type");
    const showsSchemaColors =
        isMergedDiagramType(diagramType) ||
        (SINGLE_SCHEMA_DIAGRAM_TYPES.includes(diagramType) &&
            renderOptions.get("includePropertiesFromOtherProfiles"));
    if (showsSchemaColors) {
        forceReloadTrigger.trigger();
    }
}

async function put(workspaceName, colorsByGraph) {
    const payload = normalizeColors(colorsByGraph);
    if (Object.keys(payload).length === 0) {
        return Object.keys(colorsByGraph).length === 0;
    }
    try {
        const { error } = await updateWorkspaceColors({
            path: { workspaceName: workspaceName },
            body: { schemaColors: payload },
        });
        if (error) {
            console.error(
                `Failed to save schema colors for "${workspaceName}"`,
            );
        }
        return !error;
    } catch (err) {
        console.error(
            `Failed to save schema colors for "${workspaceName}"`,
            err,
        );
        return false;
    }
}
