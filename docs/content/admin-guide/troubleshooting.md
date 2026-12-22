---
title: Troubleshooting
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Troubleshooting

Find the logs and fix common problems of a server or the desktop app. Problems with a single feature are described on its page in the [User Guide](/user-guide/editor).

## Logs {#logs}

<Tabs groupId="platform" queryString>
<TabItem value="desktop" label="Desktop app" default>

`logs/rdfarchitect.log` in the data directory ([Configuration](/admin-guide/configuration#desktop-data-directory)). If the app cannot start, it shows a message naming the log folder.

More detail: start the app with `--logging.level.org.rdfarchitect=DEBUG` ([Logging](/admin-guide/configuration#logging)).

</TabItem>
<TabItem value="server" label="Server">

**Backend** (Log4j 2):

- On stdout: `docker compose logs backend`.
- Files in `logs/` in the working directory (`/app/logs` in the image): `info-all.log`, and `info-rdfa.log` for RDFArchitect's own classes. Rolled over at each start and at 10 MB; the last five old files of each are kept. Mount a volume on `/app/logs` to keep them when the container is recreated.
- INFO and above are logged. More detail: `LOGGING_LEVEL_ORG_RDFARCHITECT=DEBUG` ([Logging](/admin-guide/configuration#logging)).
- Every REST call is logged at INFO with its path and the calling origin.

**Frontend:** errors appear in the browser's developer console. The nginx access log of the frontend container is on stdout (`docker compose logs frontend`).

</TabItem>
</Tabs>

## Health checks {#health-checks}

- Backend: no health endpoint. Check that the gateway answers on `/`. Do not probe `/api/...`: each probe without a cookie creates a session, and with `fuseki.enabled` the session loads all Fuseki datasets.
- Fuseki: `/$/ping` (HTTP 200 with a timestamp), `/$/metrics` (Prometheus format).

## Server problems

**The backend cannot reach Fuseki.**

- The backend log shows `Ping failed against endpoint: <url>` and, for snapshots, `Primary snapshot store is unavailable`.
- Check `database.http.endpoint` (`DATABASE_HTTP_ENDPOINT`). On Linux (Docker Engine), the compose file's `host.docker.internal` needs an `extra_hosts` entry ([Installation](/admin-guide/installation#docker-compose)).
- From the backend container, `http://<endpoint>/$/ping` must answer with HTTP 200.
- Without Fuseki, set `FUSEKI_ENABLED=false` ([Configuration](/admin-guide/configuration#backend-settings)).

**`403 Forbidden` from Fuseki, or snapshot links stop working after a backend restart.**

Fuseki refuses its admin API to the backend, and snapshots fall back to memory. The backend log shows `Primary snapshot store reported itself available but rejected the snapshot`. Open the admin endpoints for the backend: [Fuseki](/admin-guide/fuseki#admin-endpoints).

**A snapshot link shows "Could not load snapshot".**

- The snapshot was kept in memory and the backend has restarted since (see above), or the dataset was deleted.
- The dataset has no prefixes endpoint: the backend log shows `Failed to access prefixes from endpoint`. See [prefixes service](/admin-guide/fuseki#prefixes-service).

**`413 Payload Too Large` on import.**

A proxy in front of the backend refuses the upload. Raise its limit and, for files over 256 MB, the backend's: [Installation](/admin-guide/installation#file-upload-size).

**In an embedding application, imported schemas disappear.**

The browser does not send the session cookie into the iframe. Set `same-site: none` and `secure: true`: [Embedding](/admin-guide/configuration#embedding).

**Requests fail with `Timeout: could not acquire lock`.**

Another request held the workspace longer than `graph.lockTimeoutSeconds` (default 30), for example a large import. Retry; if it happens often with large models, raise the value ([Configuration](/admin-guide/configuration#backend-settings)).

**Users see the old version after an upgrade.**

The browser cached `index.html`: [Upgrading](/admin-guide/upgrading).

**The app shows "Backend unreachable".**

The frontend cannot reach the backend. Check that the backend container runs and that the gateway forwards `/api` to it. With a backend on another origin, `PUBLIC_BACKEND_URL` on the frontend and `FRONTEND_URL` on the backend must match the real addresses ([Configuration](/admin-guide/configuration)).

## Desktop app problems

**A window says "RDFArchitect has stopped".**

The app was ended or crashed. Start RDFArchitect again, then click **Reload** in the window. Unsaved work is offered under **Restore Unsaved Workspaces** at the next start ([Saving Workspaces](/user-guide/saving-workspaces)).

**The window does not open.**

- Without Chrome, Edge, Brave or Chromium the editor opens in the default browser.
- Start with `--browser=none` and open the printed address yourself ([Configuration](/admin-guide/configuration#desktop-options)).

**Settings or storage seem lost.**

The usual port 17407 was taken, so the app used another one, and the browser keeps settings per port. Close the program that uses the port, or the older RDFArchitect version that still runs.

## Getting help

See [`SUPPORT.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/SUPPORT.md).
