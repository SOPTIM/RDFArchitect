---
title: Setup
---

# Setup

Run the backend and the frontend from source. PR rules: [`CONTRIBUTING.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/CONTRIBUTING.md). Terms such as workspace and schema: [Concepts](/concepts).

## Toolchain

| Tool | Version | Notes |
| --- | --- | --- |
| Git | any recent | The repository uses submodules. |
| Java | 25 | |
| Maven | 3.9.9 or later | There is no Maven wrapper. |
| Node.js | 26 or later | |
| npm | 11 or later | |
| Apache Jena Fuseki | 5.1 or later | Optional, see [Run the backend](#run-the-backend). |
| Docker | any recent | Optional. |

## Clone

```bash
git clone --recurse-submodules https://github.com/SOPTIM/RDFArchitect.git
```

The submodules in `external/entsoe/` hold the ENTSO-E profiles used by the backend tests and the documentation screenshots:

- `CGMES-AP`: CGMES 3.0, from `entsoe/CGMES-AP`.
- `NC-AP`: the Network Code profiles, from `entsoe/NC-AP`.
- `cgmes-v2-4`: CGMES 2.4.15, from the `cgmes-v2-4` branch of `entsoe/application-profiles-library`.

In an existing clone:

```bash
git submodule update --init --recursive
```

## Run the backend

```bash
cd backend
mvn clean install
mvn spring-boot:run
```

- Runs on `http://localhost:8080`, Swagger UI at `/swagger-ui.html`.
- Expects Fuseki at `http://localhost:3030` ([quickstart](/admin-guide/installation#fuseki-quickstart)). Fuseki needs the [prefixes service](/admin-guide/fuseki#prefixes-service), and in Docker also open [admin endpoints](/admin-guide/fuseki#admin-endpoints).
- No hot reload: restart after changes. For quick feedback run single tests: `mvn -B test -Dtest=ClassName`.

Without Fuseki:

```bash
FUSEKI_ENABLED=false SNAPSHOTS_ENABLED=false mvn spring-boot:run
```

With debug output on the console and in `backend/logs/` ([Logging](/admin-guide/configuration#logging)):

```bash
LOGGING_LEVEL_ORG_RDFARCHITECT=DEBUG mvn spring-boot:run
```

## Run the frontend

```bash
cd frontend
npm install
npm run api:generate
npm run dev
```

- Runs on `http://localhost:1407` and calls the backend on port 8080 directly.
- Hot reload on every change. After changing types in `.ts` files, reload the tab.

## The generated API client {#api-client}

`npm run api:generate` generates the backend client from `frontend/openapi.json` into `frontend/src/lib/api/generated`. The output is not in git: without it the frontend does not start, and tests, lint and build fail.

Run it:

- after cloning or `npm run clean-install`
- when `frontend/openapi.json` changes, e.g. after switching branches

A stale client fails only the build, tests and lint still pass: `[MISSING_EXPORT] ... is not exported by "src/lib/api/generated/index.ts"`.

The contract covers the server and the desktop app: the export runs the backend with the `desktop` profile added and snapshots switched on. The endpoints only the desktop app has are tagged `desktop` and answer 404 on a server.

After changing a backend route or DTO, regenerate the contract and commit it. The full flow: [Adding a Feature](/developer-guide/workflow/adding-a-feature).

```bash
cd backend
mvn -B compile exec:java@export-openapi
```

## Run the desktop app from source

```bash
cd frontend && npm run build
cd ../backend
mvn -B compile
mvn -B exec:java -Dexec.mainClass=org.rdfarchitect.desktop.DesktopLauncher \
  -Dexec.args="--browser=none --desktop.user-interface=file:../frontend/build/"
```

Packaging: [Desktop App](/developer-guide/architecture/desktop-app).

## Run the full stack with Docker

```bash
cd docker
docker compose up --build
```

- Runs on `http://localhost:3000`.
- Expects Fuseki on the host: [Docker Compose](/admin-guide/installation#docker-compose).

## IDE

- **IntelliJ IDEA:** import `backend/` as a Maven project, enable annotation processing (Lombok, MapStruct) and install the Lombok plugin.
- **VS Code:** Svelte and ESLint extensions.

Formatting and pre-commit hooks: [Code Style](/developer-guide/workflow/code-style).

## Documentation site

```bash
cd docs
npm install
npm start
```

- Details: [`docs/README.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/docs/README.md).
- Screenshots: [Documentation Screenshots](/developer-guide/workflow/screenshots).
