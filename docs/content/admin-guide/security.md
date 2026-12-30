---
title: Security
---

# Security

Decide how to protect an RDFArchitect server, its snapshot links and its snapshot store.

## Authentication and network {#authentication}

RDFArchitect has no login, no user management and no permissions. Anyone who can reach the server can use it, and each browser session has its own workspaces.

- Run it only on a trusted network, for example an intranet. It is not designed to face the internet.
- For more than a small trusted group, put a reverse proxy with authentication in front of the gateway, for example:
  - OAuth2 Proxy against your identity provider;
  - Traefik with forward-auth;
  - a Kubernetes Ingress with OIDC, for example through `oauth2-proxy`.
- Expose only the gateway or proxy. Keep the backend port (8080) and Fuseki (3030) unreachable from users.
- The session cookie is `http-only` by default, so scripts in the page cannot read it. They can still get the session id, the cookie's value, from `GET /api/session`.
- Behind HTTPS, set the session cookie to `secure` ([Configuration](/admin-guide/configuration#session-cookie)).

## Snapshot links {#snapshot-links}

Anyone who has a snapshot link can open the snapshot, without any login.

- Treat links to unreleased profiles as confidential.
- The token in the link is random (16 bytes), so links cannot be guessed.
- To revoke a link, delete the snapshot dataset in Fuseki ([Fuseki](/admin-guide/fuseki#delete-a-snapshot)).
- To allow no snapshots at all, switch them off ([Configuration](/admin-guide/configuration#switching-off-share-snapshot)).

## Git import {#git-import}

The [import from Git](/user-guide/importing#git-import) makes the backend fetch from the Git host a user enters.

- Without `git.import.allowed-hosts`, the backend fetches from every host it can reach, also in its own network, and follows redirects. Set the allowed hosts, limit its outgoing connections in the network, or switch the import off ([Configuration](/admin-guide/configuration#git-import)).
- Only `https://` and `http://` URLs are accepted, without credentials, query or fragment. Time and download size of each import are limited, and so is listing the branches: the same time limit, at most 32 MB per answer, one listing per session and eight at once on the server.
- Previews of fetched branches stay on disk for up to ten minutes. All sessions together take at most `git.import.max-preview-storage` (5 GB by default). Anyone who can reach the server can use up this space with new sessions, and other users then have to wait for a preview. Imports without a preview come on top, each with up to `git.import.max-size` while it runs. Restrict the access or switch the import off on a public server ([Configuration](/admin-guide/configuration#git-import)).
- The [export to Git](/user-guide/exporting#git-export) sends a token with write access through the backend. It is not stored and not logged. Recommend tokens limited to one repository.
- The Git configuration of the user the backend runs as (`~/.gitconfig`) applies. Keep settings such as `url.*.insteadOf` or `http.sslVerify = false` out of it.
- The browser supplies the access token separately for branch discovery and preview. The backend sends it only to the host the user entered. It is not stored and not logged, but the server operator could read it. Recommend read-only tokens for one repository, and serve RDFArchitect over HTTPS.

## Fuseki

- Keep Fuseki on a private network that only the backend reaches. It is protected by network, not by login: the backend needs the admin endpoints and sends no credentials ([Fuseki](/admin-guide/fuseki#admin-endpoints)).
- Snapshots are read-only only in RDFArchitect. Anyone with access to Fuseki can change or delete them ([Fuseki](/admin-guide/fuseki#read-only-snapshots)).
- Anyone who can reach the API can write a schema into Fuseki through `writeToDatabase` ([Fuseki](/admin-guide/fuseki)). With `fuseki.enabled`, it then appears in every new session.

## Embedding

Embedding RDFArchitect in another application weakens cookie protection and can hand the session id to the embedding page. Read [Embedding](/admin-guide/configuration#embedding) before you switch it on.

## Desktop app

- Listens on `127.0.0.1` only, so other computers cannot reach it.
- Answers only requests addressed to `127.0.0.1` or `localhost`, and rejects changing requests from other origins. Web pages open in the user's browser cannot use it.
- Its API needs an access token that each start creates anew. Only the user who started the app can read it, so other users of the same computer cannot open its windows or reach its workspaces and files. Details: [Access token](/developer-guide/architecture/desktop-app#access-token).
- Swagger UI and the snapshot endpoints are off.

## Reporting vulnerabilities

See [`SECURITY.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/SECURITY.md).
