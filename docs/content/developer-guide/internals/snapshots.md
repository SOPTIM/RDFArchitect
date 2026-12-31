---
title: Snapshots
---

# Snapshots

How a snapshot is stored and loaded, and what happens when Fuseki is not reachable. User view: [Sharing](/user-guide/sharing). Fuseki setup: [Snapshot Store](/admin-guide/fuseki).

## Entry points

- `services/snapshot/SnapshotService`: `CreateSnapshotUseCase`, `LoadSnapshotUseCase`.
- `database/SnapshotPort`, built in `config/PortConfig` as `FallbackSnapshotAdapter(FusekiSnapshotAdapter, InMemorySnapshotAdapter)`.
- `database/snapshots/SnapshotUtils`: token and dataset name.

Endpoints, only with `snapshots.enabled` (default `true`; the desktop app sets `false` in `application-desktop.yml`):

- `POST api/snapshots`, body: the workspace name as raw `text/plain`, not JSON-quoted (`lib/api/plainTextBody.js` sets `bodySerializer: null`). Returns the token.
- `GET api/snapshots/{base64Token}`: loads the snapshot into the caller's session.

Frontend:

- `SnapshotDialog.svelte` creates the snapshot and copies the link `<origin>/?snapshot=<token>`.
- `+layout.svelte` loads a `?snapshot=` link on start (if `PUBLIC_SHARE_SNAPSHOT_ENABLED`) and forwards `workspace`, `schema`, `package` and `class` parameters to `/mainpage`. Without `workspace`, or if the session has no workspace of that name, it sets `workspace` to the loaded snapshot, found in the session's workspaces by its name `SNAPSHOT_<workspace name>_<token>`.
- On such a link, loading the snapshot takes the place of the connection probe: in a new browser session, parallel requests without a session cookie each start a session of their own.
- `PUBLIC_SHARE_SNAPSHOT_ENABLED` must match `snapshots.enabled` ([Configuration](/admin-guide/configuration#switching-off-share-snapshot)). The desktop app derives it in `desktop/RuntimeConfigController`.

## Token and name

- Token: 16 random bytes from `SecureRandom`, URL-safe Base64 without padding.
- Stored as `SNAPSHOT_<workspace name>_<token>`, a Fuseki dataset or an in-memory entry. The loaded workspace keeps this full name.
- Fuseki lookup finds the dataset name that ends with the token; the in-memory store is keyed by the token.

## What a snapshot contains

- The schemas of the workspace, without `rdfa:uuid` triples. The editor adds new UUIDs on load.
- The namespace prefixes of the workspace.

Not included: constraints files, layout, custom diagrams, colors, history. Layout and diagrams refer to UUIDs, which are not kept.

## Fuseki adapter

`FusekiSnapshotAdapter` uses the admin API (`FusekiHttpAdminProtocol`) and the SPARQL endpoints of the dataset. Loading is in `SessionDataStoreImpl.fetchSnapshot`.

- Create: one `tdb2` dataset per snapshot. Each schema is a named graph `urn:rdfa:schema:<percent-encoded schema name>` (`SchemaIri`), written with the workspace prefixes in one write transaction. Each schema is read in its own transaction. On failure the dataset is deleted.
- Load: prefixes come from the [prefixes service](/admin-guide/fuseki#prefixes-service). The load history is dropped ([Change History](/developer-guide/internals/change-history#changes-without-history)), so the snapshot opens with an empty changelog.
- The admin API under `/$/` must be reachable from the backend: [admin endpoints](/admin-guide/fuseki#admin-endpoints).

## Fallback to memory

`FallbackSnapshotAdapter` prefers Fuseki and falls back to `InMemorySnapshotAdapter` without telling the user:

| Operation | Behaviour |
| --- | --- |
| create | Fuseki if `isAvailable()` (ping) succeeds; if the ping fails or Fuseki then throws a `DatabaseException`, the snapshot goes to memory. A warning is logged. |
| load | memory first (its tokens are unknown to Fuseki), then Fuseki. A Fuseki error fails the load. |

On create, errors count as unavailable because Fuseki can answer the ping and still refuse the admin API.

In-memory snapshots are shared by all sessions of the backend and lost on restart, so their links stop working.

## Read-only

A loaded snapshot opens read-only:

- Every `Workspace` starts read-only. `InMemoryDatabaseImpl.createDataset` and `createWorkspaceIfAbsent` make new workspaces editable; a workspace built from a Fuseki dataset stays read-only.
- `InMemorySnapshotAdapter` uses `createWorkspaceIfAbsent` and therefore calls `disableEditing` afterwards.

Fuseki itself is not protected: [read-only snapshots](/admin-guide/fuseki#read-only-snapshots).

## Tests

In `backend/src/test/java/org/rdfarchitect/database/snapshots/`: `FallbackSnapshotAdapterTest`, `InMemorySnapshotAdapterTest`. `FusekiSnapshotAdapter` has no unit test.
