---
title: Change History
---

# Change History

How a change to a workspace becomes one changelog entry and one undo step. User view: [History](/user-guide/history).

## Entry points

| What | Where |
| --- | --- |
| Transactions | `database/WorkspaceTransaction`, `database/inmemory/WorkspaceTransactionImpl` |
| Commit rules | `database/inmemory/TransactionCoordinator` |
| Undo/redo stack | `models/changelog/WorkspaceChangeLog` |
| Undo, redo, restore | `database/inmemory/Workspace` |
| Changelog list, undo preview | `services/ChangeLogService` |
| Commit message names | `services/ChangeDescriptions` |

Endpoints under `api/workspaces/{workspaceName}`:

- `GET /changes`: the changelog
- `GET /shacl/files/{fileId}/revisions/{revision}`: the text of a constraints file at a revision the changelog names
- `GET /undo/preview`: the entry the next undo takes back
- `POST /undo`, optional `expectedChangeId`: `409` if that change is no longer the last one
- `POST /redo`, `POST /canUndo`, `POST /canRedo`
- `POST /restore`: move to a version

## Transactions

Schemas, custom diagrams, layout, colors and namespaces of a workspace are reachable only through a `WorkspaceTransaction`. Code that skips it does not compile.

```java
try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.WRITE)) {
    var ctx = transaction.graph(schemaName);
    // edit ctx.getRdfGraph(), transaction.diagrams(), transaction.layout() ...
    transaction.commit("Deleted class \"Breaker\"");
}
```

```mermaid
sequenceDiagram
    participant A as Outer service
    participant B as Inner service
    participant T as WorkspaceTransaction
    participant L as WorkspaceChangeLog

    A->>T: beginTransaction(workspace, WRITE)
    Note over T: outermost level takes the workspace lock
    A->>B: call
    B->>T: beginTransaction(workspace, WRITE)
    Note over T: joins the running transaction
    B->>T: commit(inner message)
    Note over T: versions kept pending, inner message dropped
    alt outer commits
        A->>T: commit(Deleted class Breaker)
        T->>L: one entry, named by the outer message
    else outer leaves without commit
        T->>L: entry changed workspace for the inner commit, warning logged
    end
    A->>T: close
    Note over T: lock released
```

- One lock per workspace: one writer or many readers. Timeout: `graph.lockTimeoutSeconds`.
- Nesting joins the running transaction. Only the outermost level takes the lock, writes the changelog entry and names it with its `commit(message)`. Inner messages are dropped, so one user action stays one undo step.
- Nested transactions must use the same workspace, and a WRITE cannot nest inside a READ. Both throw.
- Leaving the outermost level without a commit rolls back uncommitted changes. What an inner level committed stays and is recorded as `changed workspace`, with a warning in the log. Treat that warning as a bug in the caller.
- `abort()` rolls back all levels, including inner commits; further writes fail.
- Only parts that changed get a new version and appear in the entry.
- Before a schema is versioned, every resource without an `rdfa:uuid` gets one.

## Commit messages

- Past tense, written for the person who made the change: `Deleted class "Breaker"`.
- Name things (`ChangeDescriptions`), never print a UUID. Where nothing has a name, leave the name out.

## Changes without history

`commitWithoutHistory()` folds a change the user did not make into the current version. Only valid on the outermost transaction. If the change overwrites what an undo moved aside, the redo branch is dropped.

Used for:

- the first layout of a diagram and layouts the editor sends on its own, flagged `automatic` ([Diagram Layout](/developer-guide/mappings/diagram-layout))
- the layout of the cross-profile diagram when it is opened
- the default namespaces of a new workspace
- importing a workspace file
- loading a snapshot

A workspace built from a Fuseki dataset drops its load history, so the first entry is `Loaded the workspace`.

## Changes of constraints files

- A changed constraints file is a named value (`ValueChange`) with a `FileChange`: the file's id, and its name and revision before and after. Several changes of one file in one entry are joined by id.
- An entry holds no text. The versions of `ConstraintsFileCollection` keep the text of every revision the changelog names, for undone changes too, and drop it together with the entry.
- The changelog page reads both texts by revision and compares them in the browser (`FileDiffDialog`, `TurtleDiffEditor`).

## Undo, redo and restore

- `WorkspaceChangeLog` is a single line per workspace. A new commit discards the redo branch.
- Oldest entries fall off beyond `graph.maxVersions` ([Configuration](/admin-guide/configuration#backend-settings)).
- Undo refuses if a part of the workspace gained a version no entry recorded (changed outside a workspace transaction).
- Restoring the whole workspace steps back, or forward to an undone change. It writes nothing.
- Restoring some schemas (`RevertScope`) writes a new commit:
  - Schema, layout and custom diagrams of a schema go back together.
  - Workspace-level parts (set of schemas, namespaces, colors, workspace diagrams, constraints files) are not touched.
  - Only for changes that are not undone and not older than the schema. Otherwise `422`.
- The client sends `expectedCurrentChangeId` and `expectedNewestChangeId` (`HistoryPosition`). If either moved, the restore is refused with `409`. A side left out is not checked.

## Tests

In `backend/src/test/java/org/rdfarchitect/`:

- `database/inmemory/`: `WorkspaceTransactionTest`, `TransactionCoordinatorTest`, `ChangeLogAttributionTest`, `RestoreVersionTest`, `WorkspaceUndoScopeTest`
- `models/changelog/`: `WorkspaceChangeLogTest`, `RevertScopeTest`
- `services/ChangeDescriptionsTest`
