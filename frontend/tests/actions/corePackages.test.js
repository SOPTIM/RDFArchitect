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

import { corePackageIris } from "../../src/lib/actions/corePackages.js";

const CIM = "http://iec.ch/TC57/CIM100#";
const EU = "http://iec.ch/TC57/CIM100-European#";

describe("corePackageIris", () => {
    test("corePackageIris_internalAndExternalPackages_listsOnlyCorePackages", () => {
        expect(
            corePackageIris({
                internal: [
                    { prefix: CIM, label: "Package_Core" },
                    { prefix: CIM, label: "Package_Wires" },
                ],
                external: [{ prefix: EU, label: "Package_Core" }],
            }),
        ).toEqual([CIM + "Package_Core", EU + "Package_Core"]);
    });
});
