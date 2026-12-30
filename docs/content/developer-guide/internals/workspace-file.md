---
title: Workspace File
---

# Workspace File

Format of the `.rdfa` workspace file, how export and import work, and the rules for changing the format. User view: [Saving Workspaces](/user-guide/saving-workspaces). The desktop app saves workspaces and recovery copies in this format ([Desktop App](/developer-guide/architecture/desktop-app#saving-and-recovery)).

## Entry points

All in `services/archive/`:

- `WorkspaceArchiveFormat`: file names, `FORMAT_VERSION`, extension
- `exporting/ExportWorkspaceService`: writes the file
- `importing/WorkspaceArchiveReader`: unpacks and checks the file
- `importing/ImportWorkspaceService`: creates the workspace from it
- `parts/`: one `WorkspaceFilePart` per part of the file, listed in `WorkspaceFileParts`

Endpoints under `api/workspaces/{workspaceName}`:

- `GET /export`: the file, `application/zip`
- `POST /import`, part `file`: starts an import job as a new workspace named by the path, not by the manifest. Returns `202` with the job id, `409` if the session already runs an import. Poll `GET /imports/{jobId}`. If the workspace exists, the job fails.

## Format

A zip archive named `.rdfa`, not `.zip`: the schema import unpacks every zip.

```text
<workspace>.rdfa
|-- manifest.json              WorkspaceArchiveManifest (record, no part)
|-- namespaces.json            NamespacesPart
|-- colors.json                ColorsPart
|-- diagrams.json              WorkspaceDiagramsPart
|-- layout.ttl                 LayoutPart
|-- shacl/                     ConstraintsFilesPart
|   |-- index.json             ids and names of the constraints files
|   `-- <id>.ttl               one stored text per file
`-- schemas/
    `-- <schema name>/         one folder per schema
        |-- schema.ttl         SchemaPart
        |-- shacl.ttl          ConstraintsFilesPart
        |-- layout.ttl         LayoutPart
        `-- diagrams.json      GraphDiagramsPart
```

Contents:

- `manifest.json` (`WorkspaceArchiveManifest`):
  - `formatVersion`: the format version, `WorkspaceArchiveFormat.FORMAT_VERSION` ([Compatibility](#compatibility))
  - `appVersion`: the RDFArchitect version that wrote the file
  - `exportedAt`: the export time as an ISO 8601 instant
  - `name`: the workspace name
  - `readOnly`: whether editing was disabled
  - `schemas`: the schema names, one folder each under `schemas/`
  - `git` (optional): the place in Git the workspace was last imported from or exported to, with `repositoryUrl`, `branch`, `path` (empty for the repository root) and `commitId`. Never holds a token. Missing for other workspaces and in files written by the [export to Git](/developer-guide/internals/git-import#export), so that they do not reveal another repository. A link with a missing field, or whose `repositoryUrl` the Git import would refuse (e.g. with a token in it), is left out with a notice
- `namespaces.json`: the workspace's prefixes as a JSON object `prefix -> namespace`, sorted by prefix.
- `colors.json`: the schema colors as a JSON object `schema name -> color`.
- `diagrams.json` (workspace):
  - `crossProfileDiagramId`: the id of the cross-profile diagram (the merged view)
  - `defaultPackageMRID`: the default package the workspace layout belongs to
  - `customDiagrams`: the workspace diagrams, each with `diagramId`, `name` and `classes` (schema name -> class UUIDs)
- `layout.ttl`: the layout of the workspace diagrams and the cross-profile diagram, as Diagram Layout triples ([Diagram Layout](/developer-guide/mappings/diagram-layout)).
- `shacl/`: the constraints files of the workspace.
  - `index.json`: `{"files": [{"id": "<uuid>", "name": "<name>"}]}`, ordered by name, written also without files
  - `<id>.ttl`: the stored text as UTF-8 bytes, also when it does not parse
  - The import rejects the file if the index does not parse, an id or a name is listed twice, a name is invalid, an entry has no text, a text has no entry, or a text is not UTF-8.
- `schemas/<schema name>/`:
  - `schema.ttl`: the schema graph with its `rdfa:uuid` triples, without [derived domains](/developer-guide/mappings/vocabulary#derived-domain)
  - `shacl.ttl`: empty. Formats 1.0 and 1.1 hold the schema's custom SHACL here and require the file. The import turns one with triples into a constraints file named `<schema name>-shacl.ttl`, written as Turtle by Jena. Where that name is taken by another file, `-2`, `-3`, ... goes before `.ttl`; where it would be longer than 200 characters, the schema name is shortened. Generated SHACL is not stored.
  - `layout.ttl`: the layout of the schema's package and schema diagrams
  - `diagrams.json`: `defaultPackageMRID` and `customDiagrams` of the schema, each with `diagramId`, `name` and `classes` (class UUIDs of this schema only)

Rules:

- RDF files are Turtle. Layout IRIs such as `_<uuid>` are relative; `LayoutIris` makes them absolute against `urn:rdfarchitect:layout:` and back.
- A schema name is a valid file name, so it is used as the folder name unchanged.
- `schema.ttl` keeps the `rdfa:uuid` triples; layout and diagrams refer to them.
- Export file name: `WorkspaceArchiveFormat.fileNameFor`.
- Parts write in a stable order (schemas, diagrams and prefixes sorted), so two exports differ only in `exportedAt` and the zip timestamps. New parts keep this.

## Import

1. Unpack: at most 1000 files and 1 GB unpacked; a file name that appears twice is rejected.
2. Read `manifest.json` and check `formatVersion` ([Compatibility](#compatibility)).
3. Read and check all parts without storing anything. All problems are reported together; any problem rejects the whole file.
4. Create the workspace, set its Git link and, with `readOnly` set, make it read-only.
5. Apply all parts in one transaction, in the order of `WorkspaceFileParts`. `SchemaPart` comes first (it creates the schema), `NamespacesPart` last (creating a schema adds the prefixes of its file).
6. Commit without a history entry ([Change History](/developer-guide/internals/change-history)).

```mermaid
flowchart TD
    a["POST /import: job started, 202 with job id"] --> b["Unpack: at most 1000 files and 1 GB, no duplicate names"]
    b --> c{"manifest.json readable, same major formatVersion?"}
    c -- "yes, newer minor adds a notice" --> d["Read and check all parts"]
    c -- no --> x["Job FAILED, all problems listed, nothing created"]
    b -- "limit exceeded" --> x
    d -- "any problem" --> x
    d -- ok --> e["Create workspace, set Git link and read-only flag"]
    e -- "workspace exists" --> x
    e --> f["Apply all parts in one transaction"]
    f -- "cancelled or error" --> g["Workspace deleted, job CANCELLED or FAILED"]
    f -- ok --> h["Commit without history"]
    h --> i["Job COMPLETED"]
```

- The job reserves the workspace name in the session while it restores the archive, including any Git comparison. Concurrent attempts to create, rename or delete the target return HTTP 409.
- A failure or cancellation (`DELETE /imports/{jobId}`) before commit removes the new workspace before the job releases the name.
- A file without `manifest.json` is rejected with a hint to import it as a schema.

## Compatibility {#compatibility}

`FORMAT_VERSION` is `MAJOR.MINOR` (`FormatVersion`), currently `1.2`, written to every manifest.

| File written in | Import |
| --- | --- |
| same major, same or older minor | normal |
| same major, newer minor | imported with a notice that unknown content was left out |
| other major | rejected, naming both format versions |

What makes this work:

- Unknown JSON fields are ignored; unknown files are never read.
- Every JSON field is required unless marked `@JsonSetter(nulls = Nulls.SET)`. A missing required field rejects the file like broken JSON.
- Every file of a part is required: `PartReader` reports a missing file as a problem. A part for a file added in a later minor version checks `PartReader.has` first and accepts the file's absence, as `ConstraintsFilesPart` does for `shacl/`.

Rules for changing the format:

- Something an older importer can ignore (a new optional field, a new file): new minor version.
- Something an older importer cannot ignore: new major version. Older files then no longer import.
- Every released version keeps importing, tested against a fixed `workspace-format-<version>.rdfa` (`WorkspaceArchiveFormat10CompatibilityTest`, `WorkspaceArchiveFormat11CompatibilityTest`, `WorkspaceArchiveFormat12CompatibilityTest`). Never regenerate these files.
- A new field needs `Nulls.SET`. A new file needs a part that accepts its absence (`PartReader.has`).
- A file an older importer requires keeps being written, even when it is empty, as `shacl.ttl` is.

## Add a part

1. Write a class in `parts/` implementing `WorkspaceFilePart<GraphScope, T>` (per schema) or `WorkspaceFilePart<WorkspaceTransaction, T>` (workspace), with three methods:
   - `write`: runs inside the export's transaction
   - `read`: checks only and reports problems to the `PartReader`. Sees only its own files and `in.schemaNames()`.
   - `apply`: does not check. An exception here deletes the new workspace, so all checks belong in `read`.
2. Add it to `WorkspaceFileParts.OF_GRAPH` or `OF_WORKSPACE` where it can be applied.
3. Bump the minor `FORMAT_VERSION` and follow the compatibility rules above.

The export and import services need no change.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/archive/`:

- `WorkspaceArchiveRoundTripTest`: export, import, compare
- `WorkspaceArchiveFormat10CompatibilityTest`, `WorkspaceArchiveFormat11CompatibilityTest`: fixtures in `backend/src/test/resources/org/rdfarchitect/services/archive/`
- `WorkspaceArchiveFormatTest`, `LayoutIrisTest`
- `exporting/ExportWorkspaceServiceTest`, `importing/ImportWorkspaceServiceTest`, `importing/WorkspaceArchiveReaderTest`
