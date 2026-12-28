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
    FileState,
    ImportPhase,
    ImportProgress,
    importedSchemaNamesOf,
    JobState,
    OutcomeKind,
} from "$lib/utils/importProgress.svelte.js";

function file(overrides) {
    return {
        index: 0,
        fileName: "graph.ttl",
        sizeBytes: 100,
        state: FileState.PENDING,
        schemaName: null,
        ...overrides,
    };
}

function running(status) {
    return {
        jobId: "job",
        workspaceName: "ds",
        state: JobState.RUNNING,
        files: [],
        outcome: null,
        ...status,
    };
}

/** The outcome a finished graph import reports. */
function graphsImported({
    schemaNames = [],
    failedFileNames = [],
    warnings = [],
}) {
    return {
        kind: OutcomeKind.GRAPHS_IMPORTED,
        schemaNames,
        failedFileNames,
        warnings,
    };
}

describe("ImportProgress", () => {
    test("starts by uploading and stays inside the share of the upload", () => {
        const progress = new ImportProgress();

        expect(progress.phase).toBe(ImportPhase.UPLOADING);
        expect(progress.percent).toBe(0);
        expect(progress.statusText).toBe("Uploading the files…");

        progress.uploadProgress(50);

        expect(progress.percent).toBe(12.5);
    });

    test("credits the whole upload once the files are through", () => {
        const progress = new ImportProgress();

        progress.uploaded();

        expect(progress.phase).toBe(ImportPhase.IMPORTING);
        expect(progress.percent).toBe(25);
    });

    test("weights the files of the import by their size", () => {
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(
            running({
                files: [
                    file({
                        index: 0,
                        sizeBytes: 300,
                        state: FileState.IMPORTED,
                    }),
                    file({ index: 1, sizeBytes: 100 }),
                ],
            }),
        );

        // three quarters of the bytes are done, of the 75 percent the import accounts for
        expect(progress.percent).toBe(25 + 75 * 0.75);
        expect(progress.finishedCount).toBe(1);
    });

    test("uses the share a step reports instead of guessing at it", () => {
        // Reading an export is one long step that says how far it is; without that the bar
        // would jump from a quarter to two thirds and then to done.
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(
            running({
                files: [
                    file({
                        index: 0,
                        sizeBytes: -1,
                        state: FileState.RUNNING,
                        done: 40,
                        total: 200,
                    }),
                ],
            }),
        );

        expect(progress.percent).toBe(25 + 75 * 0.2);
    });

    test("counts the file it is on as half done and names it", () => {
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(
            running({
                files: [
                    file({ index: 0, state: FileState.IMPORTED }),
                    file({ index: 1, state: FileState.RUNNING }),
                ],
            }),
        );

        // one file in, the second one halfway, of the 75 percent the import accounts for
        expect(progress.percent).toBe(25 + 75 * 0.75);
        expect(progress.statusText).toBe("Importing graph.ttl…");
    });

    test("counts a skipped or failed file as done", () => {
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(
            running({
                files: [
                    file({ index: 0, state: FileState.FAILED }),
                    file({ index: 1, state: FileState.SKIPPED }),
                ],
            }),
        );

        expect(progress.finishedCount).toBe(2);
        expect(progress.failed).toHaveLength(1);
        expect(progress.percent).toBe(100);
    });

    test("summarizes a finished import", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.COMPLETED,
                files: [file({ state: FileState.IMPORTED })],
                outcome: graphsImported({ schemaNames: ["first"] }),
            }),
        );

        expect(progress.finished).toBe(true);
        expect(progress.percent).toBe(100);
        expect(progress.statusText).toBe("Imported 1 schema");
    });

    test("says how many files failed when only some were imported", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.COMPLETED,
                outcome: graphsImported({
                    schemaNames: ["first"],
                    failedFileNames: ["broken.ttl"],
                }),
            }),
        );

        expect(progress.statusText).toBe("Imported 1 schema, 1 file(s) failed");
    });

    test("keeps what a cancelled import managed to import", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.CANCELLED,
                outcome: graphsImported({
                    schemaNames: ["first", "second"],
                }),
            }),
        );

        expect(progress.statusText).toBe("Import cancelled after 2 schemas");
    });

    test("statusText_cancelledAfterConstraintsWereStored_countsOnlyWhatWasKept", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.CANCELLED,
                files: [
                    {
                        index: 0,
                        fileName: "rules.ttl",
                        state: FileState.IMPORTED,
                        constraintsFileName: "rules.ttl",
                    },
                ],
                outcome: graphsImported({}),
            }),
        );

        expect(progress.statusText).toBe("Import cancelled");
    });

    test("keeps what a failed import managed to import", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.FAILED,
                errorMessage: "out of memory",
                outcome: graphsImported({ schemaNames: ["first"] }),
            }),
        );

        expect(progress.statusText).toBe("Import failed after 1 schema");
    });

    test("reports the reason an import ended unexpectedly", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({ state: JobState.FAILED, errorMessage: "out of memory" }),
        );

        expect(progress.statusText).toBe("Import failed");
        expect(progress.errorMessage).toBe("out of memory");
    });

    test("cancelling a fully sent upload waits for the job id instead of aborting", () => {
        const progress = new ImportProgress();
        progress.uploadProgress(100);

        progress.cancel();

        expect(progress.cancelling).toBe(true);
        // The response carrying the job id is still on its way; without it the job the backend
        // has already started would keep running with nobody left to stop it.
        expect(progress.signal.aborted).toBe(false);
    });

    test("cancelling aborts the upload and shows what is happening", () => {
        const progress = new ImportProgress();

        progress.cancel();

        expect(progress.cancelling).toBe(true);
        expect(progress.signal.aborted).toBe(true);
        expect(progress.statusText).toBe("Cancelling the import…");
    });

    test("cancelling during the upload ends the import without an error", () => {
        const progress = new ImportProgress();

        progress.cancel();
        progress.cancelled();

        expect(progress.finished).toBe(true);
        expect(progress.jobState).toBe(JobState.CANCELLED);
        expect(progress.statusText).toBe("Import cancelled");
        expect(progress.errorMessage).toBeNull();
    });

    test("scanning the prefixes keeps the import running", () => {
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(running({ state: JobState.SCANNING_PREFIXES }));

        expect(progress.phase).toBe(ImportPhase.IMPORTING);
        expect(progress.finished).toBe(false);
        expect(progress.statusText).toBe("Checking the namespace prefixes…");
    });

    test("contested prefixes hold the import up without finishing it", () => {
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(
            running({
                state: JobState.AWAITING_PREFIX_RESOLUTION,
                files: [file({ state: FileState.PENDING })],
                prefixComparison: [
                    {
                        prefix: "cim:",
                        workspace: {
                            iri: "http://cim16#",
                            fileNames: [],
                        },
                        imported: [
                            {
                                iri: "http://cim18#",
                                fileNames: ["dl30.ttl"],
                            },
                        ],
                        contested: true,
                    },
                ],
            }),
        );

        expect(progress.phase).toBe(ImportPhase.RESOLVING);
        expect(progress.awaitingPrefixResolution).toBe(true);
        expect(progress.finished).toBe(false);
        expect(progress.prefixComparison).toHaveLength(1);
        expect(progress.statusText).toBe(
            "Waiting for your decision on the namespace prefixes…",
        );
        expect(progress.percent).toBe(25);
    });

    test("the comparison is gone once the import goes on", () => {
        const progress = new ImportProgress();
        progress.uploaded();
        progress.apply(
            running({
                state: JobState.AWAITING_PREFIX_RESOLUTION,
                prefixComparison: [
                    {
                        prefix: "cim:",
                        workspace: {
                            iri: "http://cim16#",
                            fileNames: [],
                        },
                        imported: [],
                        contested: false,
                    },
                ],
            }),
        );

        progress.apply(running({ state: JobState.RUNNING }));

        expect(progress.awaitingPrefixResolution).toBe(false);
        expect(progress.prefixComparison).toEqual([]);
    });

    test("polling again leaves the comparison being decided on alone", () => {
        const progress = new ImportProgress();
        progress.uploaded();
        const awaiting = () =>
            running({
                state: JobState.AWAITING_PREFIX_RESOLUTION,
                prefixComparison: [
                    {
                        prefix: "cim:",
                        workspace: {
                            iri: "http://cim16#",
                            fileNames: [],
                        },
                        imported: [],
                        contested: true,
                    },
                ],
            });

        progress.apply(awaiting());
        const shown = progress.prefixComparison;
        progress.apply(awaiting());

        expect(progress.prefixComparison).toBe(shown);
    });

    test("a read reports what the export holds, prefix table included", () => {
        const progress = new ImportProgress();
        progress.uploaded();

        progress.apply(
            running({
                state: JobState.COMPLETED,
                outcome: {
                    kind: OutcomeKind.PACKAGES_SCANNED,
                    packages: [{ id: "EAPK_TOPOLOGY", name: "Topology" }],
                    diagrams: [{ id: "EAID_DIAG_TP" }],
                    supplierGroups: [{ fileIndex: 0, index: 0 }],
                    classNames: ["Terminal"],
                    prefixes: [
                        {
                            fileIndex: 0,
                            prefix: "cim",
                            namespace: "http://cim#",
                        },
                    ],
                },
            }),
        );

        expect(progress.packages).toHaveLength(1);
        expect(progress.prefixes).toEqual([
            { fileIndex: 0, prefix: "cim", namespace: "http://cim#" },
        ]);
    });

    test("an import of rdf files carries no prefix table over from a read", () => {
        const progress = new ImportProgress();
        progress.apply(
            running({
                state: JobState.COMPLETED,
                outcome: {
                    kind: OutcomeKind.PACKAGES_SCANNED,
                    prefixes: [
                        {
                            fileIndex: 0,
                            prefix: "cim",
                            namespace: "http://cim#",
                        },
                    ],
                },
            }),
        );

        progress.apply(
            running({
                state: JobState.COMPLETED,
                outcome: graphsImported({ schemaNames: ["first"] }),
            }),
        );

        expect(progress.prefixes).toEqual([]);
    });

    test("a failure to start is shown as a finished, failed import", () => {
        const progress = new ImportProgress();

        progress.fail("Another import is still running.");

        expect(progress.finished).toBe(true);
        expect(progress.jobState).toBe(JobState.FAILED);
        expect(progress.errorMessage).toBe("Another import is still running.");
    });

    test("takes over the problems of a rejected workspace file", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.FAILED,
                errorMessage: "The workspace file cannot be imported.",
                problems: ["manifest.json is missing."],
            }),
        );

        expect(progress.problems).toEqual(["manifest.json is missing."]);
        expect(progress.errorMessage).toBe(
            "The workspace file cannot be imported.",
        );
    });

    test("takes over the notices and schemas of an imported workspace file", () => {
        const progress = new ImportProgress();

        progress.apply(
            running({
                state: JobState.COMPLETED,
                outcome: {
                    kind: OutcomeKind.WORKSPACE_IMPORTED,
                    schemaNames: ["core"],
                    notices: ["Written by a newer version."],
                    cancelled: false,
                },
            }),
        );

        expect(progress.notices).toEqual(["Written by a newer version."]);
        expect(progress.importedSchemaNames).toEqual(["core"]);
    });

    test("has neither problems nor notices for a schema import", () => {
        const progress = new ImportProgress();

        progress.apply(running({ state: JobState.COMPLETED }));

        expect(progress.problems).toEqual([]);
        expect(progress.notices).toEqual([]);
    });
});

describe("importedSchemaNamesOf", () => {
    test("takes the schemas the outcome names once the job has ended", () => {
        expect(
            importedSchemaNamesOf({
                state: JobState.CANCELLED,
                outcome: {
                    kind: OutcomeKind.GRAPHS_IMPORTED,
                    schemaNames: ["A"],
                },
            }),
        ).toEqual(["A"]);
    });

    test("takes the files imported so far while a cancelled job has not stopped yet", () => {
        expect(
            importedSchemaNamesOf({
                state: JobState.RUNNING,
                files: [
                    file({
                        state: FileState.IMPORTED,
                        schemaName: "A",
                    }),
                    file({ index: 1, state: FileState.RUNNING }),
                ],
            }),
        ).toEqual(["A"]);
    });

    test("finds nothing without a status", () => {
        expect(importedSchemaNamesOf(undefined)).toEqual([]);
    });
});
