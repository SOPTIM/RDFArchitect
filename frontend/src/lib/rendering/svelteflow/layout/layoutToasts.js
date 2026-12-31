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

/** Shown after **Reset Layout**. */
export const RESET_LAYOUT_TOAST = {
    title: "Laid out diagram",
    description: "The diagram was laid out anew.",
};

/** Shown when the result of a layout action could not be saved. */
export const LAYOUT_NOT_SAVED_TOAST = {
    title: "Layout not saved",
    description:
        "The new layout is shown, but could not be saved. It is lost when the diagram is reloaded.",
};

/** Shown when the full layout fails. */
export const FULL_LAYOUT_FAILED_TOAST = {
    title: "Layout failed",
    description: "The diagram could not be laid out.",
};

/** Shown when a partial layout fails. */
export const PARTIAL_LAYOUT_FAILED_TOAST = {
    title: "Layout failed",
    description: "The diagram elements could not be laid out.",
};

/**
 * The toast after an edge was rerouted. The edge is named by its classes.
 *
 * @param {object} edge the edge
 * @param {(id: string) => string} classLabel the label of a class by its id
 * @returns {{title: string, description: string}} the toast
 */
export function rerouteEdgeToast(edge, classLabel) {
    const source = classLabel(edge.source);
    const target = classLabel(edge.target);
    let description;
    if (edge.type === "inheritance") {
        description = `The inheritance from class "${source}" to class "${target}" was rerouted.`;
    } else if (edge.source === edge.target) {
        description = `The association of class "${source}" with itself was reset to its default shape.`;
    } else {
        description = `The association between class "${source}" and class "${target}" was rerouted.`;
    }
    return { title: "Edge rerouted", description };
}

/**
 * The toast after all edges of classes were rerouted.
 *
 * @param {Array<string>} classLabels the labels of the classes
 * @param {number} edgeCount the number of rerouted edges
 * @returns {{title: string, description: string}} the toast
 */
export function rerouteAllEdgesToast(classLabels, edgeCount) {
    return {
        title: "Edges rerouted",
        description:
            edgeCount === 1
                ? `The edge of ${classesName(classLabels)} was rerouted.`
                : `All ${edgeCount} edges of ${classesName(classLabels)} were rerouted.`,
    };
}

/**
 * The toast after classes were laid out anew together with their edges.
 *
 * @param {Array<string>} classLabels the labels of the classes
 * @param {number} edgeCount the number of rerouted edges
 * @returns {{title: string, description: string}} the toast
 */
export function layoutClassesToast(classLabels, edgeCount) {
    const single = classLabels.length === 1;
    const edgesPart =
        edgeCount === 0
            ? ""
            : ` and ${single ? "its" : "their"} ${edgeCount} ${edgeCount === 1 ? "edge" : "edges"}`;
    return {
        title: single ? "Laid out class" : "Laid out classes",
        description: `${single ? `Class "${classLabels[0]}"` : `${classLabels.length} classes`}${edgesPart} ${single && edgeCount === 0 ? "was" : "were"} laid out anew.`,
    };
}

/**
 * The toast after rerouting the edges of moved classes was given up, because it took too long.
 *
 * @param {Array<string>} classLabels the labels of the moved classes
 * @returns {{title: string, description: string}} the toast
 */
export function edgesNotReroutedToast(classLabels) {
    return {
        title: "Edges not rerouted",
        description: `Routing the edges of ${classesName(classLabels)} took too long. Use Reroute All Edges to reroute them.`,
    };
}

function classesName(classLabels) {
    return classLabels.length === 1
        ? `class "${classLabels[0]}"`
        : `${classLabels.length} classes`;
}
