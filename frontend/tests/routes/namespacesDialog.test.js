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

import { workspaceStore } from "$lib/stores/workspaceStore.ts";

import NamespacesDialogHost from "./NamespacesDialogHost.svelte";

const CIM = "http://iec.ch/TC57/CIM100#";
const EXAMPLE = "http://example.org/used#";
const RDFS = "http://www.w3.org/2000/01/rdf-schema#";
const UNUSED = "http://example.org/unused#";

let mounted = null;
let target = null;

async function open({ readonly = false, newNamespaceIris = [] } = {}) {
    workspaceStore.isReadOnly.mockResolvedValue(readonly);
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(NamespacesDialogHost, {
        target,
        props: {
            showDialog: true,
            lockedWorkspaceName: "ws",
            newNamespaceIris,
        },
    });
    await vi.waitFor(() =>
        expect(workspaceStore.getAvailableNamespaces).toHaveBeenCalled(),
    );
    await settle();
}

async function settle() {
    for (let i = 0; i < 5; i++) {
        flushSync();
        await tick();
        await new Promise(resolve => setTimeout(resolve, 0));
    }
}

function rows() {
    return [...document.querySelectorAll('[data-testid="namespace-row"]')];
}

/** Finds a row by its IRI, in an input or, for a row marked for removal, as text. */
function rowOf(iri) {
    return rows().find(row => {
        const inputs = row.querySelectorAll("input");
        return inputs.length
            ? inputs[1].value === iri
            : row.textContent.includes(iri);
    });
}

function infoText() {
    return (
        document.querySelector('[data-testid="undefined-namespaces"]')
            ?.textContent ?? ""
    );
}

async function click(element) {
    element.click();
    await settle();
}

async function type(input, value) {
    input.value = value;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await settle();
}

function buttonWithText(text) {
    return [...document.querySelectorAll("button")].find(button =>
        button.textContent.includes(text),
    );
}

vi.mock("$lib/config/runtime", () => ({ PUBLIC_BACKEND_URL: "" }));

vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        isReadOnly: vi.fn(),
        getNamespaces: vi.fn(),
        getAvailableNamespaces: vi.fn(),
        saveNamespaces: vi.fn(),
    },
}));

beforeEach(() => {
    Element.prototype.scrollIntoView = () => {};
    workspaceStore.getNamespaces.mockResolvedValue([
        { prefix: "rdfs", uri: RDFS },
        { prefix: "unused", uri: UNUSED },
    ]);
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        {
            iri: EXAMPLE,
            configuredPrefix: null,
            usedAsPredicate: false,
            usedAsResource: true,
        },
        {
            iri: CIM,
            configuredPrefix: "cim",
            usedAsPredicate: true,
            usedAsResource: true,
        },
        {
            iri: RDFS,
            configuredPrefix: null,
            usedAsPredicate: true,
            usedAsResource: false,
        },
    ]);
    workspaceStore.saveNamespaces.mockResolvedValue({ error: null });
});

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
    vi.clearAllMocks();
});

test("open_namespacesWithoutPrefix_showsInfoWithCount", async () => {
    await open();

    expect(infoText()).toContain("2 namespaces have no prefix.");
});

test("open_everyNamespaceHasPrefix_hidesInfo", async () => {
    workspaceStore.getAvailableNamespaces.mockResolvedValue([
        {
            iri: RDFS,
            configuredPrefix: null,
            usedAsPredicate: true,
            usedAsResource: false,
        },
    ]);

    await open();

    expect(
        document.querySelector('[data-testid="undefined-namespaces"]'),
    ).toBeNull();
});

test("remove_namespace_showsRowStruckThroughWithoutInputs", async () => {
    await open();

    await click(rowOf(RDFS).querySelector('[title="Remove namespace"]'));

    const row = rowOf(RDFS);
    expect(row.querySelectorAll("input")).toHaveLength(0);
    expect(row.textContent).toContain("rdfs:");
    expect(row.querySelector('[title="Restore namespace"]')).not.toBeNull();
    expect(buttonWithText("No Changes")).toBeUndefined();
});

test("remove_focusedButton_keepsFocusToRestore", async () => {
    await open();
    const button = rowOf(RDFS).querySelector('[title="Remove namespace"]');
    button.focus();

    await click(button);

    expect(document.activeElement).toBe(button);
    expect(button.title).toBe("Restore namespace");
});

test("remove_usedNamespace_countsItInInfo", async () => {
    await open();

    await click(rowOf(RDFS).querySelector('[title="Remove namespace"]'));

    expect(infoText()).toContain("3 namespaces have no prefix.");
});

test("restore_markedNamespace_makesRowEditableAgain", async () => {
    await open();
    await click(rowOf(RDFS).querySelector('[title="Remove namespace"]'));

    await click(rowOf(RDFS).querySelector('[title="Restore namespace"]'));

    const row = rowOf(RDFS);
    expect(row.querySelectorAll("input")[0].readOnly).toBe(false);
    expect(buttonWithText("No Changes")).toBeDefined();
});

test("remove_rowWithDuplicatePrefix_liftsUniquenessViolationOfOtherRow", async () => {
    await open();
    await type(rowOf(UNUSED).querySelectorAll("input")[0], "rdfs:");
    expect(document.body.textContent).toContain("must be unique");

    await click(rowOf(UNUSED).querySelector('[title="Remove namespace"]'));

    expect(document.body.textContent).not.toContain("must be unique");
});

test("save_withMarkedNamespace_savesWithoutIt", async () => {
    await open();
    await click(rowOf(RDFS).querySelector('[title="Remove namespace"]'));

    await click(buttonWithText("Save"));

    expect(workspaceStore.saveNamespaces).toHaveBeenCalledWith("ws", [
        { prefix: "unused", uri: UNUSED },
    ]);
});

test("saveOnClose_refusedByTheBackend_keepsTheDialogOpenWithTheInput", async () => {
    workspaceStore.saveNamespaces.mockResolvedValue({ error: { status: 409 } });
    await open();
    await type(rowOf(UNUSED).querySelectorAll("input")[0], "renamed:");

    await click(document.querySelector('[role="dialog"] button'));
    await click(document.querySelector('[title="Save changes"]'));

    expect(workspaceStore.saveNamespaces).toHaveBeenCalledTimes(1);
    expect(rowOf(UNUSED)?.querySelectorAll("input")[0].value).toBe("renamed:");
    expect(buttonWithText("No Changes")).toBeUndefined();
});

test("saveOnClose_saveAndCloseClickedDuringTheSave_savesOnce", async () => {
    const slowSave = Promise.withResolvers();
    workspaceStore.saveNamespaces.mockReturnValue(slowSave.promise);
    await open();
    await type(rowOf(UNUSED).querySelectorAll("input")[0], "renamed:");
    const closeButton = document.querySelector('[role="dialog"] button');
    await click(closeButton);
    await click(document.querySelector('[title="Save changes"]'));

    await click(buttonWithText("Save"));
    await click(closeButton);

    expect(workspaceStore.saveNamespaces).toHaveBeenCalledTimes(1);
    expect(document.querySelector('[role="alertdialog"]')).toBeNull();
    slowSave.resolve({ error: null });
    await vi.waitFor(() =>
        expect(document.querySelector('[role="dialog"]')).toBeNull(),
    );
});

test("pickSuggestion_duringTheSave_keepsTheSentIri", async () => {
    const slowSave = Promise.withResolvers();
    workspaceStore.saveNamespaces.mockReturnValue(slowSave.promise);
    await open();
    const iri = rowOf(UNUSED).querySelectorAll("input")[1];
    await type(iri, "http://iec.ch/");
    iri.dispatchEvent(
        new KeyboardEvent("keydown", { key: "Enter", bubbles: true }),
    );
    await settle();

    await click(document.querySelector('[role="option"]'));

    expect(workspaceStore.saveNamespaces).toHaveBeenCalledTimes(1);
    expect(iri.value).toBe("http://iec.ch/");
    slowSave.resolve({ error: null });
    await settle();
});

test("typeIri_namespaceWithoutPrefix_isSuggested", async () => {
    await open();
    await click(document.querySelector('[title="Add namespace"]'));

    await type(rows()[0].querySelectorAll("input")[1], "http://example.org");

    expect(document.body.textContent).toContain(EXAMPLE);
    const suggestions = [...document.querySelectorAll(".menu-item")];
    expect(suggestions).toHaveLength(1);
    expect(suggestions[0].textContent).toContain(EXAMPLE);
});

test("typeIri_namespaceUsage_marksSuggestionsWithUsageBadges", async () => {
    await open();
    await click(document.querySelector('[title="Add namespace"]'));

    await type(rows()[0].querySelectorAll("input")[1], "http://");

    const badgesOf = iri =>
        [...document.querySelectorAll(".menu-item")]
            .find(item => item.textContent.includes(iri))
            .querySelectorAll("[data-testid$='-badge']");
    const testIds = iri =>
        [...badgesOf(iri)].map(badge => badge.dataset.testid);
    expect(testIds(CIM)).toEqual(["predicate-badge", "resource-badge"]);
    expect(testIds(EXAMPLE)).toEqual(["resource-badge"]);
});

test("typeIri_configuredNamespace_fillsConfiguredPrefix", async () => {
    await open();
    await click(document.querySelector('[title="Add namespace"]'));

    await type(rows()[0].querySelectorAll("input")[1], CIM);

    expect(rows()[0].querySelectorAll("input")[0].value).toBe("cim:");
});

test("open_readonly_showsInfoWithoutRemoveButtons", async () => {
    await open({ readonly: true });

    expect(infoText()).toContain("2 namespaces");
    expect(document.querySelector('[title="Remove namespace"]')).toBeNull();
});

test("remove_newEmptyRow_dropsItWithoutChanges", async () => {
    await open();
    await click(document.querySelector('[title="Add namespace"]'));

    await click(rows()[0].querySelector('[title="Remove namespace"]'));

    expect(rows()).toHaveLength(2);
    expect(buttonWithText("No Changes")).toBeDefined();
});

test("remove_newFilledRow_marksItWithoutChanges", async () => {
    await open();
    await click(document.querySelector('[title="Add namespace"]'));
    await type(rows()[0].querySelectorAll("input")[1], EXAMPLE);

    await click(rows()[0].querySelector('[title="Remove namespace"]'));

    expect(rowOf(EXAMPLE).querySelectorAll("input")).toHaveLength(0);
    expect(buttonWithText("No Changes")).toBeDefined();
});

test("open_workspace_showsTitleInDialogHeader", async () => {
    await open();

    expect(document.body.textContent).toContain("Edit Namespaces - ws");
});

test("remove_editedExistingRow_showsItsOriginalValues", async () => {
    await open();
    const prefixInput = rowOf(RDFS).querySelectorAll("input")[0];
    await type(prefixInput, "edited:");

    await click(rowOf(RDFS).querySelector('[title="Remove namespace"]'));

    const row = rowOf(RDFS);
    expect(row.textContent).toContain("rdfs:");
    expect(row.textContent).not.toContain("edited:");
});

test("open_newNamespaceIris_addsRowsWithConfiguredPrefix", async () => {
    await open({ newNamespaceIris: [EXAMPLE, CIM] });

    const values = rows()
        .slice(0, 2)
        .map(row =>
            [...row.querySelectorAll("input")].map(input => input.value),
        );
    expect(values).toEqual([
        ["", EXAMPLE],
        ["cim:", CIM],
    ]);
});

test("open_newNamespaceIris_highlightsFilledFieldsAsUnsaved", async () => {
    await open({ newNamespaceIris: [CIM] });

    const [prefixGroup, iriGroup] = rows()[0].querySelectorAll(".input-group");
    expect(prefixGroup.classList.contains("border-blue")).toBe(true);
    expect(iriGroup.classList.contains("border-blue")).toBe(true);
});
