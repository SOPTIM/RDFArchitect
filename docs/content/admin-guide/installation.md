---
title: Installation
---

# Installation

Install RDFArchitect as a server with Docker. The desktop app needs no installation by an administrator: [Getting Started](/getting-started). Running from source: [Setup](/developer-guide/setup).

## Requirements

- Docker with Docker Compose.
- Optional: Apache Jena Fuseki 5.1 or later as snapshot store ([quickstart](#fuseki-quickstart)). Running without it: [Fuseki](/admin-guide/fuseki).

## Docker Compose

`docker/docker-compose.yaml` builds the backend and frontend images from source and adds an nginx gateway:

```bash
git clone https://github.com/SOPTIM/RDFArchitect.git
cd RDFArchitect/docker
docker compose up --build
```

- Opens on `http://localhost:3000`.
- The first start builds both images and takes a few minutes.
- Expects Fuseki on the Docker host at port 3030 (`DATABASE_HTTP_ENDPOINT: http://host.docker.internal:3030`).
- On Linux (Docker Engine), `host.docker.internal` does not resolve by default. Add `extra_hosts: ["host.docker.internal:host-gateway"]` to the backend service.
- Without Fuseki, add `FUSEKI_ENABLED: "false"` (and optionally `SNAPSHOTS_ENABLED: "false"`) under `backend.environment`.
- Stop with `Ctrl+C`, then `docker compose down`.

## Fuseki quickstart {#fuseki-quickstart}

A local Fuseki for evaluation and development, from the standalone distribution (needs Java 17 or later):

1. Download `apache-jena-fuseki-5.x.y.zip` (5.1 or later) from [jena.apache.org/download](https://jena.apache.org/download/) and unpack it.
2. Start it once to create its run directory `run/`, then stop it:

   ```bash
   cd apache-jena-fuseki-5.x.y
   ./fuseki-server
   ```

   On Windows: `fuseki-server.bat`.
3. Add the prefixes service to `run/templates/config-tdb2` ([Fuseki](/admin-guide/fuseki#prefixes-service)).
4. If the backend runs on another machine or in Docker, open the admin endpoints in `run/shiro.ini` ([Fuseki](/admin-guide/fuseki#admin-endpoints)).
5. Start `./fuseki-server` again. It listens on `http://localhost:3030`.

Production setup: [Fuseki](/admin-guide/fuseki).

## Production notes {#production-notes}

- Run backend, frontend, gateway and Fuseki as separate services. The compose file is a starting point.
- Put a reverse proxy with authentication in front of the gateway ([Security](/admin-guide/security)).
- Set the session cookie flags for HTTPS ([Configuration](/admin-guide/configuration#session-cookie)).
- If users open the frontend on another origin than the API, set `FRONTEND_URL` on the backend to it (CORS).
- Keep Fuseki's data on a persistent volume ([Fuseki](/admin-guide/fuseki)).

### File upload size {#file-upload-size}

The backend accepts uploads up to 256 MB ([Configuration](/admin-guide/configuration#upload-size)). Every proxy in front of it must allow at least as much:

- nginx: `client_max_body_size`. The compose gateway sets `256m` in `docker/nginx.local.conf`; nginx's own default is 1 MB.
- A request over a proxy's limit fails with `413 Payload Too Large` before it reaches the backend.

### Request timeout {#request-timeout}

The [import from Git](/user-guide/importing#git-import) reads the repository within the request, for up to `git.import.timeout` (45 s, [Configuration](/admin-guide/configuration#git-import)). Every proxy in front of the backend must wait longer for an answer:

- nginx: `proxy_read_timeout`, 60 s by default. `docker/nginx.local.conf` keeps the default.
- A proxy that gives up earlier answers `504 Gateway Timeout`, while the backend still starts the import.

## Verify the installation {#verifying}

1. Open `http://localhost:3000` (or your host) and click **Open Editor**.
2. Import a small schema with **File > Import > Schema (RDFS)**. It appears in the navigation tree.
3. Create a snapshot with **File > Share Snapshot** and open the link in a private browser window. If it opens, snapshots work.
4. Check the backend log for `Primary snapshot store`. If it appears, the snapshot went to memory instead of Fuseki ([Troubleshooting](/admin-guide/troubleshooting)).
5. Optional: Swagger UI documents the REST API at `http://<backend>:8080/swagger-ui.html`. The gateway forwards only `/api`, so in the compose setup publish the backend port to reach it (`ports: ["8080:8080"]`).
