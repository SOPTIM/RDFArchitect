---
title: Backend
---

# Backend

How the backend code is structured and which rules new code follows. Package paths are relative to `backend/src/main/java/org/rdfarchitect/`.

## Layers

Hexagonal (ports and adapters) layout. Dependencies point inwards only:

```mermaid
flowchart TD
    subgraph api["api/"]
        ctl["controller/: REST controllers"]
        dto["dto/: request and response shapes"]
    end
    uc["services/: *UseCase interfaces"]
    svc["services/: service implementations"]
    dbp["database/DatabasePort"]
    snp["database/SnapshotPort"]
    gitp["git/: GitRepositoryPort, GitBrowsePort and GitExportPort"]
    mem["database/inmemory/: InMemoryDatabaseAdapter"]
    fb["database/snapshots/: FallbackSnapshotAdapter"]
    http["database/implementations/http/: HttpConnectionImpl"]
    jgit["git/jgit/: JGitRepositoryAdapter"]
    fuseki[("Apache Jena Fuseki")]
    githost[("Git hosts")]

    ctl --> uc
    ctl --> dto
    svc -. implements .-> uc
    svc --> dbp
    svc --> snp
    svc --> gitp
    mem -. implements .-> dbp
    fb -. implements .-> snp
    mem --> http
    fb --> http
    http --> fuseki
    jgit -. implements .-> gitp
    jgit --> githost
```

Naming in the code is older than the terms in the app: a workspace is often called *dataset* (`WorkspaceRESTController`, `ListDatasetsUseCase`) and a schema *graph* (`GraphIdentifier`, `ListGraphsUseCase`).

## Use case interfaces

- Every action is a `*UseCase` interface with one method, e.g. `ListDatasetsUseCase.listDatasets()`.
- Controllers depend only on use case interfaces.
- Existing code has deviations (use cases with several methods, packages by operation, inline queries). New code does not copy them.

## Services

Services live in `services/<feature>/`. One service implements several use cases when they share state, ports or transaction boundaries, e.g. `services/select/QueryDatasetService`.

## The database port {#database-port}

`DatabasePort` is the only way to the workspaces. Its adapter, `InMemoryDatabaseAdapter`, keeps one `SessionDataStore` per HTTP session in memory.

- Schemas, custom diagrams, layout and namespaces of a workspace are reachable only through a workspace transaction (`databasePort.beginTransaction(...)`). Transactions, commit messages and undo: [Change History](/developer-guide/internals/change-history).
- `database/implementations/http/` talks to Fuseki over the SPARQL 1.1 protocol and the Graph Store Protocol (`HttpConnectionImpl`).
- With `fuseki.enabled`, each new session loads all non-snapshot Fuseki datasets as workspaces (`DatasetSessionListener`). Configuration keys: [Configuration](/admin-guide/configuration#backend-settings).
- Snapshots go through `SnapshotPort`: Fuseki first, in memory as fallback. Details: [Snapshots](/developer-guide/internals/snapshots).

## Git ports {#git-port}

`git/GitRepositoryPort` reads a folder directly. `git/GitBrowsePort` lists branches and opens temporary snapshots for previews. `git/GitExportPort` commits files to a branch and pushes them. `git/jgit/JGitRepositoryAdapter` implements all three ports. Only code in `git/jgit/` uses JGit.

`GitBrowseService` and `ImportWorkspaceFromGitService` share a `GitPreviewStore` in `services/git/importing/`. It manages one pending fetch or snapshot per session. The import job reads the selected folder from that snapshot and stores the workspace source as `models/git/GitLink` through `DatabasePort`. `ExportWorkspaceToGitService` in `services/git/exporting/` sets the same link after an export. See [Git Import](/developer-guide/internals/git-import).

## REST controllers

Controllers are thin. `WorkspaceRESTController` shows the skeleton.

- One controller per resource path tier: `api/workspaces`, `api/workspaces/{workspaceName}/schemas`, and so on. A controller does not span tiers.
- Annotation conventions (`@Operation` on every endpoint): [REST API](/developer-guide/architecture/overview#rest-api).
- Log on receive and on respond, with the URL and the workspace and schema names where they apply.
- Use cases are constructor-injected with `@RequiredArgsConstructor` (Lombok). No field injection.
- The `Origin` header goes into a parameter called `originURL`. It is logged, never used for authorisation; the server has no authentication of its own.
- Exceptions in the `desktop` profile: the controllers in `api/controller/desktop/` serve `api/desktop/**` and read no `originURL`, since only the app's own windows and launcher call them. `desktop/RuntimeConfigController` serves the static `/env.js` without a use case.

## DTOs and mapping

- DTOs live in `api/dto/`, grouped by feature.
- They are data carriers without behaviour: Lombok `@Data`, `@Value` or `@Builder`, or records.
- MapStruct generates DTO-to-domain mappers: add a `*Mapper` interface next to a new DTO.

## Exception handling

- Domain exceptions live in `exception/<area>/`.
- An exception that needs a status other than 500 extends `ResponseStatusException` and sets its status.
- `exception/handlers/GenericExceptionHandler` turns unexpected exceptions into a 500.
- Servlet filters run outside of it: a filter that rejects a request calls `sendError` with the status instead of throwing.

## SPARQL templates

- Parameterised queries live in `src/main/resources/sparql-templates/` and are loaded with `SparqlTemplateLoader`. No queries built by string concatenation in Java.
- A new `.sparql` file starts with a `#` comment that says what it does and which parameters it expects.
- Queries over a whole schema should not contain a hash join. For a hash join, Jena reads all matches of one operand in the schema, in the worst case again for every result row.
  - `Algebra.optimize(Algebra.compile(query))` shows the plan. Hash joins appear as `join` and `leftjoin`; `sequence` and `conditional` look up each row instead.
  - A typical cause is an `OPTIONAL` nested in another one that binds a variable which can already be bound. A `UNION` in a nested group can cause one too.
  - `SearchServiceTest` checks the plans of the search queries.
- The migration templates in `sparql-templates/migration/`: [Migration](/developer-guide/internals/migration).

## Apache Jena

- `Model` (high-level API) is used for read-side work in services, `Graph` (low-level triple API) in `database/`, `rdf/` and the in-memory adapter.
- `rdf/` holds the project's own helpers. Use them instead of Jena's defaults where they exist:
  - `rdf/graph/wrapper/`: delta-backed graphs, which the change history builds on, and `SortedGraph`.
  - `rdf/model/wrapper/CimSortedModel`: writes statements in the order CIM tooling expects.
  - `rdf/merge/`, `rdf/formatter/`, `RDFUtils`, `RDFFileLanguages`: merging, result formatting, RDF syntaxes and file extensions.

## Import jobs {#import-jobs}

Schema files (`GraphBulkContentRESTController`), Enterprise Architect XMI (`XmiImportRESTController`), workspace files (`WorkspaceFileRESTController`) and Git folders (`GitImportRESTController`) use background jobs (`ImportJobUseCase`, `ImportJob`).

- The upload returns a job id at once; the work runs in the background.
- The frontend polls `GET api/workspaces/{workspaceName}/imports/{jobId}` (`lib/utils/importJob.svelte.js`).
- `PUT .../{jobId}/prefix-resolutions` answers contested namespace prefixes, `DELETE .../{jobId}` cancels.
- A cancelled file import keeps the schemas stored so far; a cancelled package import stores nothing.
- Git import (`ImportIntoNewWorkspaceUseCase`) selects the import type after reading the folder. A workspace file is imported atomically and can hold zero schemas. A schema import keeps the new workspace only if it completes and stores at least one schema.

```mermaid
stateDiagram-v2
    [*] --> RUNNING: job started
    RUNNING --> SCANNING_PREFIXES: graph import scans prefixes
    SCANNING_PREFIXES --> AWAITING_PREFIX_RESOLUTION: contested prefixes
    SCANNING_PREFIXES --> RUNNING: first file starts
    AWAITING_PREFIX_RESOLUTION --> RUNNING: PUT prefix-resolutions, or cancel
    RUNNING --> CHECKING_SCHEMAS: Git workspace committed
    CHECKING_SCHEMAS --> COMPLETED: comparison reported
    RUNNING --> COMPLETED: work done
    RUNNING --> CANCELLED: work done after a cancel
    RUNNING --> FAILED: exception or rejected workspace file
    COMPLETED --> [*]
    CANCELLED --> [*]
    FAILED --> [*]
    note right of SCANNING_PREFIXES
        The job can also end from here
        if no file starts.
    end note
```

## Feature internals

- Workspace transactions, changelog, undo: [Change History](/developer-guide/internals/change-history).
- SHACL shapes (`shacl/`): [SHACL Generation](/developer-guide/internals/shacl-generation).
- Validation (`services/validation/`): [Validation](/developer-guide/internals/validation).
- Schema comparison (`services/compare/`): [Schema Comparison](/developer-guide/internals/schema-comparison).
- Migration wizard services, migration script and report: [Migration](/developer-guide/internals/migration).
- HTML and AsciiDoc documentation: [Documentation Export](/developer-guide/internals/documentation-export).
- The `.rdfa` workspace file (`services/archive/`): [Workspace File](/developer-guide/internals/workspace-file).
- Diagram layout (`dl/`): [Diagram Layout](/developer-guide/mappings/diagram-layout).
- XMI import (`xmi/`): [XMI Import Mapping](/developer-guide/mappings/xmi-import-mapping).
- The `desktop/` package: [Desktop App](/developer-guide/architecture/desktop-app).
