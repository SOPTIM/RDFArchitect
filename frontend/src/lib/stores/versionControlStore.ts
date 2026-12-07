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

import { get, writable } from "svelte/store";

import {
    undo as sdkUndo,
    redo as sdkRedo,
    canUndo as sdkCanUndo,
    canRedo as sdkCanRedo,
    getUndoPreview as sdkUndoPreview,
    restoreVersion as sdkRestore,
} from "../api/generated";
import {
    type ChangeLogEntryDto,
    type HistoryStepDto,
} from "../api/generated/types.gen";
import { toastStore } from "../eventhandling/toastStore.svelte.js";
import { undoConfirmStore } from "../eventhandling/undoConfirmStore.svelte.js";
import { editorState, forceReloadTrigger } from "../sharedState.svelte.js";
import { classStore } from "./classStore";
import { crossProfileStore } from "./crossProfileStore";
import { datatypesStore } from "./datatypesStore";
import { customDiagramStore } from "./diagramStore";
import { graphStore } from "./graphStore";
import { ontologyStore } from "./ontologyStore";
import { packageStore } from "./packageStore";
import { loadSlot } from "./storeHelpers";
import { type AsyncSlot, createEmptySlot } from "./storeTypes";
import { workspaceStore } from "./workspaceStore";

type Direction = "undo" | "redo";

/** A move through the history, including the one that is not a single step. */
type Move = Direction | "restore";

/** Whether a workspace can be stepped, one cached answer per workspace and direction. */
type State = { steppable: Map<string, AsyncSlot<boolean>> };

/**
 * What a move leaves the caller with: whether it failed, and whether it moved
 * anything at all — a move that did not is not something to reload for.
 */
type MoveResult = {
    error: unknown;
    skipped?: boolean;
};

/**
 * Something in the editor that holds changes it saves later, such as the
 * points of the edge being edited, which are saved once it is deselected.
 */
type UnsavedChanges = {
    /** Whether the user is moving something right now, e.g. a class. */
    isBusy: () => boolean;
    /**
     * Saves the changes right away, resolved once the backend has them. Resolves
     * `false` if they could not be saved, which holds the move back. Gets the
     * workspace the move is about to change, and the move.
     */
    save: (workspace: string, move: Move) => Promise<unknown>;
};

const LOG = "[versionControlStore]";

export const versionControlStore = createVersionControlStore();

/**
 * Everything the moves through the history do differently: which endpoints a
 * step uses and what each move is called on screen. Keeping it in one table is
 * what lets them share the rest. A restore has no endpoint of its own here
 * because it carries a body rather than only a workspace.
 */
const MOVES = {
    undo: {
        check: sdkCanUndo,
        apply: sdkUndo,
        successTitle: "Undone",
        failureTitle: "Undo failed",
        failureText: "Could not undo the last change.",
        overtakenText:
            "The workspace changed in the meantime. Nothing was undone.",
        unnamedChange: "The last change was reverted.",
    },
    redo: {
        check: sdkCanRedo,
        apply: sdkRedo,
        successTitle: "Redone",
        failureTitle: "Redo failed",
        failureText: "Could not redo the change.",
        overtakenText:
            "The workspace changed in the meantime. Nothing was redone.",
        unnamedChange: "The last change was restored.",
    },
    restore: {
        successTitle: "Version restored",
        failureTitle: "Restore failed",
        failureText: "Could not restore the selected version.",
        overtakenText:
            "The workspace changed in the meantime. Nothing was restored.",
        unnamedChange: "The selected version was restored.",
    },
} as const;

/** Keyed like the graph-scoped caches of the other stores. */
function stepKey(workspace: string, direction: Direction) {
    return `${workspace}::${direction}`;
}

function createVersionControlStore() {
    const store = writable<State>({ steppable: new Map() });
    const { subscribe } = store;

    /**
     * Whether the workspace has a change to step over in this direction.
     *
     * Cached per workspace and direction; `force` asks the backend rather than
     * answering from the cache. A workspace nobody has asked about yet has no
     * entry at all, and no history either, so it cannot be stepped.
     */
    async function canStep(
        workspace: string | undefined,
        direction: Direction,
        force: boolean,
    ): Promise<boolean> {
        const target = resolveWorkspace(workspace);
        if (!target) return false;
        const key = stepKey(target, direction);

        const read = (s: State) =>
            s.steppable.get(key) ?? createEmptySlot<boolean>();
        const write = (s: State, patch: Partial<AsyncSlot<boolean>>) => ({
            steppable: new Map(s.steppable).set(key, { ...read(s), ...patch }),
        });
        const ask = () =>
            MOVES[direction].check({ path: { workspaceName: target } });

        const cached = await loadSlot(
            store,
            read,
            write,
            ask,
            LOG,
            `can ${direction} in workspace="${target}"`,
            force,
        );
        return cached ?? false;
    }

    async function canUndo(workspace?: string, force = false) {
        return canStep(workspace, "undo", force);
    }

    async function canRedo(workspace?: string, force = false) {
        return canStep(workspace, "redo", force);
    }

    async function refresh(workspace?: string) {
        const target = resolveWorkspace(workspace);
        if (!target) return;
        await Promise.all([canUndo(target, true), canRedo(target, true)]);
    }

    /**
     * Whether the workspace has a change to step over in this direction, as
     * far as the store knows, without asking the backend.
     *
     * @param direction "undo" or "redo"
     * @param workspace the workspace, by default the selected one
     * @returns whether a step is known to be possible
     */
    function knownSteppable(direction: Direction, workspace?: string) {
        const target = resolveWorkspace(workspace);
        if (!target) return false;
        return (
            get(store).steppable.get(stepKey(target, direction))?.data ?? false
        );
    }

    /**
     * Asks for the history ends again once a change was saved that does not
     * reload the editor, such as a change of the diagram layout. A failed
     * request changed nothing, so nothing is asked then.
     *
     * @param result the answer of the request that saved the change
     * @returns the answer, unchanged
     */
    function refreshAfterSave<T extends { error?: unknown }>(result: T): T {
        if (!result?.error) {
            void refresh();
        }
        return result;
    }

    /**
     * Workspaces whose history ends came with the move that just changed them.
     * Every move that went through is followed by a reload of the editor; the
     * reload finds them here instead of asking again.
     */
    const moved = new Set<string>();

    /**
     * Refreshes the history ends after a reload of the editor, unless a move
     * has just answered them. Any reload clears what the moves left behind, so
     * an edit that reloads later is asked about again.
     */
    async function refreshAfterReload(workspace?: string) {
        const target = resolveWorkspace(workspace);
        if (!target) return;
        const answeredByMove = moved.has(target);
        moved.clear();
        if (answeredByMove) return;
        await refresh(target);
    }

    /**
     * The moves asked for, run one after another.
     *
     * Every press counts, so one that arrives while a move is running waits for
     * it instead of being dropped. Running them one at a time keeps a burst of
     * presses from working the workspace twice over: each move takes the
     * workspace's write lock and is followed by a reload of the editor, and two
     * of those at once only make each other slower. The caller is handed the
     * promise of its own move, so it reloads when its move has run rather than
     * when somebody else's has. A restore queues with the steps, so it and the
     * undo after it are held apart the same way two undos are.
     */
    let queue: Promise<unknown> = Promise.resolve();

    const unsavedChanges = new Set<UnsavedChanges>();

    /**
     * Lets a move save what the editor has not saved yet before it moves, so
     * that the change the user just made is the one an undo takes back.
     *
     * @returns a function that stops the move from asking
     */
    function registerUnsavedChanges(changes: UnsavedChanges) {
        unsavedChanges.add(changes);
        return () => {
            unsavedChanges.delete(changes);
        };
    }

    /**
     * Saves what the editor has not saved yet. A move while the user is still
     * moving something is not made at all: the drop would save the new place
     * afterwards anyway and take the redo away. Neither is a move after a save
     * that failed.
     *
     * @param workspace the workspace the move is about to change
     * @param move the move that is about to be made
     * @returns whether the move can go ahead
     */
    async function saveUnsavedChanges(workspace: string, move: Move) {
        const sources = [...unsavedChanges];
        if (sources.some(changes => changes.isBusy())) {
            return false;
        }
        const saved = await Promise.all(
            sources.map(changes => changes.save(workspace, move)),
        );
        return !saved.includes(false);
    }

    function enqueue(perform: () => Promise<MoveResult>) {
        const result = queue.then(perform);
        // A move that throws must not take the ones behind it down with it.
        queue = result.catch(() => {});
        return result;
    }

    /** Reports a move that could not be attempted at all. */
    function cannotStart(move: Move, message: string): MoveResult {
        console.error(`${LOG} ${move} failed`, message);
        toastStore.error(MOVES[move].failureTitle, message);
        return { error: message };
    }

    /** Reports a move the backend refused. */
    function refused(
        move: Move,
        error: unknown,
        text: string = MOVES[move].failureText,
    ): MoveResult {
        console.error(`${LOG} ${move} failed`, error);
        toastStore.error(MOVES[move].failureTitle, text);
        return { error };
    }

    /**
     * Reports a move the backend refused because somebody changed the workspace since it was
     * previewed or confirmed, so the move would take back something other than what was shown or
     * asked about.
     */
    async function overtaken(
        move: Move,
        target: string,
        error: unknown,
    ): Promise<MoveResult> {
        console.error(`${LOG} ${move} failed`, error);
        toastStore.error(MOVES[move].failureTitle, MOVES[move].overtakenText);
        invalidateWorkspace(target);
        await refresh(target);
        // The caller only reloads after a step that ran, but the editor still shows the
        // workspace from before that other change.
        forceReloadTrigger.trigger();
        return { error };
    }

    /**
     * Says what a move did, reloads what it may have changed and records where
     * it left the history.
     *
     * A move reaches the whole workspace, so what it changed may sit in a graph
     * the user is not looking at, which is why the whole workspace is
     * invalidated rather than the graph in view.
     */
    function landed(
        move: Move,
        target: string,
        step: HistoryStepDto | undefined,
        text: string = describe(move, step?.change),
    ): MoveResult {
        toastStore.info(MOVES[move].successTitle, text);
        invalidateWorkspace(target);
        rememberHistoryEnd(target, step);
        return { error: null };
    }

    /**
     * A step through the workspace history. A held Ctrl+Z is filtered out as
     * auto-repeat where the key is read, so every step here stands for a press
     * somebody made. Undo and redo differ only in which endpoint they call,
     * what they are called in a message, and whether anything is asked first.
     */
    async function takeStep(
        workspace: string | undefined,
        direction: Direction,
    ): Promise<MoveResult> {
        const target = resolveWorkspace(workspace);
        if (!target) {
            return cannotStart(direction, `No ${direction} target selected.`);
        }
        if (!(await saveUnsavedChanges(target, direction))) {
            return { error: null, skipped: true };
        }
        let expectedChangeId: string | undefined;
        if (direction === "undo") {
            const confirmation = await confirmIfDestructive(target);
            if (!confirmation.confirmed) {
                // Skipped: nothing moved, so there is nothing to reload for.
                return { error: null, skipped: true };
            }
            expectedChangeId = confirmation.changeId;
        }
        const { data, error, response } = await MOVES[direction].apply({
            path: { workspaceName: target },
            query: expectedChangeId ? { expectedChangeId } : undefined,
        });
        if (error && response?.status === 409) {
            return overtaken(direction, target, error);
        }
        return error
            ? refused(direction, error)
            : landed(direction, target, data);
    }

    /**
     * Puts the workspace back the way a recorded version left it.
     *
     * For the whole workspace that is a walk through the history, for some
     * schemas a change of its own. Either way it ends up here with the steps:
     * it can move anything in the workspace, which is what decides what has to
     * be reloaded and what the user has to be told.
     *
     * @param changeId the version to restore to
     * @param schemaNames the graphs to put back, or empty for the whole workspace
     * @param workspace the workspace to act on, or the selected one
     * @param standingOn where the workspace stood in its history when the
     *     restore was confirmed — the change it stood on and the newest one
     *     recorded; the backend refuses if either has moved since
     */
    async function restore(
        changeId: string,
        schemaNames: string[] = [],
        workspace?: string,
        standingOn?: { current?: string; newest?: string },
    ) {
        // Read before queueing: the user may select another workspace while the
        // restore waits behind a step, and it belongs to the one it was asked in.
        const target = resolveWorkspace(workspace);
        return enqueue(async () => {
            if (!target) {
                return cannotStart("restore", "No workspace selected.");
            }
            if (!(await saveUnsavedChanges(target, "restore"))) {
                return { error: null, skipped: true };
            }
            const { data, error, response } = await sdkRestore({
                path: { workspaceName: target },
                body: {
                    versionId: changeId,
                    schemaNames,
                    expectedCurrentChangeId: standingOn?.current,
                    expectedNewestChangeId: standingOn?.newest,
                },
            });
            if (error && response?.status === 409) {
                return overtaken("restore", target, error);
            }
            if (error) {
                // A restore can be refused for a reason the user can act on,
                // such as a schema that did not exist yet at that version.
                const reason = (error as { detail?: string } | null)?.detail;
                return refused("restore", error, reason);
            }
            // A restore that covers nothing which has changed since writes no
            // change at all. Saying it restored something would be a lie, and
            // reloading for it would be work for nothing. Held to some
            // schemas, it only says those are where the version left them.
            if (!data?.change) {
                toastStore.info(
                    "Nothing to restore",
                    schemaNames.length > 0
                        ? "This schema is already at that version."
                        : "The workspace is already at that version.",
                );
                return { error: null, skipped: true };
            }
            if (schemaNames.length > 0) {
                // A schema restore is a change of its own, and its message says
                // what it restored.
                return landed("restore", target, data);
            }
            // A workspace restore steps there, and answers with the change it
            // now stands on: that is where it went, not what it did.
            return landed(
                "restore",
                target,
                data,
                `The workspace is now at: ${data.change.message}`,
            );
        });
    }

    /**
     * Takes the ends of the history from the move's own answer. Asking for them
     * would be two more requests, and would leave a window in which another
     * request could move the workspace on in between.
     */
    function rememberHistoryEnd(
        workspace: string,
        step: HistoryStepDto | undefined,
    ) {
        moved.add(workspace);
        store.update(s => ({
            steppable: new Map(s.steppable)
                .set(stepKey(workspace, "undo"), settled(!!step?.canUndo))
                .set(stepKey(workspace, "redo"), settled(!!step?.canRedo)),
        }));
    }

    /**
     * Asks before an undo that makes something disappear — an imported or newly created graph, a
     * new diagram. A change that only alters what already exists goes through unasked, which is
     * the common case and must not become a click-through habit.
     *
     * The answer carries the id of the change the preview showed, whether or not the user was
     * asked. The undo sends it along, and the backend refuses if another change has landed in
     * between: otherwise an undo nobody was asked about could take back a newly created schema.
     */
    async function confirmIfDestructive(
        workspace: string,
    ): Promise<{ confirmed: boolean; changeId?: string }> {
        const { data, error } = await sdkUndoPreview({
            path: { workspaceName: workspace },
        });
        if (error) {
            console.error(`${LOG} could not read the undo preview`, error);
            return { confirmed: true };
        }
        const changeId = data?.changeId;
        const removed = data?.removedOnUndo ?? [];
        if (removed.length === 0) return { confirmed: true, changeId };
        const confirmed = await undoConfirmStore.confirm(
            data?.message ?? "",
            removed,
        );
        return { confirmed, changeId };
    }

    /**
     * Drops every cached view of the workspace. Anything that moves the history — a step, a
     * restore — can change any graph in it, not just the one on screen.
     */
    function invalidateWorkspace(workspace: string) {
        classStore.invalidateWorkspace(workspace);
        ontologyStore.invalidateWorkspace(workspace);
        packageStore.invalidateWorkspace(workspace);
        datatypesStore.invalidateWorkspace(workspace);
        customDiagramStore.invalidateWorkspace(workspace);
        // Creating, deleting and renaming a graph are undoable, so the graph
        // list the navigation shows can be stale too.
        graphStore.invalidateWorkspace(workspace);
        // The merged view is derived from the schemas: undoing a rename moves
        // a class between merged entries, and the class editor resolves the
        // open class through this diagram.
        crossProfileStore.invalidateWorkspace(workspace);
        // The namespaces are part of the cached workspace list, and they are
        // undoable like everything else in a workspace.
        workspaceStore.invalidate();
    }

    return {
        subscribe,
        refresh,
        refreshAfterReload,
        refreshAfterSave,
        knownSteppable,
        canUndo,
        canRedo,
        invalidateWorkspace,
        registerUnsavedChanges,
        undo: (workspace?: string) =>
            enqueue(() => takeStep(workspace, "undo")),
        redo: (workspace?: string) =>
            enqueue(() => takeStep(workspace, "redo")),
        restore,
    };
}

function resolveWorkspace(workspace?: string) {
    return workspace ?? editorState.selectedWorkspace.getValue() ?? null;
}

/** A slot holding a value that came with something else rather than being loaded. */
function settled<T>(data: T): AsyncSlot<T> {
    return { data, fetchedAt: Date.now(), pending: null, error: null };
}

/**
 * What the change did, and where it landed if that is somewhere the user is not looking.
 *
 * A move reaches the whole workspace, so what it changed may sit in a graph the user is not
 * looking at, or in its SHACL shapes rather than its schema. Without saying so, the editor would
 * appear unchanged and the change would look lost.
 */
function describe(move: Move, change: ChangeLogEntryDto | undefined): string {
    const what = change?.message ?? MOVES[move].unnamedChange;
    const elsewhere = (change?.affectedSchemaNames ?? []).filter(
        graph => graph !== editorState.selectedGraph.getValue(),
    );
    if (elsewhere.length === 0) return what;
    if (elsewhere.length === 1) return `${what} in ${elsewhere[0]}`;
    return `${what} in ${elsewhere.length} graphs`;
}

export { createVersionControlStore };
