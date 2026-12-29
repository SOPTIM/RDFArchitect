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

import { flushSync, mount, unmount } from "svelte";
import { afterEach, expect, test, vi } from "vitest";

import { GroupBy } from "$lib/components/validation/validationIssues.js";

import ValidationIssueTableHost from "./ValidationIssueTableHost.svelte";

const CIM = "http://example.org/cim#";

const NO_PREFIX = "Namespace has no prefix.";
const NO_LABEL = "Class is missing rdfs:label.";
const LABEL_DIFFERS = "Label differs between schemas.";

/** Four findings: one error, two warnings that say the same thing, one info. */
const ISSUES = [
    {
        severity: "ERROR",
        ruleLabel: "Class",
        resourceUri: `${CIM}Breaker`,
        message: NO_LABEL,
    },
    {
        severity: "WARNING",
        ruleLabel: "Class",
        resourceUri: `${CIM}Switch`,
        message: NO_PREFIX,
    },
    {
        severity: "WARNING",
        ruleLabel: "Property",
        resourceUri: `${CIM}Switch.open`,
        message: NO_PREFIX,
    },
    {
        severity: "INFO",
        ruleLabel: "Property",
        resourceUri: `${CIM}Breaker.open`,
        message: LABEL_DIFFERS,
    },
];

let mounted = null;
let target = null;

function render(props = {}) {
    target = document.createElement("div");
    document.body.appendChild(target);
    mounted = mount(ValidationIssueTableHost, {
        target,
        props: { initialIssues: ISSUES, ...props },
    });
    flushSync();
    return mounted;
}

/**
 * The buttons that open and close a group. No finding here has occurrences, so no row offers
 * details and these are the only buttons that say whether something is expanded.
 */
function groupHeaders() {
    return [...target.querySelectorAll("button[aria-expanded]")];
}

function groupLabels() {
    return groupHeaders().map(button => button.textContent.trim());
}

function badgeOf(label) {
    const header = groupHeaders().find(
        button => button.textContent.trim() === label,
    );
    return header.closest("tr").querySelector("span.rounded-full").textContent;
}

function clickButton(label) {
    [...target.querySelectorAll("button")]
        .find(button => button.textContent.trim().startsWith(label))
        .click();
    flushSync();
}

// The table can open the schema a finding points to, which drags in the generated client and the
// router. Neither is what these tests are about.
vi.mock("$lib/actions/validationActions.js", () => ({
    canOpenOccurrence: () => false,
    openOccurrence: () => {},
}));

afterEach(() => {
    if (mounted) unmount(mounted);
    target?.remove();
    mounted = null;
    target = null;
});

test("render_noGroupingGiven_groupsBySeverity", () => {
    render();

    expect(groupLabels()).toEqual(["Errors", "Warnings", "Infos"]);
    expect(badgeOf("Warnings").trim()).toBe("2");
});

test("render_initialGroupByMessage_groupsByFinding", () => {
    render({ initialGroupBy: GroupBy.MESSAGE });

    expect(groupLabels()).toEqual([NO_LABEL, NO_PREFIX, LABEL_DIFFERS]);
    expect(badgeOf(NO_PREFIX).trim()).toBe("2");
});

test("clickSeverityHeader_alreadyGroupedBySeverity_ungroupsTheTable", () => {
    render();

    clickButton("Severity");

    expect(groupLabels()).toEqual([]);
    expect(target.textContent).toContain(NO_LABEL);
    expect(target.textContent).toContain(LABEL_DIFFERS);
});

test("clickCollapseAll_groupsExpanded_hidesTheRowsAndOffersExpandAll", () => {
    render();

    clickButton("Collapse All");

    expect(target.textContent).not.toContain(NO_LABEL);
    expect(groupLabels()).toEqual(["Errors", "Warnings", "Infos"]);
    expect(target.textContent).toContain("Expand All");
});

test("selectGrouping_groupsWereCollapsed_expandsThemAgain", () => {
    render();
    clickButton("Collapse All");

    clickButton("Finding");

    expect(groupLabels()).toEqual([NO_LABEL, NO_PREFIX, LABEL_DIFFERS]);
    // A resource is only in a row, so it shows that the rows are back, not just the headers.
    expect(target.textContent).toContain("Switch.open");
    expect(target.textContent).toContain("Collapse All");
});

test("setIssues_findingsReplaced_regroupsFromTheNewOnes", () => {
    const host = render();

    host.setIssues([ISSUES[3]]);
    flushSync();

    expect(groupLabels()).toEqual(["Infos"]);
    expect(target.textContent).not.toContain(NO_LABEL);
});
