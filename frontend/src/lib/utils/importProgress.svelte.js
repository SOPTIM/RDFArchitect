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

/** The phases an import runs through, in order. */
export const ImportPhase = {
    UPLOADING: "uploading",
    IMPORTING: "importing",
    /** Held up by namespace prefixes that need a decision before anything is stored. */
    RESOLVING: "resolving",
    FINISHED: "finished",
};

/** How a single file of the import ended up, mirroring the states of the backend. */
export const FileState = {
    PENDING: "PENDING",
    RUNNING: "RUNNING",
    IMPORTED: "IMPORTED",
    /** Read and reported on, but not stored. An export is scanned before anything is chosen. */
    SCANNED: "SCANNED",
    FAILED: "FAILED",
    SKIPPED: "SKIPPED",
};

/** How the job as a whole ended, mirroring the states of the backend. */
export const JobState = {
    RUNNING: "RUNNING",
    READING_SOURCE: "READING_SOURCE",
    CHECKING_SCHEMAS: "CHECKING_SCHEMAS",
    SCANNING_PREFIXES: "SCANNING_PREFIXES",
    AWAITING_PREFIX_RESOLUTION: "AWAITING_PREFIX_RESOLUTION",
    COMPLETED: "COMPLETED",
    CANCELLED: "CANCELLED",
    FAILED: "FAILED",
};

/**
 * What a finished job produced, by the discriminator the backend writes. The values are the names
 * of the generated schemas, which is what the contract says the discriminator carries.
 */
export const OutcomeKind = {
    GRAPHS_IMPORTED: "GraphsImported",
    PACKAGES_SCANNED: "PackagesScanned",
    WORKSPACE_IMPORTED: "WorkspaceImported",
};

/** Which phase a job state puts the import in; everything else has it finished. */
const PHASE_BY_JOB_STATE = {
    [JobState.RUNNING]: ImportPhase.IMPORTING,
    [JobState.READING_SOURCE]: ImportPhase.IMPORTING,
    [JobState.CHECKING_SCHEMAS]: ImportPhase.IMPORTING,
    [JobState.SCANNING_PREFIXES]: ImportPhase.IMPORTING,
    [JobState.AWAITING_PREFIX_RESOLUTION]: ImportPhase.RESOLVING,
};

/**
 * Share of the overall progress each phase accounts for. The upload matters on a remote
 * backend and is instant on a local one, so it gets the smaller half.
 */
const PHASE_SHARE = { upload: 25, import: 75 };

const FINISHED_STATES = [
    FileState.IMPORTED,
    FileState.SCANNED,
    FileState.FAILED,
    FileState.SKIPPED,
];

/**
 * The schemas a job has written so far, read from a status the backend reported. The outcome names
 * them once the job has ended; until then, the files that made it through do.
 *
 * @param {{outcome?: {kind: string, schemaNames?: string[]}, files?: {state: string, schemaName?: string}[]}|null|undefined} status
 * @returns {string[]} the names of the imported schemas
 */
export function importedSchemaNamesOf(status) {
    if (
        status?.outcome?.kind === OutcomeKind.GRAPHS_IMPORTED ||
        status?.outcome?.kind === OutcomeKind.WORKSPACE_IMPORTED
    ) {
        return status.outcome.schemaNames ?? [];
    }
    return (status?.files ?? [])
        .filter(file => file.state === FileState.IMPORTED && file.schemaName)
        .map(file => file.schemaName);
}

/**
 * The constraints files a job has stored so far, read from a status the backend reported. The
 * outcome names them once the job has ended; until then, the files that made it through do.
 *
 * @param {{outcome?: {kind: string, constraintsFileNames?: string[]}, files?: {constraintsFileName?: string|null}[]}|null|undefined} status
 * @returns {string[]} the names of the stored constraints files
 */
export function importedConstraintsFileNamesOf(status) {
    if (status?.outcome?.kind === OutcomeKind.GRAPHS_IMPORTED) {
        return status.outcome.constraintsFileNames ?? [];
    }
    return (status?.files ?? [])
        .map(file => file.constraintsFileName)
        .filter(Boolean);
}

function counted(number, noun) {
    return `${number} ${noun}${number === 1 ? "" : "s"}`;
}

function clampPercent(value) {
    if (!Number.isFinite(value)) return 0;
    return Math.min(100, Math.max(0, value));
}

function fileProgress(file) {
    if (FINISHED_STATES.includes(file.state)) {
        return 1;
    }
    if (file.total > 0) {
        // A step that says how far it is: reading an export, which is one long pass over a file.
        return Math.min(1, file.done / file.total);
    }
    if (file.state === FileState.RUNNING) {
        // Halfway is as good a guess as any: a step that reports nothing is either done or not.
        return 0.5;
    }
    return 0;
}

/**
 * Progress of one import, shared between the dialog that polls the backend for it and the
 * panel that displays it. Also carries the cancellation: `cancel()` aborts an upload that
 * is still running and marks the progress as cancelling, the dialog then asks the backend
 * to stop the job.
 */
export class ImportProgress {
    /**
     * What one entry of `files` is called: a file for an import of RDF files, a step for reading
     * exports or importing packages.
     */
    unit;
    phase = $state(ImportPhase.UPLOADING);
    uploadPercent = $state(0);
    /** @type {{index: number, fileName: string, sizeBytes: number, state: string, schemaName: string|null, constraintsFileName: string|null, done: number, total: number, reason: string|null}[]} */
    files = $state([]);
    jobState = $state(JobState.RUNNING);
    outcomeKind = $state(null);
    importedSchemaNames = $state([]);
    importedConstraintsFileNames = $state([]);
    failedImports = $state([]);
    /**
     * What the import could not carry over as the file states it, by the file or profile it was
     * found in; empty where everything came over.
     *
     * @type {{fileName: string, schemaName: string, items: {resource: string, reason: string}[]}[]}
     */
    warnings = $state([]);
    /**
     * The packages the uploaded Enterprise Architect exports hold, each of which can become a
     * schema; empty for an import of RDF files. Nothing of them is stored yet.
     *
     * Flat, with `parentId` making it a tree. `declaredClasses` is what the package holds and
     * `dependencyClasses` what its attribute types and superclasses require — a schema gets both.
     * `extensionNamespace` describes the export rather than the package and repeats across them.
     *
     * @type {{fileIndex: number, fileName: string, id: string, parentId: string|null, name: string, profile: boolean, namespaceCandidates: string[], declaredClasses: number, dependencyClasses: number, ownClasses: number[], ownDependencies: number[], modelNamespace: string|null, extensionNamespace: string|null, hasExtensionElements: boolean}[]}
     */
    packages = $state([]);
    /** Whether the job read exports rather than importing anything. */
    scanned = $state(false);
    /**
     * Every class the exports hold, by the position the packages refer to it under. Pooled rather
     * than repeated per package, which would name the same class many times over.
     *
     * @type {string[]}
     */
    classNames = $state([]);
    /**
     * Every prefix of the workspace and of the import, side by side; empty unless the import is
     * waiting for a decision on them.
     *
     * @type {{prefix: string, workspace: object|null, imported: object[], contested: boolean}[]}
     */
    prefixComparison = $state([]);
    /**
     * The class diagrams the exports hold, each saying which packages would have to be picked for
     * it to be importable; empty for an import of RDF files.
     *
     * @type {{fileIndex: number, id: string, packageId: string, name: string, classes: number, supplierGroups: number[]}[]}
     */
    diagrams = $state([]);
    /**
     * The sets of packages the diagrams refer to, shared between them.
     *
     * @type {{fileIndex: number, index: number, packageIds: string[], packageOnlyIds: string[]}[]}
     */
    supplierGroups = $state([]);
    /**
     * The namespace prefixes the exports declare, which the import carries over as they are;
     * empty for an import of RDF files.
     *
     * @type {{fileIndex: number, prefix: string, namespace: string}[]}
     */
    prefixes = $state([]);
    /** Set when the import could not be started or ended unexpectedly. */
    errorMessage = $state(null);
    problems = $state([]);
    notices = $state([]);
    info = $state([]);
    cancelling = $state(false);

    #controller = new AbortController();

    constructor(unit = "file") {
        this.unit = unit;
    }

    /** Signal for the upload of this import, aborted by {@link cancel}. */
    get signal() {
        return this.#controller.signal;
    }

    get finishedCount() {
        return this.files.filter(file => FINISHED_STATES.includes(file.state))
            .length;
    }

    get finished() {
        return this.phase === ImportPhase.FINISHED;
    }

    /** The packages that declare a profile, which is what most imports are after. */
    get profiles() {
        return this.packages.filter(scanned => scanned.profile);
    }

    /** Whether the import is held up by prefixes the user has to decide on. */
    get awaitingPrefixResolution() {
        return this.jobState === JobState.AWAITING_PREFIX_RESOLUTION;
    }

    get checkingSchemas() {
        return this.jobState === JobState.CHECKING_SCHEMAS;
    }

    get failed() {
        return this.files.filter(file => file.state === FileState.FAILED);
    }

    /** Overall progress in percent, weighted by {@link PHASE_SHARE} and by file size. */
    get percent() {
        if (this.phase === ImportPhase.FINISHED) {
            return 100;
        }
        if (this.phase === ImportPhase.UPLOADING) {
            return clampPercent(
                (PHASE_SHARE.upload * clampPercent(this.uploadPercent)) / 100,
            );
        }
        return clampPercent(
            PHASE_SHARE.upload + PHASE_SHARE.import * this.#importedShare(),
        );
    }

    get statusText() {
        if (this.checkingSchemas) {
            return "Workspace imported. Checking RDFS files...";
        }
        if (this.cancelling && !this.finished) {
            return "Cancelling the import…";
        }
        switch (this.phase) {
            case ImportPhase.UPLOADING:
                return "Uploading the files…";
            case ImportPhase.RESOLVING:
                return "Waiting for your decision on the namespace prefixes…";
            case ImportPhase.IMPORTING: {
                if (this.jobState === JobState.READING_SOURCE) {
                    return "Reading the repository...";
                }
                if (this.jobState === JobState.SCANNING_PREFIXES) {
                    return "Checking the namespace prefixes…";
                }
                const running = this.files.find(
                    file => file.state === FileState.RUNNING,
                );
                return running
                    ? `Importing ${running.fileName}…`
                    : "Preparing the import…";
            }
            default:
                return this.#finishedText();
        }
    }

    /**
     * Applies a status the backend reported for the job. The prefix comparison is taken only
     * once: a job reports the same one with every poll, and replacing it would throw away what
     * the user is entering on it.
     */
    apply(status) {
        this.phase = PHASE_BY_JOB_STATE[status.state] ?? ImportPhase.FINISHED;
        this.files = (status.files ?? []).map(file => ({
            index: file.index ?? 0,
            fileName: file.fileName ?? "",
            sizeBytes: file.sizeBytes ?? -1,
            state: file.state ?? FileState.PENDING,
            schemaName: file.schemaName ?? null,
            constraintsFileName: file.constraintsFileName ?? null,
            done: file.done ?? 0,
            total: file.total ?? 0,
            reason: file.reason ?? null,
        }));
        this.jobState = status.state ?? JobState.RUNNING;
        this.#applyOutcome(status.outcome);
        this.problems = status.problems ?? [];
        const reportedComparison = status.prefixComparison ?? [];
        if (
            reportedComparison.length === 0 ||
            this.prefixComparison.length === 0
        ) {
            this.prefixComparison = reportedComparison;
        }
        if (status.state === JobState.FAILED) {
            this.errorMessage =
                status.errorMessage ?? "The import ended unexpectedly.";
        }
    }

    /**
     * Unpacks what the job produced. A job produces one kind of outcome and none until it has
     * finished, so everything the other kind would have carried is cleared rather than left over
     * from a job this one replaced.
     *
     * @param {{kind: string}|null|undefined} outcome what the job reported
     */
    #applyOutcome(outcome) {
        this.outcomeKind = outcome?.kind ?? null;
        this.importedSchemaNames =
            outcome?.kind === OutcomeKind.GRAPHS_IMPORTED ||
            outcome?.kind === OutcomeKind.WORKSPACE_IMPORTED
                ? (outcome.schemaNames ?? [])
                : [];
        this.importedConstraintsFileNames =
            outcome?.kind === OutcomeKind.GRAPHS_IMPORTED
                ? (outcome.constraintsFileNames ?? [])
                : [];
        this.failedImports =
            outcome?.kind === OutcomeKind.GRAPHS_IMPORTED
                ? (outcome.failedFileNames ?? [])
                : [];
        this.warnings =
            outcome?.kind === OutcomeKind.GRAPHS_IMPORTED
                ? (outcome.warnings ?? [])
                : [];
        const read = outcome?.kind === OutcomeKind.PACKAGES_SCANNED;
        this.scanned = read;
        this.packages = read ? (outcome.packages ?? []) : [];
        this.diagrams = read ? (outcome.diagrams ?? []) : [];
        this.supplierGroups = read ? (outcome.supplierGroups ?? []) : [];
        this.classNames = read ? (outcome.classNames ?? []) : [];
        this.prefixes = read ? (outcome.prefixes ?? []) : [];
        const workspace = outcome?.kind === OutcomeKind.WORKSPACE_IMPORTED;
        this.notices = workspace ? (outcome.notices ?? []) : [];
        this.info = workspace ? (outcome.info ?? []) : [];
    }

    uploadProgress(percent) {
        this.uploadPercent = clampPercent(percent);
    }

    /** The upload went through; the backend is importing from here on. */
    uploaded() {
        this.uploadPercent = 100;
        if (this.phase === ImportPhase.UPLOADING) {
            this.phase = ImportPhase.IMPORTING;
        }
    }

    /** Cancelled before the backend took the job over, so there is nothing left to report. */
    cancelled() {
        this.cancelling = true;
        this.jobState = JobState.CANCELLED;
        this.phase = ImportPhase.FINISHED;
    }

    /** The import could not be started or its status could not be read. */
    fail(message) {
        this.errorMessage = message;
        this.jobState = JobState.FAILED;
        this.phase = ImportPhase.FINISHED;
    }

    cancel() {
        if (this.cancelling) return;
        this.cancelling = true;
        if (this.uploadPercent < 100) {
            // Once the last byte is out the backend has the job. Aborting would throw away the
            // response that carries its id and leave it running with nobody left to stop it, so
            // from here on the cancellation waits for the id and goes to the backend instead.
            this.#controller.abort();
        }
    }

    #importedShare() {
        const total = this.files.reduce(
            (sum, file) => sum + this.#weightOf(file),
            0,
        );
        if (total === 0) {
            return 0;
        }
        const done = this.files.reduce(
            (sum, file) => sum + this.#weightOf(file) * fileProgress(file),
            0,
        );
        return done / total;
    }

    #weightOf(file) {
        return file.sizeBytes > 0 ? file.sizeBytes : 1;
    }

    #finishedText() {
        if (this.packages.length > 0) {
            const found = this.packages.length;
            return `Found ${found} package${found === 1 ? "" : "s"}`;
        }
        if (this.scanned) {
            return "No packages found";
        }
        const schemaCount = this.importedSchemaNames.length;
        const constraintsCount = this.importedConstraintsFileNames.length;
        const imported = schemaCount + constraintsCount;
        const stored = [
            (schemaCount > 0 || constraintsCount === 0) &&
                counted(schemaCount, "schema"),
            constraintsCount > 0 &&
                counted(constraintsCount, "constraints file"),
        ]
            .filter(Boolean)
            .join(" and ");
        if (this.jobState === JobState.FAILED) {
            return imported === 0
                ? "Import failed"
                : `Import failed after ${stored}`;
        }
        if (this.jobState === JobState.CANCELLED) {
            return imported === 0
                ? "Import cancelled"
                : `Import cancelled after ${stored}`;
        }
        if (this.failedImports.length > 0) {
            return `Imported ${stored}, ${this.failedImports.length} ${this.unit}(s) failed`;
        }
        return `Imported ${stored}`;
    }
}
