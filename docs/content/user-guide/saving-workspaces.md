---
title: Saving Workspaces
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Saving Workspaces

Keep a workspace beyond the current session by saving it as a workspace file, and open it again later.

RDFArchitect keeps workspaces in memory while it runs ([Where your data lives](/concepts#where-your-data-lives)). A **workspace file** (`.rdfa`) holds a whole workspace, so it can be kept, sent to others and opened again, in the desktop app and on a server alike. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Save and open a workspace {#save-and-open}

<Tabs groupId="platform" queryString>
<TabItem value="desktop" label="Desktop app" default>

Saving and opening are in the **File** menu. The context menu of the workspace tab has **Save Workspace** and **Save Workspace As...**.

- **Save Workspace** asks for a file the first time, then writes to the same file. A workspace opened from a file is saved back to it.
- Unsaved edits of the open file on the constraints page are saved first, before you are asked for a file ([Unsaved changes](/user-guide/shacl#unsaved-changes)). If that takes longer than a few seconds, the browser refuses to ask for a file; save again.
- With the app installed from the installer, double-clicking a `.rdfa` file opens it, and starts RDFArchitect if needed.
- The portable app does not register `.rdfa` files. Start it with the file as argument instead, for example `RDFArchitect.exe model.rdfa` on Windows ([Command-line options](/admin-guide/configuration#desktop-options)).
- Writing back to the same file needs a browser that lets the page write files, such as Chrome, Edge or Chromium. A file opened by double-click is written back in every browser.
- In other browsers, every save downloads the file. The workspace counts as saved as soon as the download starts. If you cancel the download, save again.

**Unsaved changes:**

- **Unsaved** in the toolbar marks the active workspace; click it to save. A dot marks every workspace tab with unsaved changes.
- Undoing back to the saved state makes the workspace saved again.
- Renaming a workspace or exporting it to Git marks it unsaved. A workspace with neither a schema nor a [constraints file](/user-guide/shacl) is never marked unsaved.

</TabItem>
<TabItem value="server" label="Server">

- **File > Export > Workspace (.rdfa)** downloads the active workspace as a workspace file.
- **File > Import > Workspace (.rdfa)** imports a workspace file as a new workspace.
- Workspaces stay in the server's memory for your browser session, but are lost when the server restarts. Export the ones you want to keep.
- To let others look at a workspace without sending a file, share a snapshot: [Sharing](/user-guide/sharing).

</TabItem>
</Tabs>

## Workspace files {#workspace-files}

A workspace file holds:

- every schema with its profile header, diagrams and layouts
- the workspace's [constraints files](/user-guide/shacl), each with its text as written
- the workspace's namespaces, workspace diagrams and schema colors
- whether the workspace is read-only
- for a workspace imported from or exported to Git: repository URL, branch, path and commit, but no token

It does not hold the undo history.

**Opening a file:**

- The file always becomes a new workspace. You can rename or delete it once the import finishes.
- Nothing is imported unless the whole file is valid. Otherwise the dialog lists every problem, with the entry in the file it concerns.

**Compatibility:**

- Files written by older versions of RDFArchitect open in newer ones. Custom SHACL that such a file holds per schema becomes a constraints file named `<schema name>-shacl.ttl`.
- A file written by a newer version opens with a notice if it only adds to the format; whatever this version does not know is left out.
- Versions that read only up to format 1.1 leave out all constraints files of a file of format 1.2. They show only the general notice about a newer format, which does not name the constraints files.
- A file whose format has changed incompatibly is refused, and the dialog says which format it has.

The file is a zip archive; each schema in it is a Turtle file that can be used on its own. Format details: [Workspace File](/developer-guide/internals/workspace-file).

## Close the app {#closing}

:::note Desktop app only

- RDFArchitect stops by itself once its last window is closed.
- After a browser crash, it keeps running for another 30 minutes. Starting RDFArchitect again in that time shows the same workspaces.
- If there are unsaved changes in a workspace or in the class editor, closing or reloading the window asks first. The wording of the question is the browser's.
- A window whose RDFArchitect has stopped, for example after a crash, shows **RDFArchitect has stopped** and offers **Reload**. Start RDFArchitect again first.

:::

## Restore unsaved work {#restore}

:::note Desktop app only

- RDFArchitect keeps a copy of every workspace with unsaved changes in its data directory: every two minutes, and once more when it stops ([Data directory and logs](/admin-guide/configuration#desktop-data-directory)).
- The next start offers these copies in **Restore Unsaved Workspaces**. A restored workspace is still unsaved: save it to keep it.
- **Later** puts the question off until the next start. Reloading the window or opening another one does not ask again. Closing the dialog counts as **Later**.
- A copy is removed as soon as its workspace is saved or deleted.
- If RDFArchitect itself crashes, up to the last two minutes of changes can be missing.

:::
