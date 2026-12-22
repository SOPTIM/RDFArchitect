---
title: Architecture Overview
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Architecture Overview

How the repository is laid out, which components run, and how a request travels through them. Terms such as workspace and schema: [Concepts](/concepts).

## Repository layout

```
.
|-- backend/                   Spring Boot REST service (Java, Maven)
|   |-- src/main/java/org/rdfarchitect/
|   |   |-- api/               REST layer: controllers and DTOs
|   |   |-- services/          use cases and their implementations
|   |   |-- database/          in-memory workspace store, Fuseki connection, snapshots
|   |   |-- context/           per-request and per-session state (session id, user settings, migration)
|   |   |-- models/            domain models (CIM, changelog, search) and their SPARQL access
|   |   |-- rdf/               Jena helpers (graph wrappers, sorted output, merging)
|   |   |-- shacl/             SHACL generation
|   |   |-- dl/                diagram layout (positions of classes, edges, labels)
|   |   |-- xmi/               Enterprise Architect XMI import
|   |   |-- desktop/           desktop app launcher and desktop-only beans
|   |   |-- exception/         application exceptions and the exception handler
|   |   |-- config/            Spring configuration
|   |   |-- filters/           servlet filters (session context, workspace access, transactions)
|   |   |-- listeners/         session listener
|   |   |-- Launcher.java      Spring Boot entry point
|   |   `-- OpenApiSpecExport.java  writes frontend/openapi.json
|   `-- src/main/resources/
|       |-- application*.yml   configuration
|       `-- sparql-templates/  parameterised SPARQL used by services
|-- frontend/                  SvelteKit app (Svelte 5)
|   |-- openapi.json           committed REST contract
|   |-- eslint-rules/          custom ESLint rules
|   |-- tests/                 Vitest tests
|   `-- src/
|       |-- routes/            pages and the dialogs they open
|       `-- lib/
|           |-- api/           client config; generated/ is git-ignored
|           |-- stores/        stores around the generated client
|           |-- models/        DTO types, reactive wrappers, validity rules
|           |-- rendering/     SvelteFlow diagram (and the Mermaid renderer, deprecated and marked for removal)
|           |-- components/    reusable UI parts, bits-ui wrappers
|           |-- desktop/       desktop app only: saving, recovery, heartbeat
|           |-- embedding/     session handshake with a host application
|           |-- monaco/        Monaco Turtle editor and highlighting
|           `-- sharedState.svelte.js  global selections
|-- desktop/                   desktop packaging: build.sh, icons, signature check
|-- docker/                    Compose stack: gateway, frontend, backend
|-- docs/                      this documentation site
|-- external/
|   `-- entsoe/                ENTSO-E application profiles (git submodules, test data)
|-- .github/                   workflows, scripts, issue and PR templates, governance
|-- .pre-commit-config.yaml    pre-commit hooks
|-- AGENTS.md                  rules for coding agents
`-- CHANGELOG.md               generated at release
```

Backend and frontend never import from each other; the REST API is their only contract.

## Components

<Tabs groupId="platform" queryString>
<TabItem value="desktop" label="Desktop app" default>

```mermaid
flowchart LR
    window["Browser window"] -->|"127.0.0.1, default port 17407"| app["Backend serving the built UI"]
```

</TabItem>
<TabItem value="server" label="Server">

```mermaid
flowchart LR
    browser["Browser"] -->|"port 3000"| gateway["Gateway (nginx)"]
    gateway -->|"/api"| backend["Backend (Spring Boot, 8080)"]
    gateway -->|"everything else"| frontend["Frontend (nginx, static UI, 80)"]
    backend -->|"SPARQL, Graph Store Protocol, admin API"| fuseki[("Fuseki 3030, optional: snapshots, workspaces at session start")]
```

</TabItem>
</Tabs>

- Frontend, backend, gateway and Fuseki, with their ports in production: [Administration](/admin-guide/overview#components).
- In development there is no gateway: the frontend calls the backend directly ([Setup](/developer-guide/setup#run-the-frontend)).
- Workspaces live in the backend's memory, one set per HTTP session: [Backend](/developer-guide/architecture/backend#database-port).
- Fuseki stores snapshots and, if enabled, the workspaces loaded at session start. Setup: [Fuseki](/admin-guide/fuseki).
- The desktop app is the backend serving the built frontend itself, on `127.0.0.1`. Details: [Desktop App](/developer-guide/architecture/desktop-app).

## Request flow

1. A page or store calls the generated API client, which sends the session cookie (`RDFA_SESSION_ID`).
2. Servlet filters in `filters/` set up the request: `SessionContextFilter` puts session id and user settings into thread-locals (`context/`), `DatasetFilter` rejects workspaces the session does not have, `StaleTransactionFilter` closes a transaction a request left open and logs it as an error.
3. The controller calls a use case interface. The service opens a workspace transaction on `DatabasePort`.
4. The controller returns a DTO.

```mermaid
sequenceDiagram
    participant C as API client (page or store)
    participant F as Servlet filters
    participant Ctl as Controller
    participant S as Service
    participant DB as DatabasePort

    C->>F: request with cookie RDFA_SESSION_ID
    Note over F: 1. StaleTransactionFilter<br/>2. SessionContextFilter: session id, user settings<br/>3. DatasetFilter: checks /api/workspaces/{name}
    alt workspace not in this session
        F-->>C: rejected (DatasetAccessDeniedException)
    else
        F->>Ctl: request
        Ctl->>S: use case method
        S->>DB: beginTransaction(workspace, READ or WRITE)
        DB-->>S: WorkspaceTransaction
        S-->>Ctl: result
        Ctl-->>C: DTO as JSON
    end
    Note over F: thread-locals cleared<br/>a transaction left open is rolled back
```

## REST API {#rest-api}

- All endpoints are under `/api`.
- Swagger UI: `/swagger-ui.html` on the backend, OpenAPI document: `/v3/api-docs`. Both are switched off in the desktop app.
- `frontend/openapi.json` is the committed contract. `OpenApiSpecExport` writes it (`mvn -B compile exec:java@export-openapi`), CI fails if it differs from the controllers. The frontend client is generated from it: [The generated API client](/developer-guide/setup#api-client).
- The desktop-only endpoints under `/api/desktop` are part of the contract, with the tag `desktop`. On a server they answer 404: [Desktop App](/developer-guide/architecture/desktop-app#how-it-runs).

Swagger UI documents the whole REST API in the definition **All operations**. The definition **Public API** (`/v3/api-docs/public`) shows only the public operations. Conventions:

- Every endpoint has `@Operation` with `summary`, `description` and `tags`.
- `@PublicApi` marks operations external tools may rely on. It adds the operation to the definition **Public API** and marks it with `"x-public-api": true` in every OpenAPI document. Adding or removing it changes the [Public API](/reference/public-api) and needs `PublicApiTest` updated.
- Parameters have `@Parameter(description = ...)`.
- DTO fields whose meaning is not obvious have `@Schema(description = ...)`.
- CI does not check these annotations; reviewers do.

What counts as a breaking change to the API: [Releases](/developer-guide/workflow/releases#breaking-changes).
