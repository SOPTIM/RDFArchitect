---
title: Public API
---

# Public API

What external tools may rely on. A breaking change to anything on this page needs a major release ([Version numbers](/developer-guide/workflow/releases#version-numbers)). Everything else may change in any release.

Known consumers: the [CIMNotebook](https://opencgmes.soptim.de/cimnotebook/overview) IDE extensions and CIMVocabCheck.

## REST {#rest}

All paths are relative to the backend, e.g. `https://<host>/api/session`.

- Swagger UI (`/swagger-ui.html`): select the definition **Public API** at the top right.
- OpenAPI document of the public operations: `/v3/api-docs/public`.
- In every OpenAPI document (`/v3/api-docs`, `/v3/api-docs/all`, `/v3/api-docs/public`), public operations carry `"x-public-api": true`.

| Operation | Purpose |
| --- | --- |
| `GET /api/session` | Id of the current session |
| `GET /api/workspaces` | Workspaces of the session |
| `GET /api/workspaces/{workspaceName}/schemas` | Schemas of a workspace |
| `GET /api/workspaces/{workspaceName}/schemas/{schemaName}/content` | Schema as RDF; the format follows `Accept` (`text/turtle`, `application/rdf+xml`, `application/n-triples`, `application/rdf+json`) |
| `GET /api/workspaces/{workspaceName}/changes` | Change log of a workspace, see [below](#change-log) |
| `POST /api/workspaces/{workspaceName}/schemas/content/imports` | Start importing schema files (multipart, field `files`); [SHACL files](/user-guide/importing#shacl-files) become constraints files |
| `GET /api/workspaces/{workspaceName}/imports/{jobId}` | Progress of an import |
| `DELETE /api/workspaces/{workspaceName}/imports/{jobId}` | Cancel an import |
| `PUT /api/workspaces/{workspaceName}/imports/{jobId}/prefix-resolutions` | Resolve the prefix conflicts an import waits for |
| `DELETE /api/workspaces/{workspaceName}/readonly` | Make the workspace read-only |
| `POST /api/snapshots` | Create a snapshot of a workspace; the body is the workspace name, the answer the token |
| `GET /api/snapshots/{base64Token}` | Load a snapshot into the session |

The snapshot operations exist only with `snapshots.enabled` ([Switching off Share Snapshot](/admin-guide/configuration#switching-off-share-snapshot)).

Public are the path, the HTTP method, the parameters, the request body and the response of each operation, including all fields of the request and response DTOs, with one exception: the change log.

### Deprecated {#deprecated}

Deprecated fields still work and are marked `deprecated` in the OpenAPI documents. They are removed in the next major release.

| Operation | Field | Replacement |
| --- | --- | --- |
| `GET /api/workspaces` | `prefixes` (`substitutedPrefix`: prefix with colon, `prefix`: namespace URI) | `namespaces` (`prefix`: prefix without colon, `uri`: namespace URI) |

### Change log {#change-log}

- Entries are ordered newest first.
- Public fields: `changeId`, `timestamp`, `undone`. All other fields of an entry are internal.
- Undone entries stay in the list with `undone: true` until a new change replaces them. An undo or redo therefore changes `undone`, not the first `changeId`. A tool that watches for changes compares both.

### Session {#session}

Workspaces belong to a backend session. Public operations work on the session of the request:

- The session cookie is `RDFA_SESSION_ID`. Tools send it as `Cookie: RDFA_SESSION_ID=<id>`.
- An embedding host gets the id from the session handshake ([below](#embedding)) or, if it controls the browser, from the browser's cookie store.
- The id grants full access to the session. Treat it as a credential.
- Admins can rename the cookie ([Session cookie](/admin-guide/configuration#session-cookie)). Tools that send `RDFA_SESSION_ID` then no longer reach the session.

## Embedding {#embedding}

- Session handshake: a host sends `{ type: "rdfa:session-request" }` to the embedded app and gets `{ type: "rdfa:session", id: "<session id>" }` back ([Letting the host read the session](/admin-guide/configuration#letting-the-host-read-the-session-live-workspaces)).
- `PUBLIC_EMBED_SESSION_HANDSHAKE` switches the handshake on.
- The cookie settings for embedding are described in [Embedding in another application](/admin-guide/configuration#embedding).

## URLs {#urls}

- Snapshot link: `/?snapshot=<token>`. It accepts the deep link parameters below and opens them after the snapshot is loaded. `workspace` is used if the session has a workspace of that name. Otherwise the link opens the loaded snapshot and looks up `schema`, `package` and `class` there.
- Deep link: `/mainpage` with `workspace`, `schema`, `package` and `class` ([Deep links](/user-guide/sharing#deep-links)).
- A loaded snapshot is a workspace named `SNAPSHOT_<workspace name>_<token>`.

## Files {#files}

- Workspace files (`.rdfa`): written and read as described in [The workspace file](/developer-guide/internals/workspace-file).
- Exported RDFS and SHACL: the vocabulary and the structure of the triples. Serialization details such as order, blank node labels and prefixes are not public.

## Configuration {#configuration}

- The backend settings and frontend runtime variables in [Configuration](/admin-guide/configuration).
- Renaming or removing one is a breaking change.

## Not public {#not-public}

- All REST operations without `"x-public-api": true`, including editing classes, packages, diagrams and layouts.
- `/api/desktop`.
- The graph layout in Fuseki and the names of internal graphs.
- The user interface, keyboard shortcuts, and the layout of exported HTML and AsciiDoc.

## Requesting a public operation {#requesting}

To request that an operation becomes public, open an issue in [GitHub Issues](https://github.com/SOPTIM/RDFArchitect/issues) and name:

- the operation (method and path)
- the release or commit the request refers to

## Changing the public API {#changing}

- Adding an operation: annotate the handler method with `@PublicApi`, add it to `PublicApiTest` and to this page. This is not breaking.
- Removing an operation from the public API, or changing it incompatibly, is breaking: mark the commit with `!` ([Breaking changes](/developer-guide/workflow/releases#breaking-changes)).
- Deprecate first: mark the operation or field `deprecated` in a minor release, remove it at the earliest in the next major release.
