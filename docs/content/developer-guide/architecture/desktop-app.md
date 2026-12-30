---
title: Desktop App
---

# Desktop App

How the desktop app runs, saves, and is built. Code: `backend/src/main/java/org/rdfarchitect/desktop/`, `frontend/src/lib/desktop/` and `desktop/`. Options, profile settings, data directory and logs: [Configuration](/admin-guide/configuration#desktop-app).

## How it runs {#how-it-runs}

The desktop app is the backend with the built frontend inside, in one jar (`rdfarchitect-desktop.jar`). There is no separate frontend server and no Fuseki.

- `DesktopLauncher`: entry point. Parses the options (`DesktopOptions`), picks the data directory (`DesktopPaths`), takes the port, starts Spring with the profile `desktop` and opens the window.
- If an app of any version already runs for the data directory, the launcher hands over to it and exits ([Second start](#second-start)).
- Port 17407 is the default because the browser keeps the window's settings and storage per origin. If it is taken, the launcher takes a free port.
- `DesktopConfiguration` (profile `desktop`): serves the user interface from the jar, `RuntimeConfigController` writes `/env.js`.
- `LocalRequestFilter`: keeps other web pages in the user's browser out. It accepts only a loopback `Host` with the app's port, and only the app's own `Origin` for requests other than GET, HEAD and OPTIONS.
- `DesktopAccessFilter`: lets only the user who started the app use its API ([Access token](#access-token)).
- `AppWindow`: opens the window according to `--browser` ([Command-line options](/admin-guide/configuration#desktop-options)).
- `ClientPresence`: stops the backend when its last window has gone ([Windows and shutdown](#windows-and-shutdown)).
- `PendingFiles`, `OpenFileEvents`: open `.rdfa` files passed by the operating system, also by a second start. The frontend shows them in the **Open Workspace** dialog (`routes/DesktopPendingFiles.svelte`).

```mermaid
flowchart TD
    s["DesktopLauncher: parse options, pick data directory"] --> i{"run/instance.json names a running app that proves the token?"}
    i -- yes --> h["Hand over files to open, open a window of that app, exit"]
    i -- no --> q{"Port free? (default 17407)"}
    q -- yes --> r["Start Spring with profile desktop"]
    q -- no --> p["Take any free port"]
    p --> r
    r -- "port taken meanwhile by another start" --> h
    r --> w["Write run/instance.json, AppWindow opens /mainpage, with ?open= for handed-over files"]
```

The desktop-only REST endpoints are in the controllers in `api/controller/desktop/`, under `/api/desktop`:

- They are in `frontend/openapi.json` with the tag `desktop`. The export runs the backend with the `desktop` profile added and snapshots switched on, so the contract covers the server and the desktop app.
- On a server they answer 404.
- The frontend calls them from `lib/desktop/` (`desktopApi.js`, `recovery.js`).

### Access token {#access-token}

Only the user who started the app can use its API:

- Every request under `/api/` needs the run's access token. Each start creates a new one. Without it the answer is `401`.
- The user interface and `/env.js` need no token.
- The browser sends the token as the cookie `RDFA_DESKTOP_ACCESS_<port>`. `GET /desktop/session?token=<token>&next=<path>` sets it.
- Other clients send it in the header `X-RDFA-Desktop-Token`.
- `run/instance.json` in the data directory holds `port`, `token` and `version` of the running app. Only the user can read it.

Launch pages keep the token off the browser's command line:

- The launcher opens a window with `run/launch.html`, or the default browser with `run/open-<id>.html`. Both forward to the session address.
- A browser installed as a snap cannot read hidden directories in the home directory. For it, the launcher writes the pages to `~/snap/<snap>/common/rdfarchitect/`.

To call the API by hand, for example on Linux with the default data directory:

```bash
TOKEN=$(jq -r .token ~/.local/share/rdfarchitect/run/instance.json)
PORT=$(jq -r .port ~/.local/share/rdfarchitect/run/instance.json)
curl -H "X-RDFA-Desktop-Token: $TOKEN" http://127.0.0.1:$PORT/api/desktop
```

Workspaces belong to an HTTP session as on the server. Keep the session cookie between calls (`curl -b jar -c jar`).

### Second start {#second-start}

A second start hands over to the running app, whatever its version:

- It sends `X-RDFA-Desktop-Challenge: <nonce>` to the port in `instance.json`.
- The app answers with `X-RDFA-Desktop-Proof: <base64url(HMAC-SHA256(token, nonce))>`, also on a `401`.
- The second start sends the token only after the proof matches.
- It hands over the files to open. The running app opens them in a window at `/mainpage?open=<id>`.

### Windows and shutdown {#windows-and-shutdown}

Each window reports to the backend under `/api/desktop/windows/<id>`, sent by `lib/desktop/desktopSession.svelte.js`. The timings are `desktop.*` settings (`DesktopProperties`):

| Setting | Default | Meaning |
| --- | --- | --- |
| `heartbeat-interval` | `10s` | How often a window sends a heartbeat. |
| `close-grace` | `15s` | How long the app waits after the last window said goodbye. A reloaded window comes back within this time. |
| `client-timeout` | `30m` | How long a window may stay silent before it counts as closed, e.g. after a browser crash. |
| `startup-timeout` | `5m` | How long the app waits for its first window. |
| `exit-when-closed` | `true` | Whether the app stops once no window is open. |
| `recovery-interval` | `2m` | How often unsaved workspaces are copied to `recovery/` in the data directory. |

```mermaid
stateDiagram-v2
    [*] --> WaitingForWindow : backend started
    WaitingForWindow --> WindowsOpen : first heartbeat
    WaitingForWindow --> ShuttingDown : no window within startup-timeout
    WindowsOpen --> WindowsOpen : heartbeat
    WindowsOpen --> Grace : last window said goodbye
    WindowsOpen --> ShuttingDown : last window silent for client-timeout
    Grace --> WindowsOpen : heartbeat
    Grace --> ShuttingDown : close-grace over
    ShuttingDown --> [*] : WorkspaceRecovery writes unsaved copies, app exits
```

## Saving and recovery {#saving-and-recovery}

The backend holds workspaces in memory only and stops with its last window, so the desktop side tracks what is saved and keeps copies of the rest. What users see: [Saving Workspaces](/user-guide/saving-workspaces). File format: [Workspace File](/developer-guide/internals/workspace-file).

- `SavedWorkspaces`: the `WorkspaceRevision` last written to a file, per session and workspace. The heartbeat answer lists unsaved workspaces, so the frontend can warn before closing. A workspace with neither a schema nor a constraints file is never unsaved (`DatabasePort.isWorkspaceEmpty`, which does not wait for a running write).
- Saving a file chosen in the browser: File System Access API, handles kept in `lib/desktop/workspaceFiles.js`. Without that API, Save is a download.
- Saving a file passed by the operating system: the backend knows the path (`WorkspaceFileLocations`, by workspace id, so it survives renames) and writes it (`DesktopSaveService`).
- `WorkspaceRecovery`: writes unsaved workspaces to `<data dir>/recovery/` periodically and on shutdown. At the next start the frontend offers them for restoring (`lib/desktop/RecoveryDialog.svelte`).
- **Later** in that dialog is stored in the browser's local storage with the backend run (`instanceId` of the heartbeat), so the windows of that run do not ask again.

## Building {#building}

`desktop/build.sh` builds the frontend, the desktop jar (Maven profile `desktop`), a trimmed Java runtime and the packages with jpackage. It builds for the system it runs on only.

Requirements:

- JDK 25 or later in `JAVA_HOME`, with `jlink` and `jpackage`
- Maven, Node.js 24 or later with npm
- `.msi`: the WiX Toolset on the path
- `.deb`: `dpkg-deb` and `fakeroot`
- Windows: run it from Git Bash

```bash
JAVA_HOME=/path/to/jdk-25 desktop/build.sh              # portable archive
JAVA_HOME=/path/to/jdk-25 desktop/build.sh --installer  # plus .msi, .dmg or .deb
```

| Option | Effect |
| --- | --- |
| `--version <v>` | version to build; default from `.github/scripts/resolve_version.sh` |
| `--installer` | also build the installer |
| `--skip-frontend` | use the existing `frontend/build` |
| `--skip-backend` | use the existing `backend/target/rdfarchitect-desktop.jar` |
| `--installer-from <dir>` | Windows only: build just the `.msi` from an unpacked portable archive whose `RDFArchitect.exe` was signed meanwhile |

Results go to `desktop/dist/` as `RDFArchitect-<version>-<os>-<arch>.<ext>`: `.zip` (Windows, macOS) or `.tar.gz` (Linux), plus the installer.

Notes:

- jpackage takes numeric versions only: suffixes are dropped (`1.2.3-rc1` -> `1.2.3`), and a version without numbers, or starting with 0 on macOS, is packaged as `1.0.0`. The app itself shows the real version.
- Only the installers register `.rdfa` files with the app, not the portable archives.
- The Windows installer keeps a fixed upgrade UUID (`WINDOWS_UPGRADE_UUID`), so a new version replaces the old one. Never change it.
- `desktop/icons/generate.py` renders the icons and the splash screen in `desktop/icons/` and the icons in `frontend/static/icons/`. It reads the mark from `frontend/static/favicon.svg`. Run it again after changing the favicon.
- `desktop/smoke-test.sh` starts the built app without a window and checks its pages, its API and that it stops after its last window.

Running the desktop mode from source without packaging: [Setup](/developer-guide/setup). CI builds and release signing: [Continuous Integration](/developer-guide/workflow/continuous-integration), [Releases](/developer-guide/workflow/releases).
