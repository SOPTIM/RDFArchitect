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

/**
 * Settings of the diagram layout that several modules share or that are tuned together, such as the
 * spacing of the full layout or all settings of the partial layout. Values that are neither, such as
 * the default label placement or how edges are drawn, stay in their module. All distances are in
 * flow units.
 */

/**
 * Spacing of the full layout with ELK, see elkLayout.js. The partial layout keeps the same distances,
 * so that placed classes fit in with the laid out ones.
 */
export const LAYOUT_SPACING = {
    /** Space between two classes of the same layer, across the layout direction. */
    classToClass: 60,
    /** Space between two layers of classes, in the layout direction. */
    betweenLayers: 80,
    edgeToClass: 40,
    edgeToEdge: 20,
    edgeToEdgeBetweenLayers: 20,
    /** How far the loop of a self-association reaches above its class. */
    selfLoop: 50,
};

/** Settings of the partial layout, see partialLayout.js. */
export const PARTIAL_LAYOUT_CONFIG = {
    placement: {
        /** Minimum free space around a placed class. */
        minGap: 40,
        /**
         * How far a proposed position may lie from the closest placed neighbor of its group, per
         * axis. ELK stacks the many neighbors of a class with many edges far apart, which would
         * otherwise leave a new class with a single edge to such a class far away from it.
         */
        maxProposalGap: 200,
        /** How many edge steps around the new classes ELK lays out to propose their positions. */
        neighborhoodHops: 2,
        /** Upper limit of that neighborhood, so that a class with many edges does not pull in everything. */
        maxNeighborhoodSize: 40,
        /** Distance between two positions of the grid searched around a proposed position. */
        gridStep: 40,
        /**
         * The search stops as soon as `maxFreeSpots` free spots are found. Beyond `nearGridRings`
         * grid rings it already stops at `minFreeSpots`, and it never goes beyond `maxGridRings`.
         */
        nearGridRings: 30,
        maxGridRings: 150,
        minFreeSpots: 8,
        maxFreeSpots: 80,
        /**
         * Weights of the score of a free spot. Short edges to the placed neighbors weigh more than
         * closeness to the proposed position.
         */
        scoreWeights: {
            distance: 0.5,
            edgeLength: 1,
            crossing: 150,
            throughClass: 400,
            sideChange: 200,
            edgeUnderClass: 300,
        },
    },
    routing: {
        /** Distance a routed edge keeps to the classes it passes. */
        classMargin: 20,
        /**
         * Smaller distance for a last try when no corridor has a route with `classMargin`, e.g. when
         * a class stands closer than that next to the source or the target.
         */
        narrowClassMargin: 4,
        /** Extra cost per bend point, so that a route with fewer bends wins over a slightly shorter one. */
        bendPenalty: 40,
        /** Extra cost for crossing an edge that stays as it is. */
        crossingPenalty: 60,
        /**
         * How far a route may leave the straight line between its classes, widened step by step
         * until a route is found that does not run through a class.
         */
        corridorMargins: [200, 600, 1800, Infinity],
        /** How long the routing in the background may take before it is given up. */
        workerTimeoutMs: 60_000,
        /**
         * How long rerouting the edges of moved classes may take before it is given up, see the
         * setting "Reroute edges of moved classes". It is mostly done in a few milliseconds, but in
         * very large diagrams it can take seconds, depending on where the classes lie.
         */
        moveTimeoutMs: 1_500,
    },
};
