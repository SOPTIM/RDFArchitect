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

import {
    validateNamespacePrefixes,
    validateSchema,
} from "$lib/api/generated/index.ts";
import { CGMESVersion } from "$lib/models/cgmes-constants.js";
import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import { reactiveProps } from "../monaco/reactiveProps.svelte.js";
import SchemaValidationHintHost from "./SchemaValidationHintHost.svelte";

const EXT = "http://example.org/ext#";

const MISSING_LABEL = {
    severity: "ERROR",
    resourceUri: "http://example.org/cim#Breaker",
    message: "Class is missing rdfs:label.",
};

/** A namespace finding as the backend reports it. */
const NO_PREFIX = {
    severity: "WARNING",
    ruleId: "namespace-without-prefix",
    ruleLabel: "Namespace prefix",
    resourceUri: EXT,
    message:
        "Namespace has no prefix, RDF/XML exports use a generated prefix such as" +
        ` j.0 for it: ${EXT}`,
};

let mounted = null;
let target = null;

function namespaceReport(...issues) {
    return { data: { valid: true, issues } };
}

async function settle() {
    for (let i = 0; i < 5; i++) {
        flushSync();
        await tick();
        await new Promise(resolve => setTimeout(resolve, 0));
    }
}

/** Mounts the hint and returns its props, which a test can change to rerender it. */
async function render(props = {}) {
    target = document.createElement("div");
    document.body.appendChild(target);
    const live = reactiveProps({
        workspaceName: "ws",
        schemaName: "schema",
        cgmesVersion: CGMESVersion.V3_0,
        isRdfXml: true,
        ...props,
    });
    mounted = mount(SchemaValidationHintHost, { target, props: live });
    await settle();
    return live;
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

// Only the two calls are replaced: the issue table reaches for other generated calls through
// validationActions, and a factory without them would not provide those exports.
vi.mock("$lib/api/generated/index.ts", async importOriginal => ({
    ...(await importOriginal()),
    validateSchema: vi.fn(),
    validateNamespacePrefixes: vi.fn(),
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
    validateNamespacePrefixes.mockResolvedValue(namespaceReport(NO_PREFIX));
    workspaceStore.isReadOnly.mockResolvedValue(false);
    workspaceStore.getNamespaces.mockResolvedValue([]);
    // The namespaces dialog the hint can open reads them, the hint itself no longer does.
    workspaceStore.getAvailableNamespaces.mockResolvedValue([]);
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
    validateNamespacePrefixes.mockResolvedValue(namespaceReport());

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

test("render_worstFindingIsAnError_colorsTheHintLikeAnError", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });

    await render();

    expect(hint().className).toContain("border-red-border");
});

test("render_allFindingsAreInfos_colorsTheHintLikeAnInfo", async () => {
    validateSchema.mockResolvedValue({
        data: {
            valid: false,
            issues: [{ ...MISSING_LABEL, severity: "INFO" }],
        },
    });
    validateNamespacePrefixes.mockResolvedValue(namespaceReport());

    await render();

    expect(hint().className).toContain("border-blue");
});

test("render_formatIsNotRdfXml_leavesOutTheNamespaceFindings", async () => {
    await render({ isRdfXml: false });

    expect(validateNamespacePrefixes).not.toHaveBeenCalled();
    expect(hint()).toBeNull();
});

test("render_versionNotDecidedYet_keepsCheckingWithoutShowingHalfTheFindings", async () => {
    await render({ cgmesVersion: null });

    expect(validateSchema).not.toHaveBeenCalled();
    expect(
        document.querySelector(
            '[data-testid="schema-validation-hint-loading"]',
        ),
    ).not.toBeNull();
    expect(hint()).toBeNull();
});

test("switchFormat_turnsRdfXmlOn_addsTheNamespaceFindingsWithoutRevalidating", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });
    const props = await render({ isRdfXml: false });
    expect(hint().textContent).toContain("1 error");

    props.isRdfXml = true;
    await settle();

    expect(validateSchema).toHaveBeenCalledTimes(1);
    expect(validateNamespacePrefixes).toHaveBeenCalledTimes(1);
    expect(hint().textContent).toContain("1 error, 1 warning");
});

test("switchFormat_turnsRdfXmlOff_dropsTheNamespaceFindingsWithoutRevalidating", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });
    const props = await render();
    expect(hint().textContent).toContain("1 error, 1 warning");

    props.isRdfXml = false;
    await settle();

    expect(validateSchema).toHaveBeenCalledTimes(1);
    expect(hint().textContent).toContain("1 error");
    expect(hint().textContent).not.toContain("warning");
});

test("switchCgmesVersion_versionChanges_validatesAgainWithoutRefetchingTheNamespaces", async () => {
    const props = await render();

    props.cgmesVersion = CGMESVersion.V2_4_15;
    await settle();

    expect(validateSchema).toHaveBeenCalledTimes(2);
    expect(validateSchema).toHaveBeenLastCalledWith({
        path: {
            workspaceName: "ws",
            schemaName: "schema",
            cgmesVersion: CGMESVersion.V2_4_15,
        },
    });
    expect(validateNamespacePrefixes).toHaveBeenCalledTimes(1);
});

test("switchFormat_namespacesAreStillLoading_keepsTheSchemaFindingsVisible", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });
    const props = await render({ isRdfXml: false });
    let answerNamespaces;
    validateNamespacePrefixes.mockImplementationOnce(
        () => new Promise(resolve => (answerNamespaces = resolve)),
    );

    props.isRdfXml = true;
    await settle();

    expect(
        document.querySelector(
            '[data-testid="schema-validation-hint-loading"]',
        ),
    ).toBeNull();
    expect(hint().textContent).toContain("1 error");

    answerNamespaces(namespaceReport(NO_PREFIX));
    await settle();

    expect(hint().textContent).toContain("1 error, 1 warning");
});

test("render_nothingFound_hidesHint", async () => {
    validateNamespacePrefixes.mockResolvedValue(namespaceReport());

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

test("render_namespaceCheckFails_keepsTheSchemaFindings", async () => {
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });
    validateNamespacePrefixes.mockResolvedValue({ error: { status: 500 } });

    await render();

    expect(hint().textContent).toContain("1 error");
    expect(hint().textContent).not.toContain("warning");
});

test("clickShowFindings_namespaceWithoutPrefix_listsWhatTheBackendReports", async () => {
    await render();
    buttonLabelled("Show Findings").click();
    await settle();

    expect(
        document.querySelector('[data-testid="schema-validation-findings"]')
            .textContent,
    ).toContain(NO_PREFIX.message);
});

test("clickCreateNamespaces_hint_opensNamespacesDialogWithMissingNamespace", async () => {
    await render();

    buttonLabelled("Create Namespaces").click();
    await settle();

    expect(document.body.textContent).toContain("Edit Namespaces - ws");
    const firstRow = document.querySelector('[data-testid="namespace-row"]');
    expect(firstRow.querySelectorAll("input")[1].value).toBe(EXT);
});

test("forceReload_earlierAnswerArrivesLast_keepsTheNewestFindings", async () => {
    let answerFirstLoad;
    validateSchema.mockImplementationOnce(
        () => new Promise(resolve => (answerFirstLoad = resolve)),
    );
    validateSchema.mockResolvedValue({
        data: { valid: false, issues: [MISSING_LABEL] },
    });
    validateNamespacePrefixes.mockResolvedValue(namespaceReport());

    await render();
    forceReloadTrigger.trigger();
    await settle();
    answerFirstLoad({ data: { valid: true, issues: [] } });
    await settle();

    expect(hint().textContent).toContain("1 error");
});

test("forceReload_namespacesSaved_hidesHintAfterReload", async () => {
    await render();
    validateNamespacePrefixes.mockResolvedValue(namespaceReport());

    forceReloadTrigger.trigger();
    await settle();

    expect(hint()).toBeNull();
});
