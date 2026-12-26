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
    BRANDES_KOEPF_THRESHOLD,
    nodePlacementStrategy,
} from "$lib/rendering/svelteflow/layout/elkLayout.js";

describe("nodePlacementStrategy", () => {
    test("nodePlacementStrategy_diagramBelowTheThreshold_keepsNetworkSimplex", () => {
        expect(nodePlacementStrategy(150, BRANDES_KOEPF_THRESHOLD - 151)).toBe(
            "NETWORK_SIMPLEX",
        );
    });

    test("nodePlacementStrategy_diagramAtTheThreshold_usesBrandesKoepf", () => {
        expect(nodePlacementStrategy(150, BRANDES_KOEPF_THRESHOLD - 150)).toBe(
            "BRANDES_KOEPF",
        );
    });

    test("nodePlacementStrategy_fewClassesWithManyEdges_usesBrandesKoepf", () => {
        expect(nodePlacementStrategy(100, 450)).toBe("BRANDES_KOEPF");
    });
});
