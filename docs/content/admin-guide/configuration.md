---
title: Configuration
---

# Configuration

Configure the backend, the frontend container and the desktop app.

## How configuration works {#how-it-works}

The backend is a Spring Boot application. Its defaults are in `backend/src/main/resources/`:

| File | Contains |
| --- | --- |
| `application.yml` | upload limits, session cookie, attributes; imports the files below |
| `application-database.yml` | `database.*`, `fuseki.*`, `snapshots.*` |
| `application-frontend.yml` | `frontend.*` |
| `application-graph.yml` | `graph.*` |
| `application-schema.yml` | `schema.*` |
| `application-rendering.yml` | `rendering.*` (internal, do not change) |
| `application-desktop.yml` | Spring profile `desktop`, active only in the desktop app |

`application.yml` imports the other files with `spring.config.import`, so they always apply. Only `application-desktop.yml` is a Spring profile.

Override any key at runtime, without rebuilding:

- **Environment variable:** uppercase, `.` becomes `_`, `-` is dropped. `database.http.endpoint` becomes `DATABASE_HTTP_ENDPOINT`, `graph.maxVersions` becomes `GRAPH_MAXVERSIONS`, `server.servlet.session.cookie.same-site` becomes `SERVER_SERVLET_SESSION_COOKIE_SAMESITE`.
- **Lists and maps** (`schema.stereotypes`, `schema.namespaces`): as JSON in `SPRING_APPLICATION_JSON`, for example `SPRING_APPLICATION_JSON='{"schema":{"namespaces":{"ex":"http://example.org/"}}}'`. A list given this way replaces the whole default list. Map entries are added to the defaults.
- **Desktop app:** command-line option `--<key>=<value>` ([Desktop app](#desktop-app)).

## Backend settings {#backend-settings}

| Key | Default | Meaning |
| --- | --- | --- |
| `database.http.endpoint` | `http://localhost:3030` | Fuseki base URL |
| `fuseki.enabled` | `true` | Load every Fuseki dataset whose name does not start with `SNAPSHOT_` as a workspace into each new session. These workspaces open read-only; changes stay in the session. `false`: sessions start empty and Fuseki is not asked |
| `database.defaultDataset` | `default` | Fuseki dataset for writes that name no dataset; no feature uses it |
| `snapshots.enabled` | `true` | Share Snapshot and its endpoints ([Switching off Share Snapshot](#switching-off-share-snapshot)) |
| `git.import.enabled` | `true` | Import of workspaces from Git, export to Git and their endpoints ([Git import](#git-import)) |
| `git.import.timeout` | `45s` | How long reading a repository may take, from the first request to the Git host on |
| `git.import.max-size` | `500MB` | Maximum size of the fetched repository and, separately, of the files read from the selected folder |
| `git.import.max-preview-storage` | `5GB` | Disk space for the previews of all sessions together. Values below `git.import.max-size` count as that size |
| `git.import.allowed-hosts` | empty | Git hosts the import may connect to, also through redirects. Empty: every host |
| `frontend.url` | `http://localhost:1407` | Origin allowed to call the API cross-origin (CORS). Set it to the address users open |
| `frontend.accessRoute` | `/api` | Path prefix the CORS rule applies to |
| `graph.maxVersions` | `256` | Changes kept in the history of a workspace ([History](/user-guide/history)) |
| `graph.lockTimeoutSeconds` | `30` | How long a request waits for a workspace another request is changing, before it fails with `Timeout: could not acquire lock` |
| `schema.stereotypes` | `concrete`, `enumeration` (UML namespace), `Primitive`, `CIMDatatype`, `Entsoe` | Stereotypes always offered for a schema, in addition to those used in it |
| `schema.namespaces` | `uml`, `cim` (`http://iec.ch/TC57/CIM100#`), `cims`, `dct`, `dcat` | Namespaces every new workspace starts with, in addition to standard ones such as `rdf` and `rdfs`. Also used to shorten IRIs in the migration report |
| `attributes.newValuesBlankNode` | `false` | `true`: new fixed and default values of attributes are stored as blank-node wrappers instead of plain literals. Existing values keep their form |

### Session cookie {#session-cookie}

Workspaces belong to the backend session, which the browser keeps in a cookie.

| Key | Default | Production |
| --- | --- | --- |
| `server.servlet.session.cookie.name` | `RDFA_SESSION_ID` | |
| `server.servlet.session.cookie.secure` | `false` | `true` behind HTTPS |
| `server.servlet.session.cookie.http-only` | `true` | `true`; the frontend does not read this cookie |
| `server.servlet.session.cookie.same-site` | `lax` | `lax` or `strict`; `none` only for [embedding](#embedding) |
| `server.servlet.session.cookie.max-age` | `365d` | |
| `server.servlet.session.timeout` | `365d` | How long an unused session is kept. After it expires, the browser starts a new session |

### Upload size {#upload-size}

| Key | Default |
| --- | --- |
| `spring.servlet.multipart.max-file-size` | `256MB` |
| `spring.servlet.multipart.max-request-size` | `256MB` |
| `server.tomcat.max-swallow-size` | `256MB` |

To allow larger files, raise all three and the limit of every proxy in front of the backend ([Installation](/admin-guide/installation#file-upload-size)).

### Logging {#logging}

The backend and the desktop app log at `INFO` and above. For more detail, set the level of a logger and restart:

| Key | Environment variable | Meaning |
| --- | --- | --- |
| `logging.level.org.rdfarchitect` | `LOGGING_LEVEL_ORG_RDFARCHITECT` | Level of RDFArchitect's own classes, for example `DEBUG` |
| `logging.level.<package>` | `LOGGING_LEVEL_<PACKAGE>` | Level of a library, for example `LOGGING_LEVEL_ORG_APACHE_JENA=DEBUG` |
| `logging.level.root` | `LOGGING_LEVEL_ROOT` | Level of everything without a level of its own |
| `logging.config` | `LOGGING_CONFIG` | Path of a Log4j 2 configuration file that replaces the built-in one |

- Levels: `ERROR`, `WARN`, `INFO`, `DEBUG`, `TRACE`.
- The additional messages go to the same places as all others: stdout and the log files ([Logs](/admin-guide/troubleshooting#logs)).
- `DEBUG` and `TRACE` write a lot, including SPARQL queries and their results, and slow the backend down. Prefer single packages to `root`, and reset the level afterwards.
- **Warning:** with `root` or the Tomcat packages (`org.apache.catalina`, `org.apache.coyote`, `org.apache.tomcat`) at `TRACE`, the log contains the session cookie of each request. Anyone who can read it can take over the session. Do not share such a log, and delete it afterwards.
- With Docker Compose, add the variable to the `environment` of the backend.
- An environment variable sets the level of packages only. For a single class, use `SPRING_APPLICATION_JSON`, for example `'{"logging":{"level":{"org.rdfarchitect.database.inmemory.TransactionCoordinator":"DEBUG"}}}'`.
- Desktop app: `--logging.level.org.rdfarchitect=DEBUG` ([Command-line options](#desktop-options)). `logging.config` cannot be changed there.

## Frontend runtime config {#frontend}

Set these variables on the frontend container. It writes them into `env.js` at start (`frontend/docker-entrypoint.sh`).

| Variable | Default | Meaning |
| --- | --- | --- |
| `PUBLIC_BACKEND_URL` | empty | Origin of the backend. Empty: the same origin as the frontend, as behind the gateway. The frontend appends `/api/...` itself |
| `PUBLIC_SHARE_SNAPSHOT_ENABLED` | `true` | Show **Share Snapshot** in the menus |
| `PUBLIC_GIT_IMPORT_ENABLED` | `true` | Offer the import of workspaces from Git and the export to Git ([Git import](#git-import)) |
| `PUBLIC_EMBED_SESSION_HANDSHAKE` | `false` | Hand the session id to an embedding page ([Embedding](#embedding)) |
| `PUBLIC_APP_VERSION` | set by the release build | Version shown on the home page |
| `PUBLIC_COMMIT_SHA` | set by the release build | Commit shown on the home page |
| `PUBLIC_REPOSITORY_URL` | set by the release build | Repository linked from the home page |
| `PUBLIC_DEPLOYMENT_ENVIRONMENT` | empty | Label shown on the home page, for example `test` |

## Switching off Share Snapshot {#switching-off-share-snapshot}

For a deployment without a snapshot store, or one that must not keep snapshots, switch it off on both sides:

- backend: `SNAPSHOTS_ENABLED=false` removes the snapshot endpoints;
- frontend: `PUBLIC_SHARE_SNAPSHOT_ENABLED=false` removes **Share Snapshot** from the menus.

The desktop app runs this way.

## Embedding in another application {#embedding}

Host applications can show RDFArchitect in an `<iframe>`, for example the [CIMNotebook](https://opencgmes.soptim.de/cimnotebook/overview) VS Code extension.

What a host may rely on (REST operations, handshake, URLs): [Public API](/reference/public-api).

**Session cookie.** With the default `same-site: lax`, the browser does not send the session cookie to a cross-site `<iframe>`. Every API call then lands in a new session: imported schemas disappear and the app shows **No workspace yet**. On the embedded instance, set:

```yaml
server:
    servlet:
        session:
            cookie:
                same-site: none
                secure: true
```

- `same-site: none` requires `secure: true`. Browsers accept secure cookies from `http://localhost`, so local use works without HTTPS.
- `none` removes the protection against cross-site request forgery that `SameSite` gives. Set it only where embedding is needed.

### Letting the host read the session {#letting-the-host-read-the-session-live-workspaces}

To work with the workspaces the user is editing, a host needs the session id. The embedded app hands it over on request:

```
host -> app:  { type: "rdfa:session-request" }
app  -> host: { type: "rdfa:session", id: "<session id>" }
```

- The answer goes only to the origin that asked, and only when the app is embedded.
- Off by default. Switch it on with `PUBLIC_EMBED_SESSION_HANDSHAKE=true` on the frontend container.
- The CIMNotebook VS Code webview (an iframe) needs it. The IntelliJ tool window loads the app as a top-level page and does not.

:::warning What this exposes
The session id is the value of the session cookie. Whoever has it can read and change everything in the session. With the handshake on, any page that embeds RDFArchitect can ask for it. Trusted embedders cannot be allow-listed, because a webview's origin is not stable.

`same-site: none` already lets such a page send authenticated requests; the handshake also lets it read the answers. Switch it on only where you trust everyone who embeds the instance, and leave it off on a public deployment.
:::

## Git import {#git-import}

The [import from Git](/user-guide/importing#git-import) lets the backend fetch from Git hosts that users enter ([Security](/admin-guide/security#git-import)).

- **Limits:** the time limit covers reading the repository or listing its branches (`git.import.timeout`, for example `GIT_IMPORT_TIMEOUT=120s`). The size limit is `git.import.max-size` (for example `GIT_IMPORT_MAXSIZE=1GB`). It applies separately to the temporary Git repository and to the combined size of supported files read from the selected folder. This includes RDF files and ZIP archives skipped when opening a `.rdfa` workspace.
- **Preview storage:** the wizard keeps the fetched branch in the temporary directory of the server (`java.io.tmpdir`) until the selected files are read, the preview is cancelled or replaced, or ten minutes have passed.
  - `git.import.max-preview-storage` (for example `GIT_IMPORT_MAXPREVIEWSTORAGE=10GB`) limits the disk space of all sessions together. A running fetch counts with `git.import.max-size` until its files are deleted, a finished preview with its real size. If there is no space left, the wizard asks the user to try again later.
  - A session has at most one running fetch and one preview.
  - Imports without a preview are not counted. This applies to direct API imports and to branches above the tree limits. Each running one takes up to `git.import.max-size`.
  - The size is checked while objects arrive, so a single large object can exceed the limits for a short time.
  - Leave room for `git.import.max-preview-storage` plus one `git.import.max-size` for each parallel import without a preview.
  - If the server is killed, the next start deletes the directories left behind (`rdfa-git-import-*`).
- **Reverse proxy:** preview requests wait for the fetch. Allow at least `git.import.timeout` plus a few seconds. An export to Git fetches, compares and pushes in one request, and checks the branch if the push gets no answer: allow at least three times `git.import.timeout` plus a minute. If the proxy gives up earlier, the dialog shows an error although the push can still succeed. The gateway in `docker/nginx.local.conf` waits 240 seconds.
- **Tree limits:** a preview accepts up to 100,000 tree entries and 4 MiB of combined path names. For a larger branch the wizard asks for the folder path and imports without a preview.
- **Export to Git:** uses the same limits, allowed hosts and proxy as the import. The server runs at most four exports at once. Each fetches the branch and takes up to `git.import.max-size` of temporary disk space while it runs, in addition to the previews.
- **Allowed hosts:** `git.import.allowed-hosts` limits the hosts the backend connects to, for example `GIT_IMPORT_ALLOWEDHOSTS=github.com,gitlab.example.com`. Host names are compared exactly, without subdomains. A redirect to another host fails as well. An import from another host fails with a message in the dialog.
- **Proxy:** the backend uses the Java proxy settings, for example `JAVA_TOOL_OPTIONS="-Dhttps.proxyHost=proxy.example.com -Dhttps.proxyPort=3128"`.
- **Switching it off:** on both sides, like Share Snapshot:
  - backend: `GIT_IMPORT_ENABLED=false` removes the import, browse and export endpoints;
  - frontend: `PUBLIC_GIT_IMPORT_ENABLED=false` removes the entries from the dialogs and menus.

In the desktop app, the import is on.

## Desktop app {#desktop-app}

The desktop app runs the backend with the profile `desktop` (`application-desktop.yml`):

- listens on `127.0.0.1` only;
- `fuseki.enabled` and `snapshots.enabled` are `false`, so it needs no Fuseki;
- Swagger UI is off.

### Command-line options {#desktop-options}

Start the app from a terminal:

- Windows: `RDFArchitect.exe --browser=default`
- macOS: `RDFArchitect.app/Contents/MacOS/RDFArchitect --browser=default`
- Linux: `bin/RDFArchitect --browser=default` in the installation directory (portable: `RDFArchitect/bin/RDFArchitect`)

On Windows the app prints nothing to the terminal, neither the `--help` text nor the address. With `--browser=none`, take the address from the log ([Data directory and logs](#desktop-data-directory)), or set `--port=<n>` and open `http://127.0.0.1:<n>`.

| Option | Environment variable | Meaning |
| --- | --- | --- |
| `--browser=app` | `RDFARCHITECT_BROWSER` | `app` (default): own window in Chrome, Edge, Brave or Chromium, else the default browser. `default`: a tab in the default browser. `none`: no window; open the printed address yourself. The address contains the key to the running app: do not share it |
| `--port=17407` | `RDFARCHITECT_PORT` | Port on `127.0.0.1`, default `17407`. If it is taken, a free port is used. `0` always picks a free port |
| `--data-dir=<dir>` | `RDFARCHITECT_DATA_DIR` | Data directory, see below |
| `--help` | | Lists the options |
| `<file>.rdfa` | | Workspace files to open |

Any backend key can be given as `--<key>=<value>`, for example `--desktop.exit-when-closed=false` to keep the app running without a window.

Starting the app while it runs: [The desktop app window](/user-guide/editor#desktop-app-window).

### Data directory and logs {#desktop-data-directory}

| System | Data directory |
| --- | --- |
| Windows | `%LOCALAPPDATA%\RDFArchitect` |
| macOS | `~/Library/Application Support/RDFArchitect` |
| Linux | `$XDG_DATA_HOME/rdfarchitect`, by default `~/.local/share/rdfarchitect` |

Contents:

- `logs/rdfarchitect.log`: the log, rolled over at 10 MB, five old files kept;
- `recovery/`: copies of workspaces with unsaved changes ([Saving Workspaces](/user-guide/saving-workspaces));
- `browser/`: the browser profile of the app window (size, position, settings);
- `run/`: the key that lets the windows of the running app in. On macOS and Linux, only the user can read it.

Deleting the directory resets the window and its settings and drops the recovery copies. The user's own workspace files are not in it.

### Licenses {#desktop-licenses}

The license of RDFArchitect and the lists of its third-party libraries are in the app's `licenses` directory:

- Windows: `app\licenses` in the program directory
- macOS: `RDFArchitect.app/Contents/app/licenses`
- Linux: `lib/app/licenses`

The licenses of the Java runtime are in its `legal` directory.
