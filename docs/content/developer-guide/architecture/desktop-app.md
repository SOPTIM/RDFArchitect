---
title: Desktop App
---

# Desktop App

How the desktop app runs, saves, and is built. Code: `backend/src/main/java/org/rdfarchitect/desktop/`, `frontend/src/lib/desktop/` and `desktop/`. Options, profile settings, data directory and logs: [Configuration](/admin-guide/configuration#desktop-app).

## How it runs {#how-it-runs}

The desktop app is the backend with the built frontend inside, in one jar (`rdfarchitect-desktop.jar`). There is no separate frontend server and no Fuseki.

- `DesktopLauncher`: entry point. Parses the options (`DesktopOptions`), picks the data directory (`DesktopPaths`), takes the port, starts Spring with the profile `desktop` and opens the window.
- Port 17407 is fixed because the browser keeps the window's settings and storage per origin. If RDFArchitect of the same version holds it, the launcher hands over to that instance and exits; otherwise it takes a free port.
- `DesktopConfiguration` (profile `desktop`): serves the user interface from the jar, `RuntimeConfigController` writes `/env.js`.
- `LocalRequestFilter`: keeps other web pages in the user's browser out. It accepts only a loopback `Host` with the app's port, and only the app's own `Origin` for requests other than GET, HEAD and OPTIONS.
- `AppWindow`: opens the window according to `--browser` ([Command-line options](/admin-guide/configuration#desktop-options)).
- `ClientPresence`: stops the backend when its last window has gone. Windows send heartbeats (`lib/desktop/desktopSession.svelte.js`); the timings are the `desktop.*` keys in `application-desktop.yml`.
- `OpenRequests`, `OpenFileEvents`: open `.rdfa` files passed by the operating system, also by an instance that hands over. The frontend shows them in the **Open Workspace** dialog (`routes/DesktopOpenRequests.svelte`).

```mermaid
flowchart TD
    s["DesktopLauncher: parse options, pick data directory"] --> q{"Port free? (default 17407)"}
    q -- yes --> r["Start Spring with profile desktop"]
    q -- no --> v{"Same RDFArchitect version on it? (GET /api/desktop)"}
    v -- yes --> h["Hand over files to open, open a window of that instance, exit"]
    v -- no --> p["Take any free port"]
    p --> r
    r -- "port taken meanwhile by the same version" --> h
    r --> w["AppWindow opens /mainpage, with ?open= for handed-over files"]
```

The desktop-only REST endpoints are in `api/controller/desktop/DesktopRESTController` under `/api/desktop`. They are not in `frontend/openapi.json`; the frontend calls them from `lib/desktop/` (`desktopApi.js`, `recovery.js`).

```mermaid
stateDiagram-v2
    [*] --> WaitingForWindow : backend started
    WaitingForWindow --> WindowsOpen : first heartbeat
    WaitingForWindow --> ShuttingDown : no window within startup-timeout (5 min)
    WindowsOpen --> WindowsOpen : heartbeat every 10 s
    WindowsOpen --> Grace : last window said goodbye
    WindowsOpen --> ShuttingDown : last window silent for client-timeout (150 s)
    Grace --> WindowsOpen : heartbeat
    Grace --> ShuttingDown : close-grace over (15 s)
    ShuttingDown --> [*] : WorkspaceRecovery writes unsaved copies, app exits
```

## Saving and recovery {#saving-and-recovery}

The backend holds workspaces in memory only and stops with its last window, so the desktop side tracks what is saved and keeps copies of the rest. What users see: [Saving Workspaces](/user-guide/saving-workspaces). File format: [Workspace File](/developer-guide/internals/workspace-file).

- `SavedWorkspaces`: the `WorkspaceRevision` last written to a file, per session and workspace. The heartbeat answer lists unsaved workspaces, so the frontend can warn before closing.
- Saving a file chosen in the browser: File System Access API, handles kept in `lib/desktop/workspaceFiles.js`. Without that API, Save is a download.
- Saving a file passed by the operating system: the backend knows the path (`WorkspaceFileLocations`, by workspace id, so it survives renames) and writes it (`DesktopWorkspaceFiles`).
- `WorkspaceRecovery`: writes unsaved workspaces to `<data dir>/recovery/` periodically and on shutdown. At the next start the frontend offers them for restoring (`lib/desktop/RecoveryDialog.svelte`).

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
- The icons in `desktop/icons/` and `frontend/static/icons/` are rendered from `frontend/static/favicon.svg` by `desktop/icons/generate.py`.

Running the desktop mode from source without packaging: [Setup](/developer-guide/setup). CI builds and release signing: [Continuous Integration](/developer-guide/workflow/continuous-integration), [Releases](/developer-guide/workflow/releases).
