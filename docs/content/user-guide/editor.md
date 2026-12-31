---
title: The Editor
---

# The Editor

How the editor is laid out and how to find your way around in it.

:::info Desktop app and server
This guide applies to the desktop app and the server alike. Where they differ, the page says so: in tabs, in steps marked **Desktop app:** and **Server:**, or in a box marked *Desktop app only* or *Server only*. Installing either: [Getting Started](/getting-started).
:::

## Layout {#layout}

- **Toolbar:** the menus **File**, **Edit**, **View** and **Help**, the [search field](#search), and **Enable Editing** while the workspace is [read-only](/user-guide/structuring-schemas#read-only). In a window narrower than 1024 pixels, **Enable Editing** shows only a lock icon.
- **Workspace tabs** below the toolbar ([Workspaces as tabs](#workspace-tabs)).
- **Navigation tree** on the left ([Navigation tree](#navigation-tree)).
- **Diagram** in the middle: the package or diagram selected in the tree ([Diagrams](/user-guide/diagrams)).
- **Class editor** on the right while a class is selected ([Editing Classes](/user-guide/editing-classes)).

The borders between navigation tree, diagram and class editor can be dragged.

![The editor with workspace tab, navigation tree, the diagram of the CGMES 3.0 Geographical Location package and the class editor for PositionPoint](/img/screenshots/editor.png)

:::danger Reset Session discards your work
**Help > Reset Session** removes all workspaces of your session, including their history. Anything not saved or exported is lost. Use it only if the application stops responding correctly.
:::

## Change your settings {#settings}

**File > Settings** holds your personal settings:

- **Export:** the default export format and whether exported packages get the prefix `Package_` ([Exporting](/user-guide/exporting#schema)).
- **Visualization:** the default [filters](/user-guide/diagrams#filters) and how edges are drawn ([Diagrams](/user-guide/diagrams)).
- Under **Normalization**, **Normalize comments to xsd:string on RDFS export** is on by default. Clear it and choose **Save** to keep the workspace's comment datatypes in [exported schemas](/user-guide/exporting#schema).

Settings are stored in this browser, not in the workspace.

## Workspaces as tabs {#workspace-tabs}

Each [workspace](/concepts#workspace) is a tab. The workspace actions are in the context menu of the tab and of the empty part of the navigation tree.

- Clicking a tab switches to its workspace. With unsaved changes in the class editor, it asks first whether to discard them.
- **+** at the end of the tabs creates a new workspace. Files dropped onto it are imported into a new workspace ([Drop files](/user-guide/importing#drop-files)).
- A lock on a tab marks a read-only workspace.
- A Git icon on a tab marks a workspace imported from Git ([Import a workspace from Git](/user-guide/importing#git-import)). The tooltip of the tab shows repository URL, branch, path and the short commit hash.

## Navigation tree {#navigation-tree}

The tree shows the active workspace:

- **Schemas**, each under the title from its profile header, its keyword or its name ([Concepts](/concepts#schema)).
- **Packages** of each schema. External packages are marked **External**; the **default** package comes last.
- **Classes** of each package.
- **Diagrams** of your own, per schema and for the whole workspace ([Diagrams](/user-guide/diagrams#custom-diagrams)).

Most actions in the menu bar apply to what is selected in the tree.

## Find a class or property {#search}

The search field finds classes, attributes, associations, enum entries and packages by their label.

- The picker at the start of the field sets the scope: all workspaces, the current workspace, schema or package.
- In a diagram that is not a package, such as a custom diagram, the scope **Current Package** searches like **Current Schema**.
- Results appear from three characters on; case does not matter.
- A result for an attribute, association or enum entry opens the class that declares it, with that row highlighted in the class editor.
- Attributes and associations whose `rdfs:domain` is missing or names no class of the schema are not found.
- Results from external packages are marked **[external]**.
- In a window narrower than 768 pixels, the field folds into a magnifier button so that the menu bar keeps its room. Click it or press **Ctrl+F** to open the field below the toolbar, and **Esc** to close it again.

![Search results for "Terminal" across the CGMES 3.0 Equipment and Topology schemas of a workspace](/img/screenshots/search.png)

## The desktop app window {#desktop-app-window}

:::note Desktop app only

- The editor opens in a window without tabs or address bar, provided by Chrome, Edge, Brave or Chromium, whichever is installed. Edge is part of every Windows 10 and 11.
- Without any of them, the editor opens in a tab of your default browser.
- The window keeps its position, settings and storage in a browser profile of its own, apart from your normal browsing.
- Starting RDFArchitect again while it runs opens another window of the same app, with the same workspaces. This also applies to a newer version: close all windows first to start the newer one.
- Only the user who started RDFArchitect can use it. Other users of the same computer, for example on a shared Windows server, run an RDFArchitect of their own.
- Unsaved changes are marked by **Unsaved** in the toolbar and a dot on the workspace tab: [Saving Workspaces](/user-guide/saving-workspaces#save-and-open).
- Closing the app: [Close the app](/user-guide/saving-workspaces#closing).

:::

How the app picks the browser can be changed: [Command-line options](/admin-guide/configuration#desktop-options).
