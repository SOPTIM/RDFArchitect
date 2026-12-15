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

import { flushSync, mount, tick, unmount } from "svelte";
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { validateSchema } from "$lib/api/generated/index.ts";
import { CGMESVersion } from "$lib/models/cgmes-constants.js";
import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import SchemaValidationHintHost from "./SchemaValidationHintHost.svelte";

const EXT = "http://example.org/ext#";
const DCT = "http://purl.org/dc/terms/";

const MISSING_LABEL = {
    severity: "ERROR",
    resourceUri: "http://example.org/cim#Breaker",
    message: "Class is missing rdfs:label.",
};

let mounted = null;
let target = null;

async function settle() {
    for (let i = 0; i < 5; i++) {
        flushSync();
        await tick();
        await new Promise(resolve => setTimeout(resolve, 0));
    }
}

async function render(props = {}) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(SchemaValidationHintHost, {
        target,
        props: {
            workspaceName: "ws",
            schemaName: "schema",
            cgmesVersion: CGMESVersion.V3_0,
            isRdfXml: true,
            ...props,
        },
    });
    await settle();
}

function hint() {
    return document.querySelector('[data-testid="schema-validation-hint"]');
}

function buttonLabelled(label) {
    return [...hint().querySelectorAll("button")].find(button =>
        button.textContent.includes(label),
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

// Only the one call is replaced: the issue table reaches for other generated calls through
// validationActions, and a factory without them would not provide those exports.
vi.mock("$lib/api/generated/index.ts", async importOriginal => ({
    ...(await importOriginal()),
    validateSchema: vi.fn(),
}));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        isReadOnly: vi.fn(),
        getNamespaces: vi.fn(),
        getAvailableNamespaces: vi.fn(),
        saveNamespaces: vi.fn(),
    },
}));

beforeEach(() => {
    validateSchema.mockResolvedValue({ data: { valid: true, issues: [] } });
    workspaceStore.isReadOnly.mockResolvedValue(false);
    workspaceStore.getNamespaces.mockResolvedValue([]);
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: EXT, configuredPrefix: null, generatesRdfXmlPrefix: true },
        { iri: DCT, configuredPrefix: "dct", generatesRdfXmlPrefix: false },
    ]);
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

test("render_schemaHasFindings_summarizesThemBySeverity", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });
    workspaceStore.getAvailableNamespaces.mockResolvedValue([]);

    await render();

    expect(validateSchema).toHaveBeenCalledWith({
        path: {
            workspaceName: "ws",
            schemaName: "schema",
            cgmesVersion: CGMESVersion.V3_0,
        },
    });
    expect(hint().textContent).toContain("Validation found 1 error");
    expect(hint().textContent).toContain("This does not block the export");
});

test("render_namespaceGeneratesPrefix_countsItWithTheSchemaFindings", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });

    await render();

    expect(hint().textContent).toContain("1 error, 1 warning");
});

test("render_formatIsNotRdfXml_leavesOutTheNamespaceFindings", async () => {
    await render({ isRdfXml: false });

    expect(workspaceStore.getAvailableNamespaces).not.toHaveBeenCalled();
    expect(hint()).toBeNull();
});

test("render_nothingFound_hidesHint", async () => {
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: DCT, configuredPrefix: "dct", generatesRdfXmlPrefix: false },
    ]);

    await render();

    expect(hint()).toBeNull();
});

test("render_validationFails_reportsItWithoutHidingTheNamespaceFindings", async () => {
    validateSchema.mockResolvedValue({ error: { status: 500 } });

    await render();

    expect(
        document.querySelector('[data-testid="schema-validation-hint-error"]')
            .textContent,
    ).toContain("could not be validated");
    expect(hint().textContent).toContain("1 warning");
});

test("clickShowFindings_namespaceHasConfiguredPrefix_namesItInTheFinding", async () => {
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: EXT, configuredPrefix: "ext", generatesRdfXmlPrefix: true },
    ]);

    await render();
    buttonLabelled("Show Findings").click();
    await settle();

    expect(
        document.querySelector('[data-testid="schema-validation-findings"]')
            .textContent,
    ).toContain('configured as "ext"');
});

test("clickCreateNamespaces_hint_opensNamespacesDialogWithMissingNamespace", async () => {
    await render();

    buttonLabelled("Create Namespaces").click();
    await settle();

    expect(document.body.textContent).toContain("Edit Namespaces - ws");
    const firstRow = document.querySelector('[data-testid="namespace-row"]');
    expect(firstRow.querySelectorAll("input")[1].value).toBe(EXT);
});

test("forceReload_namespacesSaved_hidesHintAfterReload", async () => {
    await render();
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        { iri: EXT, configuredPrefix: null, generatesRdfXmlPrefix: false },
    ]);

    forceReloadTrigger.trigger();
    await settle();

    expect(hint()).toBeNull();
});
