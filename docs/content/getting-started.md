---
title: Getting Started
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Getting Started

Install RDFArchitect and take the first steps in the editor. Desktop app or server: see [Where your data lives](/concepts#where-your-data-lives).

## Install

<Tabs groupId="platform" queryString>
<TabItem value="desktop" label="Desktop app" default>

Download the app for your system from the [latest release](https://github.com/SOPTIM/RDFArchitect/releases/latest). It comes with its own Java runtime; nothing else needs to be installed.

| System | Portable (unpack and run) | Installer |
| --- | --- | --- |
| Windows | `RDFArchitect-<version>-windows-x64.zip`: run `RDFArchitect\RDFArchitect.exe` | `...-windows-x64.msi` |
| macOS (Apple silicon) | `RDFArchitect-<version>-mac-arm64.zip`: move `RDFArchitect.app` to *Applications* | `...-mac-arm64.dmg` |
| macOS (Intel) | `RDFArchitect-<version>-mac-x64.zip`: move `RDFArchitect.app` to *Applications* | `...-mac-x64.dmg` |
| Linux | `RDFArchitect-<version>-linux-x64.tar.gz`: run `RDFArchitect/bin/RDFArchitect` | `...-linux-x64.deb` |

**Installer or portable:**

- The installer registers `.rdfa` workspace files, so a double-click opens them. On Windows and Linux it also adds a menu entry.
- On Windows the installer installs for your user only and needs no administrator rights.
- The portable archive needs no installation. It does not register `.rdfa` files.

**First start:**

- **Windows:** the downloads are signed. For a new version, SmartScreen may still show *Windows protected your PC*. Choose **More info > Run anyway**.
- **macOS:** the app is not signed, so macOS refuses to open it at first. Open **System Settings > Privacy & Security**, scroll to the message about RDFArchitect and choose **Open Anyway**. On macOS 14 and earlier, right-click the app and choose **Open** instead. Alternatively, in a terminal:

  ```bash
  xattr -dr com.apple.quarantine /Applications/RDFArchitect.app
  ```

The editor opens in a window of its own: [The desktop app window](/user-guide/editor#desktop-app-window). Command-line options, data directory and logs: [Configuration](/admin-guide/configuration#desktop-app).

</TabItem>
<TabItem value="server" label="Server">

Run the server with Docker Compose from the [repository](https://github.com/SOPTIM/RDFArchitect):

```bash
git clone https://github.com/SOPTIM/RDFArchitect.git
cd RDFArchitect/docker
docker compose up --build
```

- Open `http://localhost:3000` and select **Open Editor**.
- Without Fuseki, add `DATABASE_ENABLED: "false"` to the backend's `environment` in `docker/docker-compose.yaml` first; snapshots are then kept in memory. With Fuseki: [Fuseki quickstart](/admin-guide/installation#fuseki-quickstart).

Before running a shared instance, read [Installation](/admin-guide/installation), [Configuration](/admin-guide/configuration) and [Security](/admin-guide/security). To run from source: [Setup](/developer-guide/setup).

</TabItem>
</Tabs>

## First steps in the editor

1. Create a workspace: **Create Workspace** in the empty editor, or **+** next to the workspace tabs.
   - **Desktop app:** to continue with a saved workspace, use **File > Open Workspace...** instead.
2. Import a schema with **File > Import > Schema (RDFS)**, or drop the files into the editor. See [Importing](/user-guide/importing).
3. Select a package in the navigation tree on the left. Its diagram opens in the middle. See [The Editor](/user-guide/editor).
4. Click a class in the diagram or the tree. The class editor opens on the right. See [Editing Classes](/user-guide/editing-classes).
5. If the toolbar shows **Enable Editing** (a lock icon in narrow windows), the workspace is read-only. Click it to make changes. See [Read-only workspaces](/user-guide/structuring-schemas#read-only).
6. Keep your work. See [Saving Workspaces](/user-guide/saving-workspaces).
   - **Desktop app:** **File > Save Workspace** (Ctrl+S).
   - **Server:** **File > Export > Workspace (.rdfa)**, or **File > Share Snapshot** to share a link ([Sharing](/user-guide/sharing)).
