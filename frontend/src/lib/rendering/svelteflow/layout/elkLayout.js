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

import ELK from "elkjs/lib/elk-api.js";
import ElkWorkerURL from "elkjs/lib/elk-worker.min.js?url";

import { LAYOUT_SPACING } from "./layoutConfig.js";

const LAYOUT_OPTIONS = {
    //BASE
    "elk.algorithm": "layered",
    "elk.aspectRatio": "1.78f",
    "elk.direction": "RIGHT",
    "elk.layered.thoroughness": "150",
    "elk.edgeRouting": "POLYLINE",
    "elk.layered.edgeRouting.polyline.slopedEdgeZoneWidth": "20.0",
    "elk.separateConnectedComponents": "true",
    "elk.layered.considerModelOrder.components": "MODEL_ORDER",

    //NODE PROMOTION
    "elk.layered.layering.nodePromotion.strategy": "NIKOLOV_IMPROVED",

    //NODE LAYERING
    "elk.layered.layering.strategy": "STRETCH_WIDTH",

    //HIGH DEGREE NODES
    "elk.layered.highDegreeNodes.treatment": "true",
    "elk.layered.highDegreeNodes.threshold": "10",

    //SPACING
    "elk.layered.spacing.edgeEdgeBetweenLayers": String(
        LAYOUT_SPACING.edgeToEdgeBetweenLayers,
    ),
    "elk.spacing.edgeNode": String(LAYOUT_SPACING.edgeToClass),
    "elk.spacing.edgeEdge": String(LAYOUT_SPACING.edgeToEdge),
    "elk.layered.spacing.nodeNodeBetweenLayers": String(
        LAYOUT_SPACING.betweenLayers,
    ),
    "elk.spacing.nodeNode": String(LAYOUT_SPACING.classToClass),
    "elk.spacing.nodeSelfLoop": String(LAYOUT_SPACING.selfLoop),
};

/**
 * Inheritance edges keep pointing in the layout direction, from the subclass to the superclass, when
 * edges form cycles: ELK then reverses associations instead.
 */
const INHERITANCE_EDGE_OPTIONS = {
    "elk.layered.priority.direction": "10",
};

/**
 * From this many classes and edges together, the full layout places the classes with
 * `BRANDES_KOEPF` instead of `NETWORK_SIMPLEX`. Network simplex takes about 3 s at this size and
 * grows steeply beyond it (about 30 s at 300 classes and 560 edges); in the browser it even overflows
 * the stack of the worker at around 600 classes and 900 edges. Brandes-Koepf lays out the largest
 * diagrams in about 15 s. Smaller diagrams keep the look of network simplex.
 */
export const BRANDES_KOEPF_THRESHOLD = 500;

let elk = null;

function initializeELK() {
    if (typeof Worker === "undefined") {
        return null;
    }

    if (!elk) {
        elk = new ELK({
            workerFactory: () => new Worker(ElkWorkerURL, { type: "classic" }),
        });
    }
    return elk;
}

/**
 * Starts the layout worker, so that the first layout does not have to wait for it to load. A
 * failure is ignored here, since the next layout reports it.
 */
export function prewarmLayout() {
    initializeELK()
        ?.knownLayoutAlgorithms()
        .catch(() => {});
}

/**
 * Runs the ELK layout for the given SvelteFlow nodes and edges and returns the
 * layouted result. The nodes come back in SvelteFlow format with updated
 * positions. The layouted edges are returned separately as raw geometric points
 * (tagged source/bend/target) per edge id, so that the rendering layer can turn
 * them into the actual docking and bend point objects. This file stays purely
 * geometric and does not deal with the frontend's point representation.
 *
 * @param {Array} nodes SvelteFlow nodes
 * @param {Array} edges SvelteFlow edges
 * @returns {Promise<{nodes: Array, layoutedEdges: Map<string, {x: number, y: number, role: "source"|"bend"|"target"}[]>}>}
 */
export async function layoutDiagram(nodes, edges) {
    const elkInstance = initializeELK();

    if (!elkInstance) {
        console.warn("ELK layout not available in this environment");
        return { nodes, layoutedEdges: new Map() };
    }

    const elkGraph = await elkInstance.layout(buildElkGraph(nodes, edges));

    return {
        nodes: nodes.map(node => toSvelteFlowNode(node, elkGraph)),
        layoutedEdges: extractLayoutedEdges(elkGraph),
    };
}

/**
 * Extracts the routing ELK computed for every edge. For each edge the first
 * section is used, since every edge connects exactly two classes and its full
 * path is described by a single section. The result maps an edge id to an
 * ordered list of raw points, each tagged with a role: "source" for the point at
 * the source class border, "bend" for the bend points in between, and "target"
 * for the point at the target class border.
 *
 * @param {object} elkGraph the graph returned by ELK after layout
 * @returns {Map<string, {x: number, y: number, role: "source"|"bend"|"target"}[]>}
 */
function extractLayoutedEdges(elkGraph) {
    const layoutedEdges = new Map();
    for (const elkEdge of elkGraph.edges ?? []) {
        const section = elkEdge.sections?.[0];
        if (!section) {
            continue;
        }

        const orderedPoints = [
            {
                x: section.startPoint.x,
                y: section.startPoint.y,
                role: "source",
            },
        ];
        for (const bendPoint of section.bendPoints ?? []) {
            orderedPoints.push({
                x: bendPoint.x,
                y: bendPoint.y,
                role: "bend",
            });
        }
        orderedPoints.push({
            x: section.endPoint.x,
            y: section.endPoint.y,
            role: "target",
        });

        layoutedEdges.set(elkEdge.id, orderedPoints);
    }
    return layoutedEdges;
}

/**
 * Returns the node placement strategy of the full layout for a diagram of the given size, see
 * {@link BRANDES_KOEPF_THRESHOLD}.
 *
 * @param {number} classCount the number of classes of the diagram
 * @param {number} edgeCount the number of edges of the diagram
 * @returns {string} the ELK node placement strategy
 */
export function nodePlacementStrategy(classCount, edgeCount) {
    return classCount + edgeCount >= BRANDES_KOEPF_THRESHOLD
        ? "BRANDES_KOEPF"
        : "NETWORK_SIMPLEX";
}

/**
 * Builds the ELK graph input structure from the SvelteFlow nodes and edges.
 * A pure SvelteFlow-to-ELK transformation. Classes with edges come first, so
 * that ELK places the classes without any edge after them, beside the diagram.
 *
 * @param {Array} nodes SvelteFlow nodes
 * @param {Array} edges SvelteFlow edges
 * @returns {object} the ELK graph input
 */
function buildElkGraph(nodes, edges) {
    const connected = new Set(
        edges.flatMap(edge => [edge.source, edge.target]),
    );
    const ordered = [
        ...nodes.filter(node => connected.has(node.id)),
        ...nodes.filter(node => !connected.has(node.id)),
    ];
    return {
        id: "root",
        children: ordered.map(node => ({
            id: node.id,
            width: node.measured.width,
            height: node.measured.height,
        })),
        edges: edges.map(edge => ({
            id: edge.id,
            source: edge.source,
            target: edge.target,
            ...(edge.type === "inheritance" && {
                layoutOptions: INHERITANCE_EDGE_OPTIONS,
            }),
        })),
        layoutOptions: {
            ...LAYOUT_OPTIONS,
            "elk.layered.nodePlacement.strategy": nodePlacementStrategy(
                nodes.length,
                edges.length,
            ),
        },
    };
}

/**
 * Returns the given SvelteFlow node with the position ELK computed for it. If ELK
 * did not lay out the node, it is returned unchanged.
 *
 * @param {object} node the original SvelteFlow node
 * @param {object} elkGraph the graph returned by ELK after layout
 * @returns {object} the positioned SvelteFlow node
 */
function toSvelteFlowNode(node, elkGraph) {
    const elkNode = elkGraph.children?.find(child => child.id === node.id);
    if (!elkNode) {
        return node;
    }
    return {
        ...node,
        position: { x: elkNode.x, y: elkNode.y },
    };
}
