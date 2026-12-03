---
title: The Desktop App
---

# The Desktop App

RDFArchitect also runs as an app on your own computer, without a server, Docker or Fuseki. It is the same editor; the backend runs locally and the editor opens in a window of its own.

## Download and start

Every [release on GitHub](https://github.com/SOPTIM/RDFArchitect/releases) carries the app for Windows, macOS and Linux. Each comes with its own Java runtime, so nothing else needs to be installed.

| System | Portable (unpack and run) | Installer |
| --- | --- | --- |
| Windows | `RDFArchitect-<version>-windows-x64.zip`: unpack it and run `RDFArchitect\RDFArchitect.exe` | `…-windows-x64.msi`: installs for your user only, no administrator rights needed, with a Start menu entry |
| macOS | `RDFArchitect-<version>-mac-arm64.zip` (Apple silicon) or `…-mac-x64.zip` (Intel): unpack it and move `RDFArchitect.app` to *Applications* | `…-mac-arm64.dmg` or `…-mac-x64.dmg` |
| Linux | `RDFArchitect-<version>-linux-x64.tar.gz`: unpack it and run `RDFArchitect/bin/RDFArchitect` | `…-linux-x64.deb` |

The first start may ask once:

- **Windows:** the downloads are signed. For a new version, SmartScreen may still show *Windows protected your PC*. Choose **More info → Run anyway**.
- **macOS:** the app is not signed, so macOS refuses to open it at first:
  - Open **System Settings → Privacy & Security**, scroll to the message about RDFArchitect and choose **Open Anyway**.
  - On macOS 14 and earlier, right-click the app and choose **Open**.
  - In a terminal, `xattr -dr com.apple.quarantine /Applications/RDFArchitect.app` works as well.

## The window

- The editor opens in a window without tabs or address bar. It uses Chrome, Edge, Brave or Chromium, whichever is installed. Edge is part of every Windows 10 and 11.
- Without any of them, the editor opens in a tab of your default browser.
- The window keeps its position, settings and storage in a browser profile of its own, apart from your normal browsing.
- Starting RDFArchitect again while it runs opens another window of the running app, with the same workspaces.
- This also applies to a newer version: it opens a window of the running one. Close all its windows first to start the newer version.

## Saving and opening workspaces

The desktop app keeps your workspaces in memory while it runs, like the server keeps a session. To keep a workspace, save it as a **workspace file** (`.rdfa`), the same file **File → Export → Workspace** writes on the server:

- **File → Save Workspace** (Ctrl+S) saves the workspace you are working on. The first time it asks where to; afterwards it writes to the same file again without asking.
- **File → Save Workspace As…** (Ctrl+Shift+S) saves it to another file.
- **File → Open Workspace…** (Ctrl+O) opens a workspace file as a new workspace, with all of its schemas, constraints, diagrams and layouts. Saving it again writes back to the file it came from.
- The shortcuts also work while you type in a text field. While the class editor holds changes, Ctrl+S saves the class.

How saving works depends on the browser:

- **Chrome, Edge, Brave:** saving again writes to the same file.
- **Other browsers, such as Firefox or Safari:** every save downloads the file into your downloads folder. The workspace counts as saved as soon as the download starts. If you cancel the download, save again.

Opening a `.rdfa` file directly:

- With the installer, double-clicking a `.rdfa` file opens it. RDFArchitect starts if it is not running, and a window shows the file in **Open Workspace**.
- **File → Save Workspace** then writes back to that file, in every browser.
- The portable archives do not register `.rdfa` files. Start RDFArchitect with the file as argument instead, for example `RDFArchitect.exe model.rdfa`.

Unsaved changes:

- While the current workspace has unsaved changes, the toolbar shows **Unsaved**. Clicking it saves.
- Undoing back to where you saved makes the workspace saved again.
- A workspace without any schema is never reported as unsaved.

## Closing

- RDFArchitect stops by itself once its last window is closed. There is nothing else to quit.
- After a browser crash, it keeps running for another 30 minutes. Starting RDFArchitect again in that time shows the same workspaces.
- If a workspace has unsaved changes, closing or reloading the window asks first. The question and its wording come from the browser.
- A window whose RDFArchitect has stopped, for example after a crash, says so and offers to reload. Start RDFArchitect again first.

## Restoring unsaved work

RDFArchitect copies every workspace with unsaved changes to its data directory (see below), every two minutes and once more when it stops. Unsaved work survives a closed window, a crashed browser or a computer that shuts down. The next start offers those workspaces in **Restore Unsaved Workspaces**:

- **Restore** brings the workspace back under its old name. When the name is taken, *(recovered)* is appended. The workspace is still unsaved: save it to keep it.
- **Discard** deletes the copy.
- **Later** asks again at the next start.

A copy is removed as soon as its workspace is saved or deleted. If RDFArchitect itself crashes, the copy can miss up to the last two minutes of changes.

## Differences from the server

- **Share Snapshot** is not available: there is no shared server to keep a snapshot on. Send the workspace file instead.
- RDFArchitect listens on `127.0.0.1` only, so it cannot be reached from other computers. It answers only its own windows.
- Only the user who started RDFArchitect can use it. Other users of the same computer, for example on a shared Windows server, cannot open its windows or reach its workspaces and files. Each of them runs an RDFArchitect of their own.

## Options and files

The app can be started from a terminal with options, for example `RDFArchitect --browser=default` (Windows: `RDFArchitect.exe --browser=default`; macOS: `RDFArchitect.app/Contents/MacOS/RDFArchitect --browser=default`):

| Option | Environment variable | Meaning |
| --- | --- | --- |
| `--browser=app` | `RDFARCHITECT_BROWSER` | Window of its own (default). `default` opens a tab of the default browser, `none` opens nothing and prints an address to open in a browser. The address contains the key to the running app: do not share it. |
| `--port=17407` | `RDFARCHITECT_PORT` | Port on `127.0.0.1` (default `17407`). When it is taken, any free port is used. `0` always picks a free one. |
| `--data-dir=<dir>` | `RDFARCHITECT_DATA_DIR` | The data directory (see below). |
| `--help` | | Lists the options. |
| `<file>.rdfa` | | Workspace files to open. |

Any backend setting can be given as `--<property>=<value>` as well, for example `--desktop.exit-when-closed=false` to keep RDFArchitect running without a window.

The data directory holds the log files, the window's browser profile and the copies of unsaved workspaces:

- Windows: `%LOCALAPPDATA%\RDFArchitect`
- macOS: `~/Library/Application Support/RDFArchitect`
- Linux: `~/.local/share/rdfarchitect` (or `$XDG_DATA_HOME/rdfarchitect`)

In that directory:

- `logs/rdfarchitect.log` is the log.
- `recovery/` holds the copies of unsaved workspaces.
- `run/` holds the key that lets the windows of the running app in. On macOS and Linux, only you can read it.
- Deleting the directory resets the window's size and browser settings and drops the copies. Your own workspace files are not in it.

The license of RDFArchitect and the lists of its third-party libraries are in the app's `licenses` directory:

- Windows: `app\licenses` in the program directory
- macOS: `RDFArchitect.app/Contents/app/licenses`
- Linux: `lib/app/licenses`

The licenses of the Java runtime are in its `legal` directory.
