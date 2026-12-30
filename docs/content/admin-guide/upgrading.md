---
title: Upgrading
---

# Upgrading

Move a server or the desktop app to a new version. What changed, including breaking changes: [Changelog](/reference/changelog). Version numbering: [Releases](/developer-guide/workflow/releases).

## Before you upgrade

- A backend restart clears all workspaces in all sessions. Ask users to save their workspaces as files first: **File > Export > Workspace (.rdfa)** ([Saving Workspaces](/user-guide/saving-workspaces)).
- Snapshots in Fuseki are kept. Snapshots that fell back to the backend's memory are lost ([Fuseki](/admin-guide/fuseki#admin-endpoints)).

## Server

The compose file builds the images from source, so `docker compose pull` does not update RDFArchitect. Check out the new version and rebuild:

```bash
git fetch --tags
git checkout vX.Y.Z
cd docker
docker compose up -d --build
```

Upgrade backend and frontend together; they are released as a pair.

**Browser cache.** `index.html` and `env.js` have no content hash in their names, and the frontend image sends no `Cache-Control` header. After an upgrade a browser may still show the old version; a hard reload (`Ctrl+Shift+R`) fixes it. To avoid it, have your proxy send `Cache-Control: no-cache` for `index.html` and `env.js`.

## Desktop app

1. Close all RDFArchitect windows. The app stops with its last window.
2. Install the new version:
   - **Windows installer:** run the new `.msi`. It replaces the installed version.
   - **macOS:** replace `RDFArchitect.app` in *Applications* with the new one.
   - **Linux `.deb`:** install the new package, for example `sudo apt install ./RDFArchitect-X.Y.Z-linux-x64.deb`.
   - **Portable archive:** unpack the new archive and use it instead of the old one.

- Settings, logs and recovery copies are in the data directory, not in the program folder, and are kept ([Configuration](/admin-guide/configuration#desktop-data-directory)).
- If the old version still runs, the new one starts on another port, where the browser has none of the settings and storage of the usual port. Close the old version first.

## Data compatibility

- **Workspace files (`.rdfa`):** older files open in newer versions. Files from a newer version: [Saving Workspaces](/user-guide/saving-workspaces#workspace-files). Format rules: [Workspace File](/developer-guide/internals/workspace-file#compatibility).
- **Constraints files in older versions:** a version that reads workspace files only up to format 1.1 opens a file of format 1.2 with the general notice about a newer format and leaves out all its constraints files. The notice does not name them. Keep a copy of the constraints files, for example as downloads, before opening such a file in an older version.
- **Exported schemas and SHACL** are standard RDF and do not depend on the RDFArchitect version.
- **Snapshots in Fuseki** are plain RDF datasets and stay readable across versions.
  - After a downgrade to a version whose snapshots have no constraints files, a snapshot's graph `urn:rdfarchitect:shacl-files` opens as a schema named `shacl-files`, and the constraints files are missing ([Constraints files in a dataset](/developer-guide/internals/snapshots#constraints-files)).
- **Desktop recovery copies** are workspace files and follow the same rules.
