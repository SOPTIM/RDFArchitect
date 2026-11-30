---
title: Desktop App
---

# Desktop App

The [desktop app](/user-guide/desktop-app) is the backend with the built user interface inside:

- Main class: `org.rdfarchitect.desktop.DesktopLauncher`.
- Spring profile: `desktop` (`backend/src/main/resources/application-desktop.yml`).
- Maven profile: `desktop`. It copies `frontend/build` into `backend/target/rdfarchitect-desktop.jar`.

## Building

`desktop/build.sh` builds the app for the system it runs on:

```bash
JAVA_HOME=/path/to/jdk-25 desktop/build.sh              # portable archive in desktop/dist/
JAVA_HOME=/path/to/jdk-25 desktop/build.sh --installer  # plus .msi, .dmg or .deb
```

- Steps: frontend build, desktop jar (`mvn -Pdesktop package`), Java runtime (`jlink`), app and installer (`jpackage`).
- The `.msi` needs the WiX Toolset 3 on the path. The `.deb` needs `dpkg-deb` and `fakeroot`.
- On Windows, run it from Git Bash.
- `desktop/build.sh --help` lists the options.
- `desktop/smoke-test.sh` starts the built app without a window and checks its pages, its API and that it stops after its last window.

## Running without packaging

Build the frontend, then run the backend with the desktop launcher and the build directory:

```bash
cd backend
mvn -B compile
mvn -B exec:java -Dexec.mainClass=org.rdfarchitect.desktop.DesktopLauncher \
  -Dexec.args="--browser=none --desktop.user-interface=file:../frontend/build/"
```

With `--browser=none` the launcher prints `RDFArchitect is running at http://127.0.0.1:<port>/desktop/session?token=…`. Opening that address sets the access cookie and shows the editor.

## Access token

Only the user who started the app can use its API:

- Every request under `/api/` needs the run's access token. Each start creates a new one. Without it the answer is `401`.
- The user interface and `/env.js` need no token.
- The browser sends the token as the cookie `RDFA_DESKTOP_ACCESS_<port>`. `GET /desktop/session?token=<token>&next=<path>` sets it.
- Other clients send it in the header `X-RDFA-Desktop-Token`.
- `run/instance.json` in the data directory holds `port`, `token` and `version` of the running app. Only the user can read it.

A second start hands over to the running app:

- It sends `X-RDFA-Desktop-Challenge: <nonce>` to the port in `instance.json`.
- The app answers with `X-RDFA-Desktop-Proof: <base64url(HMAC-SHA256(token, nonce))>`, also on a `401`.
- The second start sends the token only after the proof matches.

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

## Windows and shutdown

Each window reports to the backend under `/api/desktop/windows/<id>`. The timings are `desktop.*` settings:

| Setting | Default | Meaning |
| --- | --- | --- |
| `heartbeat-interval` | `10s` | How often a window sends a heartbeat. |
| `close-grace` | `15s` | How long the app waits after the last window said goodbye. A reloaded window comes back within this time. |
| `client-timeout` | `30m` | How long a window may stay silent before it counts as closed, e.g. after a browser crash. |
| `startup-timeout` | `5m` | How long the app waits for its first window. |
| `exit-when-closed` | `true` | Whether the app stops once no window is open. |
| `recovery-interval` | `2m` | How often unsaved workspaces are copied to `recovery/` in the data directory. |

## Opening files

- The installers register `.rdfa` files with the app (`--file-associations`).
- The launcher hands a file it is started with to the running app, which opens a window at `/mainpage?open=<id>`.

## Icons

- `desktop/icons/generate.py` renders the icons and the splash screen in `desktop/icons/` and the icons in `frontend/static/icons/`.
- It draws the mark itself, as a copy of `frontend/static/favicon.svg`. A change to the mark has to be made in both.
