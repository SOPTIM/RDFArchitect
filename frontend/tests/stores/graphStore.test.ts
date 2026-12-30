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

import { get } from "svelte/store";
import { beforeEach, describe, expect, test, vi } from "vitest";

import * as api from "../../src/lib/api/generated";
import { toastStore } from "../../src/lib/eventhandling/toastStore.svelte.js";
import { crossProfileStore } from "../../src/lib/stores/crossProfileStore";
import { createGraphStore } from "../../src/lib/stores/graphStore";

// ---------------------------------------------------------------------------
// Fixtures
// ---------------------------------------------------------------------------

const WORKSPACE_A = "workspaceA";
const WORKSPACE_B = "workspaceB";
const GRAPH_NAME = "graph1";
const GRAPH_NAME_2 = "graph2";

const MOCK_GRAPHS: api.GraphDto[] = [
    makeGraphDto(GRAPH_NAME),
    makeGraphDto(GRAPH_NAME_2),
];

const MOCK_FILE = new File(["content"], "graph.ttl", { type: "text/turtle" });

const JOB_ID = "11111111-2222-3333-4444-555555555555";

const MOCK_JOB_STATUS: api.ImportJobStatus = {
    jobId: JOB_ID,
    workspaceName: WORKSPACE_A,
    state: "COMPLETED",
    files: [],
    importedSchemaNames: [GRAPH_NAME],
    failedImports: [],
    warnings: [],
};

// Helper to produce a GraphDto with the given name.
function makeGraphDto(name: string): api.GraphDto {
    return { name } as api.GraphDto;
}

/** Waits for the store to have sent its upload and returns that request. */
async function sentRequest(): Promise<FakeXMLHttpRequest> {
    await vi.waitFor(() => {
        expect(FakeXMLHttpRequest.instances).toHaveLength(1);
        expect(FakeXMLHttpRequest.instances[0].body).not.toBeNull();
    });
    return FakeXMLHttpRequest.instances[0];
}

// ---------------------------------------------------------------------------
// Mocks
// ---------------------------------------------------------------------------

vi.mock("$lib/api/generated", () => ({
    getCrossProfileDiagram: vi.fn(),
    listGraphs: vi.fn(),
    deleteGraph: vi.fn(),
    replaceGraph: vi.fn(),
    renameGraph: vi.fn(),
    cancelImport: vi.fn(),
    getImportStatus: vi.fn(),
    resolvePrefixConflicts: vi.fn(),
}));

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/eventhandling/toastStore.svelte.js", () => ({
    toastStore: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
}));

/** Stands in for the upload of an import, which the store runs through XMLHttpRequest. */
class FakeXMLHttpRequest {
    static instances: FakeXMLHttpRequest[] = [];

    upload: { onprogress?: (event: unknown) => void } = {};
    withCredentials = false;
    responseType = "";
    status = 0;
    response: unknown = null;
    method: string | null = null;
    url: string | null = null;
    body: FormData | null = null;
    onload?: () => void;
    onerror?: () => void;
    onabort?: () => void;

    constructor() {
        FakeXMLHttpRequest.instances.push(this);
    }

    open(method: string, url: string) {
        this.method = method;
        this.url = url;
    }

    send(body: FormData) {
        this.body = body;
    }

    abort() {
        this.onabort?.();
    }

    respond(status: number, response: unknown) {
        this.status = status;
        this.response = response;
        this.onload?.();
    }
}

// ---------------------------------------------------------------------------
// Tests
// ---------------------------------------------------------------------------

describe("graphStore", () => {
    let store: ReturnType<typeof createGraphStore>;

    beforeEach(() => {
        vi.clearAllMocks();
        FakeXMLHttpRequest.instances = [];
        vi.stubGlobal("XMLHttpRequest", FakeXMLHttpRequest);
        store = createGraphStore();
    });

    // -------------------------------------------------------------------------
    describe("Initial State", () => {
        test("store initializes with an empty graphs map", () => {
            const state = get(store);
            expect(state.graphs.size).toBe(0);
        });
    });

    // -------------------------------------------------------------------------
    describe("getGraphs", () => {
        test("returns null for empty workspaceName without calling API", async () => {
            const result = await store.getGraphs("");
            expect(result).toBeNull();
            expect(api.listGraphs).not.toHaveBeenCalled();
        });

        test("fetches and caches graphs for a workspace", async () => {
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });

            const result = await store.getGraphs(WORKSPACE_A);
            await store.getGraphs(WORKSPACE_A);

            expect(result).toEqual(MOCK_GRAPHS);
            expect(api.listGraphs).toHaveBeenCalledTimes(1);
            expect(api.listGraphs).toHaveBeenCalledWith({
                path: { workspaceName: WORKSPACE_A },
            });
        });

        test("force=true bypasses the cache and re-fetches", async () => {
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });

            await store.getGraphs(WORKSPACE_A);
            await store.getGraphs(WORKSPACE_A, true);

            expect(api.listGraphs).toHaveBeenCalledTimes(2);
        });

        test("returns null on API error", async () => {
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: undefined,
                error: new Error("Network error"),
            });

            const result = await store.getGraphs(WORKSPACE_A);
            expect(result).toBeNull();
        });

        test("caches are independent for different workspaces", async () => {
            vi.mocked(api.listGraphs)
                .mockResolvedValueOnce({ data: MOCK_GRAPHS, error: undefined })
                .mockResolvedValueOnce({
                    data: [makeGraphDto(GRAPH_NAME_2)],
                    error: undefined,
                });

            const resultA = await store.getGraphs(WORKSPACE_A);
            const resultB = await store.getGraphs(WORKSPACE_B);

            expect(resultA).toEqual(MOCK_GRAPHS);
            expect(resultB).toEqual([makeGraphDto(GRAPH_NAME_2)]);
            expect(api.listGraphs).toHaveBeenCalledTimes(2);
        });
    });

    // -------------------------------------------------------------------------
    describe("addEmptyGraph", () => {
        test("calls API with correct arguments and invalidates workspace cache on success", async () => {
            vi.mocked(api.replaceGraph).mockResolvedValue({
                data: undefined,
                error: undefined,
            });
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            const result = await store.addEmptyGraph(WORKSPACE_A, GRAPH_NAME);

            expect(result.error).toBeNull();
            expect(api.replaceGraph).toHaveBeenCalledWith({
                path: { workspaceName: WORKSPACE_A, schemaName: GRAPH_NAME },
            });

            const state = get(store);
            expect(state.graphs.has(WORKSPACE_A)).toBe(false);

            expect(toastStore.success).toHaveBeenCalledWith(
                "Schema created",
                `"${GRAPH_NAME}" was added to "${WORKSPACE_A}".`,
            );
        });

        test("returns error and preserves cache on API failure", async () => {
            const error = new Error("Create failed");
            vi.mocked(api.replaceGraph).mockResolvedValue({
                data: undefined,
                error,
            });
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            const result = await store.addEmptyGraph(WORKSPACE_A, GRAPH_NAME);

            expect(result.error).toBe(error);
            expect(toastStore.error).toHaveBeenCalledWith(
                "Create failed",
                `Could not create schema "${GRAPH_NAME}".`,
            );

            const state = get(store);
            expect(state.graphs.has(WORKSPACE_A)).toBe(true);
        });
    });

    // -------------------------------------------------------------------------
    describe("startImport", () => {
        test("returns an error immediately if no files are provided", async () => {
            const result = await store.startImport(
                WORKSPACE_A,
                [],
                [GRAPH_NAME],
            );

            expect(result.error).toBeInstanceOf(Error);
            expect(FakeXMLHttpRequest.instances).toHaveLength(0);
        });

        test("uploads the files and resolves with the id of the started job", async () => {
            const pending = store.startImport(
                WORKSPACE_A,
                [MOCK_FILE],
                [GRAPH_NAME],
            );
            const request = await sentRequest();

            expect(request.method).toBe("POST");
            expect(request.url).toBe(
                `/api/workspaces/${WORKSPACE_A}/schemas/content/imports` +
                    `?schemaNames=${encodeURIComponent(GRAPH_NAME)}`,
            );
            expect(request.withCredentials).toBe(true);
            expect(request.body.getAll("files")).toEqual([MOCK_FILE]);

            request.respond(202, { jobId: JOB_ID });

            expect(await pending).toEqual({
                error: null,
                data: { jobId: JOB_ID },
            });
        });

        test("reports how much of the upload has gone through", async () => {
            const reported: number[] = [];
            const pending = store.startImport(
                WORKSPACE_A,
                [MOCK_FILE],
                [GRAPH_NAME],
                { onUploadProgress: percent => reported.push(percent) },
            );
            const request = await sentRequest();

            request.upload.onprogress({
                lengthComputable: true,
                loaded: 25,
                total: 100,
            });
            request.respond(202, { jobId: JOB_ID });
            await pending;

            expect(reported).toEqual([25]);
        });

        test("explains a rejected import instead of failing silently", async () => {
            const pending = store.startImport(
                WORKSPACE_A,
                [MOCK_FILE],
                [GRAPH_NAME],
            );
            const request = await sentRequest();

            request.respond(409, {});

            const result = await pending;
            expect((result.error as Error).message).toContain(
                "Another import is still running",
            );
        });
    });

    // -------------------------------------------------------------------------
    describe("getImportStatus", () => {
        test("returns the status the backend reports", async () => {
            vi.mocked(api.getImportStatus).mockResolvedValue({
                data: MOCK_JOB_STATUS,
                error: undefined,
            });

            const result = await store.getImportStatus(WORKSPACE_A, JOB_ID);

            expect(api.getImportStatus).toHaveBeenCalledWith({
                path: { workspaceName: WORKSPACE_A, jobId: JOB_ID },
            });
            expect(result.data).toBe(MOCK_JOB_STATUS);
        });

        test("returns an error for a job the backend does not know", async () => {
            vi.mocked(api.getImportStatus).mockResolvedValue({
                data: undefined,
                error: new Error("not found"),
            });

            const result = await store.getImportStatus(WORKSPACE_A, JOB_ID);

            expect(result.error).toBeInstanceOf(Error);
        });
    });

    // -------------------------------------------------------------------------
    describe("resolvePrefixConflicts", () => {
        const RESOLUTIONS = [
            {
                prefix: "cim:",
                iri: "http://cim18#",
                action: "RENAME" as const,
                newPrefix: "cim2:",
            },
        ];

        test("sends the decisions to the waiting job", async () => {
            vi.mocked(api.resolvePrefixConflicts).mockResolvedValue({
                data: undefined,
                error: undefined,
            } as never);

            const result = await store.resolvePrefixConflicts(
                WORKSPACE_A,
                JOB_ID,
                RESOLUTIONS,
            );

            expect(api.resolvePrefixConflicts).toHaveBeenCalledWith({
                path: { workspaceName: WORKSPACE_A, jobId: JOB_ID },
                body: RESOLUTIONS,
            });
            expect(result.error).toBeNull();
        });

        test("reports a rejected decision instead of swallowing it", async () => {
            const error = new Error("invalid prefix");
            vi.mocked(api.resolvePrefixConflicts).mockResolvedValue({
                data: undefined,
                error,
            } as never);

            const result = await store.resolvePrefixConflicts(
                WORKSPACE_A,
                JOB_ID,
                RESOLUTIONS,
            );

            expect(result.error).toBe(error);
            expect(toastStore.error).toHaveBeenCalled();
        });
    });

    // -------------------------------------------------------------------------
    describe("cancelImport", () => {
        test("asks the backend to stop the job", async () => {
            vi.mocked(api.cancelImport).mockResolvedValue({
                data: undefined,
                error: undefined,
            });

            const result = await store.cancelImport(WORKSPACE_A, JOB_ID);

            expect(api.cancelImport).toHaveBeenCalledWith({
                path: { workspaceName: WORKSPACE_A, jobId: JOB_ID },
            });
            expect(result.error).toBeNull();
        });
    });

    // -------------------------------------------------------------------------
    describe("renameGraph", () => {
        test("renameGraph_mergedDiagramCached_nextReadHasTheNewName", async () => {
            const diagramOf = (schemaName: string) => ({
                classes: [{ sources: [{ schema: { name: schemaName } }] }],
            });
            vi.mocked(api.getCrossProfileDiagram)
                .mockResolvedValueOnce({ data: diagramOf("old") } as never)
                .mockResolvedValueOnce({ data: diagramOf("new") } as never);
            vi.mocked(api.renameGraph).mockResolvedValue({
                data: undefined,
                error: undefined,
            } as never);
            await crossProfileStore.getDiagram(WORKSPACE_A);

            await store.renameGraph(WORKSPACE_A, "old", "new");

            expect(await crossProfileStore.getDiagram(WORKSPACE_A)).toEqual(
                diagramOf("new"),
            );
        });
    });

    // -------------------------------------------------------------------------
    describe("remove (removeGraph)", () => {
        test("calls API with correct arguments on success", async () => {
            vi.mocked(api.deleteGraph).mockResolvedValue({
                data: undefined,
                error: undefined,
            });
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            const result = await store.remove(WORKSPACE_A, GRAPH_NAME);

            expect(result.error).toBeNull();
            expect(api.deleteGraph).toHaveBeenCalledWith({
                path: { workspaceName: WORKSPACE_A, schemaName: GRAPH_NAME },
            });
        });

        test("removes only the matching graph from the cached list", async () => {
            vi.mocked(api.deleteGraph).mockResolvedValue({
                data: undefined,
                error: undefined,
            });
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            await store.remove(WORKSPACE_A, GRAPH_NAME);

            const state = get(store);
            const cached = state.graphs.get(WORKSPACE_A)?.data;
            expect(cached).toBeDefined();
            expect(cached?.map(g => g.name)).toEqual([GRAPH_NAME_2]);
        });

        test("keeps the cache populated after removal (does not invalidate)", async () => {
            vi.mocked(api.deleteGraph).mockResolvedValue({
                data: undefined,
                error: undefined,
            });
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            await store.remove(WORKSPACE_A, GRAPH_NAME);

            const state = get(store);
            expect(state.graphs.has(WORKSPACE_A)).toBe(true);
        });

        test("returns error and preserves the full cached list on API failure", async () => {
            const error = new Error("Delete failed");
            vi.mocked(api.deleteGraph).mockResolvedValue({
                data: undefined,
                error,
            });
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            const result = await store.remove(WORKSPACE_A, GRAPH_NAME);

            expect(result.error).toBe(error);
            expect(toastStore.error).toHaveBeenCalledWith(
                "Delete failed",
                `Could not delete schema "${GRAPH_NAME}".`,
            );

            const state = get(store);
            expect(state.graphs.get(WORKSPACE_A)?.data).toEqual(MOCK_GRAPHS);
        });

        test("handles removal when nothing is cached without throwing", async () => {
            vi.mocked(api.deleteGraph).mockResolvedValue({
                data: undefined,
                error: undefined,
            });

            // No prior getGraphs call — cache is empty
            const result = await store.remove(WORKSPACE_A, GRAPH_NAME);

            expect(result.error).toBeNull();
            // Cache entry data should be null since there was nothing to filter
            const state = get(store);
            expect(state.graphs.get(WORKSPACE_A)?.data).toBeNull();
        });
    });

    // -------------------------------------------------------------------------
    describe("invalidateWorkspace", () => {
        test("removes the workspace entry from the cache", async () => {
            vi.mocked(api.listGraphs).mockResolvedValue({
                data: MOCK_GRAPHS,
                error: undefined,
            });
            await store.getGraphs(WORKSPACE_A);

            store.invalidateWorkspace(WORKSPACE_A);

            const state = get(store);
            expect(state.graphs.has(WORKSPACE_A)).toBe(false);
        });

        test("does not affect other workspaces", async () => {
            vi.mocked(api.listGraphs)
                .mockResolvedValueOnce({ data: MOCK_GRAPHS, error: undefined })
                .mockResolvedValueOnce({ data: MOCK_GRAPHS, error: undefined });

            await store.getGraphs(WORKSPACE_A);
            await store.getGraphs(WORKSPACE_B);

            store.invalidateWorkspace(WORKSPACE_A);

            const state = get(store);
            expect(state.graphs.has(WORKSPACE_A)).toBe(false);
            expect(state.graphs.has(WORKSPACE_B)).toBe(true);
        });
    });
});
