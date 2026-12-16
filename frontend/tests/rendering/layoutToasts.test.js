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

import { describe, expect, test } from "vitest";

import {
    edgesNotReroutedToast,
    layoutClassesToast,
    rerouteAllEdgesToast,
    rerouteEdgeToast,
} from "$lib/rendering/svelteflow/layout/layoutToasts.js";

const labels = { a: "Terminal", b: "ConductingEquipment" };
const classLabel = id => labels[id];

describe("layoutToasts", () => {
    test("rerouteEdgeToast_association_namesBothClasses", () => {
        expect(
            rerouteEdgeToast(
                { type: "association", source: "a", target: "b" },
                classLabel,
            ),
        ).toEqual({
            title: "Edge rerouted",
            description:
                'The association between class "Terminal" and class "ConductingEquipment" was rerouted.',
        });
    });

    test("rerouteEdgeToast_selfAssociation_tellsItWasReset", () => {
        expect(
            rerouteEdgeToast(
                { type: "association", source: "a", target: "a" },
                classLabel,
            ).description,
        ).toBe(
            'The association of class "Terminal" with itself was reset to its default shape.',
        );
    });

    test("rerouteAllEdgesToast_severalClasses_countsClassesAndEdges", () => {
        expect(rerouteAllEdgesToast(["A", "B", "C"], 12).description).toBe(
            "All 12 edges of 3 classes were rerouted.",
        );
    });

    test("rerouteAllEdgesToast_oneEdge_namesItWithoutCount", () => {
        expect(rerouteAllEdgesToast(["Terminal"], 1).description).toBe(
            'The edge of class "Terminal" was rerouted.',
        );
    });

    test("layoutClassesToast_oneClass_namesItAndCountsItsEdges", () => {
        expect(layoutClassesToast(["Terminal"], 5)).toEqual({
            title: "Laid out class",
            description: 'Class "Terminal" and its 5 edges were laid out anew.',
        });
    });

    test("edgesNotReroutedToast_oneClass_namesItAndPointsToTheMenuEntry", () => {
        expect(edgesNotReroutedToast(["Terminal"]).description).toBe(
            'Routing the edges of class "Terminal" took too long. Use Reroute All Edges to reroute them.',
        );
    });
});
