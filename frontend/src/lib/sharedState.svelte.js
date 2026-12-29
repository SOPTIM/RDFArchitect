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

import { writable } from "svelte/store";

/**
 * StateValuePair allows us to create a state with a value and a trigger,
 * we can subscribe to the trigger or alternatively subscribe to only value changes.
 * Every time the value is updated, the trigger is toggled.
 * The trigger can also be toggled manually.
 */

import { MultiSelectState } from "./multiSelectState.svelte.js";
import {
    SimpleTrigger,
    StateObjectPair,
    StateValuePair,
} from "./statePrimitives.svelte.js";

export {
    mergeSelections,
    toggleSelections,
} from "./multiSelectState.svelte.js";

/**
 * Defines the possible values that the type property of selectedDiagam can have.
 * @type {{CUSTOM_DIAGRAM: string, PACKAGE: string}}
 */
export const DiagramType = {
    CUSTOM_GRAPH_DIAGRAM: "customGraphDiagram",
    CUSTOM_WORKSPACE_DIAGRAM: "customWorkspaceDiagram",
    CROSS_PROFILE: "crossProfile",
    PACKAGE: "package",
};

export const ClassType = {
    SINGLE_CLASS: "singleClass",
    MERGED_CLASS: "mergedClass",
};

export const MERGED_DIAGRAM_TYPES = [
    DiagramType.CROSS_PROFILE,
    DiagramType.CUSTOM_WORKSPACE_DIAGRAM,
];

export const SINGLE_SCHEMA_DIAGRAM_TYPES = [
    DiagramType.PACKAGE,
    DiagramType.CUSTOM_GRAPH_DIAGRAM,
];

/**
 * Navigation levels, least to most specific. `activeSelectionKind` holds one to
 * mark the last-picked level (recency the nested fields can't express alone).
 */
export const SelectionLevel = {
    WORKSPACE: "workspace",
    GRAPH: "graph",
    PACKAGE: "package",
    DIAGRAM: "diagram",
    CLASS: "class",
    NONE: "none",
};

/**
 * The editorState object contains the state of the editor. Content might expand in the future.
 * @type {{
 *  selectedWorkspace: StateValuePair<string | null>,
 *  selectedGraph: StateValuePair<string | null>,
 *  selectedDiagram: StateObjectPair<Object | null>,
 *  selectedClassWorkspace: StateValuePair<string | null>,
 *  selectedClassGraph: StateValuePair<string | null>,
 *  selectedClass: StateObjectPair<Object | null>,
 *  focusedClassUUID: StateValuePair<string | null>,
 *  focusedProperty: StateObjectPair<Object | null>,
 *  selectedContext: StateValuePair<string | null>,
 *  mergedViewOriginGraph: StateValuePair<string | null>,
 *  classEditorSchema: StateObjectPair<Object | null>,
 *  openClassOccurrences: StateObjectPair<Object | null>,
 *  reset: () => void
 * }}
 */
export const editorState = {
    selectedWorkspace: new StateValuePair(),
    selectedGraph: new StateValuePair(),
    //can either be a package uuid or a custom diagram uuid
    selectedDiagram: new StateObjectPair({ type: null, id: null }),
    selectedClassWorkspace: new StateValuePair(),
    selectedClassGraph: new StateValuePair(),
    selectedClass: new StateObjectPair({ type: null, id: null }),
    focusedClassUUID: new StateValuePair(),
    // An attribute/association/enum entry the class editor should reveal once, then forget,
    // together with the class it is meant for.
    focusedProperty: new StateObjectPair({
        classUuid: null,
        propertyUuid: null,
    }),
    selectedContext: new StateValuePair(),
    // The level the user selected last; drives the nav highlight (see SelectionLevel).
    activeSelectionKind: new StateValuePair(),
    // The graph the user came from when entering the merged view; preselects the
    // matching source in the merged class editor.
    mergedViewOriginGraph: new StateValuePair(),
    // The schema the class editor shows for one class. Carries the class it was
    // picked for, so that it is ignored once another class is opened.
    classEditorSchema: new StateObjectPair({
        classUuid: null,
        schemaName: null,
    }),
    // The class the class editor has open, with the uuid it carries in every
    // schema that defines it and the one a merged diagram shows it under.
    openClassOccurrences: new StateObjectPair({
        workspaceName: null,
        activeSchemaName: null,
        mergedUuid: null,
        occurrences: [],
    }),
    // How often the open class got another address, for example with a renamed schema.
    openClassMoves: 0,

    reset() {
        this.selectedWorkspace.updateValue(null);
        this.selectedGraph.updateValue(null);
        this.selectedDiagram.updateValue({ type: null, id: null });
        this.selectedClassWorkspace.updateValue(null);
        this.selectedClassGraph.updateValue(null);
        this.selectedClass.updateValue({ type: null, id: null });
        this.focusedClassUUID.updateValue(null);
        this.clearFocusedProperty();
        this.selectedContext.updateValue(null);
        this.activeSelectionKind.updateValue(null);
        this.mergedViewOriginGraph.updateValue(null);
        this.clearClassEditorSchema();
        this.clearOpenClassOccurrences();
        multiSelectState.clear();
    },

    clearFocusedProperty() {
        this.focusedProperty.updateValue({
            classUuid: null,
            propertyUuid: null,
        });
    },

    clearClassEditorSchema() {
        this.classEditorSchema.updateValue({
            classUuid: null,
            schemaName: null,
        });
    },

    clearOpenClassOccurrences() {
        this.openClassOccurrences.updateValue({
            workspaceName: null,
            activeSchemaName: null,
            mergedUuid: null,
            occurrences: [],
        });
    },

    /** Snapshot of everything selected below the workspace level. */
    captureSelection() {
        return {
            graph: this.selectedGraph.getValue(),
            diagram: { ...(this.selectedDiagram.getValue() ?? {}) },
            classWorkspace: this.selectedClassWorkspace.getValue(),
            classGraph: this.selectedClassGraph.getValue(),
            selectedClass: { ...(this.selectedClass.getValue() ?? {}) },
            focusedClassUUID: this.focusedClassUUID.getValue(),
            context: this.selectedContext.getValue(),
            activeSelectionKind: this.activeSelectionKind.getValue(),
        };
    },

    /** Restores a snapshot taken by {@link captureSelection}. */
    applySelection(selection) {
        if (!selection) {
            return;
        }
        this.selectedGraph.updateValue(selection.graph ?? null);
        this.selectedDiagram.updateValue(
            selection.diagram ?? { type: null, id: null },
        );
        this.selectedClassWorkspace.updateValue(
            selection.classWorkspace ?? null,
        );
        this.selectedClassGraph.updateValue(selection.classGraph ?? null);
        this.selectedClass.updateValue(
            selection.selectedClass ?? { type: null, id: null },
        );
        this.focusedClassUUID.updateValue(selection.focusedClassUUID ?? null);
        this.selectedContext.updateValue(selection.context ?? null);
        this.activeSelectionKind.updateValue(
            selection.activeSelectionKind ?? null,
        );
    },

    /**
     * Remembers everything that is selected. What the class editor found out about the open class
     * is not part of it.
     *
     * @returns {() => void} selects it again
     */
    rememberSelection() {
        const values = [
            ...Object.values(this),
            multiSelectState.selectedClasses,
        ]
            .filter(
                entry =>
                    entry?.updateValue && entry !== this.openClassOccurrences,
            )
            .map(entry => [entry, entry.getValue()]);
        return () => values.forEach(([entry, v]) => entry.updateValue(v));
    },

    /**
     * Returns which class the class editor shows, and in which schema. A merged class follows the
     * selected schema until another one is picked in the editor. Without either, `schemaName` is
     * `null` and the editor chooses.
     *
     * @returns {{workspaceName: string, classWorkspaceName: string | null, id: string, schemaName: string | null} | null}
     *     `null` without a class
     */
    getOpenClass() {
        const id = this.selectedClass.getProperty("id");
        if (!id) {
            return null;
        }
        const picked = this.classEditorSchema.getValue();
        return {
            workspaceName: this.selectedWorkspace.getValue(),
            classWorkspaceName: this.selectedClassWorkspace.getValue(),
            id,
            schemaName:
                picked?.classUuid === id
                    ? picked.schemaName
                    : (this.selectedClassGraph.getValue() ??
                      this.selectedGraph.getValue()),
        };
    },

    /** Moves the selection onto a workspace that was renamed. */
    renameWorkspace(oldName, newName) {
        if (this.selectedWorkspace.getValue() === oldName) {
            this.selectedWorkspace.updateValue(newName);
        }
        if (this.selectedClassWorkspace.getValue() === oldName) {
            this.selectedClassWorkspace.updateValue(newName);
        }
    },

    /** Moves the selection onto a graph that was renamed. */
    renameGraph(workspaceName, oldSchemaName, newSchemaName) {
        this.openClassMoves += 1;
        if (
            this.selectedWorkspace.getValue() === workspaceName &&
            this.selectedGraph.getValue() === oldSchemaName
        ) {
            this.selectedGraph.updateValue(newSchemaName);
        }
        if (
            this.selectedClassWorkspace.getValue() === workspaceName &&
            this.selectedClassGraph.getValue() === oldSchemaName
        ) {
            this.selectedClassGraph.updateValue(newSchemaName);
        }
    },

    selectWorkspace(workspaceName) {
        multiSelectState.clear();
        this.activeSelectionKind.updateValue(SelectionLevel.WORKSPACE);
        if (this.selectedWorkspace.getValue() === workspaceName) {
            return;
        }
        this.selectedGraph.updateValue(null);
        this.selectedDiagram.updateValue({ type: null, id: null });
        this.selectedWorkspace.updateValue(workspaceName);
    },

    selectGraph(workspaceName, schemaName) {
        multiSelectState.clear();
        this.activeSelectionKind.updateValue(SelectionLevel.GRAPH);
        const graphChanged =
            this.selectedWorkspace.getValue() !== workspaceName ||
            this.selectedGraph.getValue() !== schemaName;
        this.selectedWorkspace.updateValue(workspaceName);
        this.selectedGraph.updateValue(schemaName);
        if (graphChanged) {
            this.selectedDiagram.updateValue({ type: null, id: null });
        }
    },

    /** Selects a class of a graph and opens it in the class editor. */
    editClass(workspaceName, schemaName, classUuid) {
        this.selectGraph(workspaceName, schemaName);
        this.classEditorSchema.updateValue({ classUuid, schemaName });
        this.selectedClassWorkspace.updateValue(workspaceName);
        this.selectedClassGraph.updateValue(schemaName);
        this.selectedClass.updateValue({
            type: ClassType.SINGLE_CLASS,
            id: classUuid,
        });
        this.focusedClassUUID.updateValue(classUuid);
    },

    selectPackage(workspaceName, schemaName, packageId) {
        multiSelectState.clear();
        this.activeSelectionKind.updateValue(SelectionLevel.PACKAGE);
        this.selectedWorkspace.updateValue(workspaceName);
        this.selectedGraph.updateValue(schemaName);
        this.selectedDiagram.updateValue({
            type: DiagramType.PACKAGE,
            id: packageId,
        });
    },

    selectCustomDiagram(workspaceName, schemaName, diagramId, diagramType) {
        multiSelectState.clear();
        this.activeSelectionKind.updateValue(SelectionLevel.DIAGRAM);
        this.selectedWorkspace.updateValue(workspaceName);
        this.selectedGraph.updateValue(schemaName ?? null);
        this.selectedDiagram.updateValue({ type: diagramType, id: diagramId });
    },

    markClassActive() {
        this.activeSelectionKind.updateValue(SelectionLevel.CLASS);
    },

    dissolveToWorkspace() {
        this.selectedGraph.updateValue(null);
        this.selectedDiagram.updateValue({ type: null, id: null });
        this.activeSelectionKind.updateValue(SelectionLevel.WORKSPACE);
    },

    dissolveToGraph() {
        this.selectedDiagram.updateValue({ type: null, id: null });
        this.activeSelectionKind.updateValue(SelectionLevel.GRAPH);
    },
};

export const forceReloadTrigger = new SimpleTrigger();

/**
 * Stores compare results to display on /compare.
 * @type {{ changeList: StateValuePair<any[] | null> }}
 */
export const compareState = {
    changeList: new StateValuePair(null),
};

/**
 * Stores the classes that were copied and are available for paste.
 * Each entry is `{ classUUID, schemaName, workspaceName }`. Supports copying multiple
 * classes at once (multiselect).
 * @type {{ entries: StateValuePair<Array<{classUUID: string, schemaName: string, workspaceName: string}>> }}
 */
export const copyState = {
    entries: new StateValuePair([]),

    getEntries() {
        return this.entries.getValue() ?? [];
    },

    get isEmpty() {
        return this.getEntries().length === 0;
    },

    set(entries) {
        this.entries.updateValue([...entries]);
    },

    remove(workspaceName, schemaName, classUUID) {
        this.entries.updateValue(
            this.getEntries().filter(
                e =>
                    e.classUUID !== classUUID ||
                    e.schemaName !== schemaName ||
                    e.workspaceName !== workspaceName,
            ),
        );
    },

    reset() {
        this.entries.updateValue([]);
    },
};

/**
 * What a validation report on /validate is about.
 * @typedef {object} ValidationContext
 * @property {"schema" | "workspace"} kind
 * @property {string | null} workspace the workspace the report belongs to
 * @property {string | null} graph the schema the report is scoped to, null for
 *     the whole workspace
 * @property {string | null} schemaLabel the name that schema goes by
 */

export const ValidationKind = Object.freeze({
    SCHEMA: "schema",
    WORKSPACE: "workspace",
});

/**
 * Stores validation results to display on /validate.
 * @type {{
 *     result: StateValuePair<any | null>,
 *     context: StateValuePair<ValidationContext>,
 *     running: StateValuePair<boolean>,
 * }}
 */
export const validationState = {
    result: new StateValuePair(null),
    context: new StateValuePair(validationContext(ValidationKind.SCHEMA)),
    running: new StateValuePair(false),
};

export const multiSelectState = new MultiSelectState();

export const migrationState = writable({
    compareMode: null,
    workspaceA: null,
    schemaA: null,
    schemaB: null,
    workspaceB: null,
    fileA: null,
    fileB: null,
    cgmesVersionA: null,
    cgmesVersionB: null,
    ignorePrefixes: false,
});

/**
 * Builds a context, so that every caller stores the same shape.
 * @returns {ValidationContext}
 */
export function validationContext(kind, options = {}) {
    return {
        kind,
        workspace: options.workspace ?? null,
        graph: options.graph ?? null,
        schemaLabel: options.schemaLabel ?? null,
    };
}

export function isMergedDiagramType(diagramType) {
    return MERGED_DIAGRAM_TYPES.includes(diagramType);
}

export function isCustomDiagramType(diagramType) {
    return (
        diagramType === DiagramType.CUSTOM_GRAPH_DIAGRAM ||
        diagramType === DiagramType.CUSTOM_WORKSPACE_DIAGRAM
    );
}
