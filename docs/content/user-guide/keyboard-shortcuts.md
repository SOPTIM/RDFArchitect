---
title: Keyboard Shortcuts
---

# Keyboard Shortcuts

All keyboard shortcuts and mouse controls of the editor. In the app, **?** or **Help > Keyboard Shortcuts** shows a shorter overview.

- Entries marked (desktop app) or (server) exist only there. Ctrl+Shift+S is **Save Workspace As** in the desktop app and **Share Snapshot** on a server.
- On macOS, Cmd works wherever Ctrl is listed.
- While the cursor is in a text field, the shortcuts are left to the field. These still work:
  - Esc
  - Save Class, outside dialogs
  - Save Constraints File (server), outside dialogs
  - Open Workspace, Save Workspace and Save Workspace As (desktop app)
- Undo and redo do not work while a dialog is open.

## File

| Action | Keys |
| --- | --- |
| Open Workspace (desktop app) | Ctrl+O |
| Save Workspace (desktop app) | Ctrl+S |
| Save Workspace As (desktop app) | Ctrl+Shift+S |
| Import Schema (RDFS) | Ctrl+I |
| Export Schema (RDFS) | Ctrl+E |
| Import Constraints File | Ctrl+Shift+I |
| Export Generated Constraints (SHACL) | Ctrl+Shift+E |
| Export Documentation | Ctrl+Alt+H |
| Share Snapshot (server, if enabled) | Ctrl+Shift+S |
| Settings | Ctrl+Alt+S |

## Edit

| Action | Keys |
| --- | --- |
| Undo | Ctrl+Z |
| Redo | Ctrl+Y or Ctrl+Shift+Z |
| Save Class (while the class editor has changes) | Ctrl+S |
| Save Constraints File (server, while the open file on the constraints page has changes; in the desktop app, Save Workspace saves it first) | Ctrl+S |
| New Class | Shift+N |
| New Package | Alt+N |
| Edit Package | Ctrl+Shift+K |
| Rename the selected schema, or the workspace | Shift+F6 |
| Copy Class (while text is selected, Ctrl+C copies the text instead) | Ctrl+C |
| Paste | Ctrl+V |
| Paste without Attributes/Enum Entries | Ctrl+Shift+V |
| Paste without Associations | Ctrl+Alt+V |
| Paste Bare | Ctrl+Shift+Alt+V |
| Delete the selected classes, package, schema or workspace | Del |
| Enable / Disable Editing | Ctrl+Alt+R |
| Edit Namespaces | Ctrl+Shift+A |
| New / Edit Profile Header | Ctrl+Alt+P |

Paste options: [Copy and paste classes](/user-guide/structuring-schemas#manage-classes).

## View

| Action | Keys |
| --- | --- |
| Compare Schemas | Ctrl+Shift+C |
| Changelog | Ctrl+Shift+H |
| Migrate Schema | Ctrl+Shift+M |
| Validate Schema | Ctrl+Shift+D |
| Constraints Files | Ctrl+Shift+L |

## Diagram

| Action | Keys and mouse |
| --- | --- |
| Open a class | Click |
| Open the class of a property and highlight the property | Click |
| Open a property or association label | Double-click |
| Open the class of a property without highlighting it | Alt+Click |
| Add a class to the selection | Shift+Click |
| Toggle a class in the selection | Ctrl+Click |
| Select with a box | Drag on the background |
| Add to the selection with a box | Shift+Drag |
| Toggle the selection with a box | Ctrl+Drag |
| Move the view | Drag with the right or middle mouse button |
| Zoom | Mouse wheel |
| Add a bend point to the edge closest to the cursor | Ctrl+Q |
| Delete the edge point under the cursor; held, deletes every point the cursor passes | Ctrl+Shift+Q |
| Lay out the class under the cursor, with the other selected classes, or route the edge under the cursor anew | Alt+Q |
| Clear the marking, then the selection | Esc |

Arranging classes and edges: [Arrange a diagram](/user-guide/diagrams#arrange-a-diagram).

## General

| Action | Keys |
| --- | --- |
| Search (opens the folded search field in a narrow window) | Ctrl+F |
| Close the search results, then the search field | Esc |
| Keyboard Shortcuts | ? |
| Confirm a dialog | Enter |
| Close a dialog | Esc |

In **Unsaved changes** and **File changed elsewhere**, Enter activates the focused button. Right after opening, it saves in the first, if saving is offered, and does nothing in the second.
