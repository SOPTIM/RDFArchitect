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

import { afterEach, expect, test, vi } from "vitest";

import { updateWorkspaceColors } from "$lib/api/generated/index.ts";
import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
import { schemaColors } from "$lib/graphColors.svelte.js";

vi.mock("$lib/api/generated/index.ts", () => ({
    getWorkspaceColors: vi.fn(),
    updateWorkspaceColors: vi.fn(),
}));

vi.mock("$lib/eventhandling/toastStore.svelte.js", () => ({
    toastStore: { success: vi.fn(), error: vi.fn() },
}));

afterEach(() => vi.clearAllMocks());

test("replaceAll_refusedByTheBackend_reportsTheFailure", async () => {
    vi.mocked(updateWorkspaceColors).mockResolvedValue({
        error: { status: 409 },
    });

    const saved = await schemaColors.replaceAll("ws", { Equipment: "#112233" });

    expect(saved).toBe(false);
    expect(schemaColors.get("ws", "Equipment")).toBeNull();
    expect(toastStore.error).toHaveBeenCalledTimes(1);
});
