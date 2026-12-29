---
title: Structuring Schemas
---

# Structuring Schemas

Create, rename and delete workspaces, schemas, packages and classes.

A workspace holds schemas, a schema holds packages, and a package holds classes ([Concepts](/concepts)). Every action is in the **Edit** or **File** menu and in the context menu of the element. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Workspaces

- A workspace is a tab above the navigation tree. Create one with **+** next to the tabs.
- The create dialog has two tabs: **Empty Workspace** and **Workspace from Git**, which creates the workspace from the RDFS files in a folder of a Git repository ([Importing](/user-guide/importing#git-import)).
- **From XMI...** in the **Empty Workspace** tab imports an Enterprise Architect model into the new workspace ([Importing](/user-guide/importing#xmi-import)).
- A workspace name must be unique and must not contain `/`, `\`, `?` or `#`.
- Deleting a workspace deletes all its schemas and constraints files and cannot be undone.

### Read-only workspaces {#read-only}

In a read-only workspace nothing can be changed. Dialogs only show their content, and diagrams cannot be rearranged.

A workspace starts read-only when it is:

- loaded from a [snapshot link](/user-guide/sharing)
- loaded from the server's database at the start of a session, if the administrator set this up ([Configuration](/admin-guide/configuration))
- opened from a workspace file that was saved while it was read-only

**Enable Editing** in the toolbar (only a lock icon in a window narrower than 1024 pixels), or **Edit > Enable Editing**, makes it editable. On a workspace loaded from a snapshot, this changes only your copy; the stored snapshot stays as it is.

## Schemas {#manage-schemas}

- A schema usually comes from an [import](/user-guide/importing). **Edit > New > Schema** creates an empty one, for example for a small extension profile.
- A schema name must be unique in its workspace, at most 200 characters long, and must not contain `\ / : * ? " < > | ;` or be a name the file system reserves.
- If the profile header names the schema, the navigation tree shows that name ([Profile Header](/user-guide/profile-header#how-the-header-names-the-schema)).
- A deleted schema can be restored with undo until the workspace is reloaded.

## Packages

- A new package's label gets the prefix `Package_`, as in CGMES. The editor shows labels without it; [**File > Settings**](/user-guide/editor#settings) can show it.
- Label and namespace together, with the prefix, must not be the IRI of an existing class or package of the schema. If they are the IRI of an external package, the new package takes its place.
- **default** holds the classes that belong to no package. It cannot be edited or deleted; **View Package** explains this.
- Packages marked **External** belong to another schema that classes of this schema refer to. They cannot be deleted here.
- **Edit Package** on an external package has a **Create Package** button instead of **Save**. It defines the package in this schema with the label, namespace and comment from the editor. Its classes then belong to it, and links to the package and its diagram stay valid.

## Classes {#manage-classes}

- A class created from the diagram background is placed where you clicked. It opens in the [class editor](/user-guide/editing-classes).
- **Paste** has four variants: with everything, without attributes and enum entries, without associations, or the class alone as an abstract class (**Paste Bare**). The package or diagram you paste into is the target.
- If the target schema lacks data types, association targets or superclasses that the copied classes need, a dialog offers to copy them along.
- A pasted class gets the suffix `-Copy` if its label is taken.
- Spaces in the labels of attributes, associations and enum entries become `_` in the IRIs of the copy.
- Attributes and associations of a pasted class are new properties with an `rdfs:domain`, also if the original names its class through [`schema:domainIncludes`](/user-guide/importing#domain-includes).
- Copy and paste are not available in the merged view and in workspace diagrams.

## Delete dialog {#delete-classes-and-packages}

Deleting classes, a package or the [profile header](/user-guide/profile-header) first lists what else is affected. For each entry you choose what happens:

| Affected | Choices | Default |
| --- | --- | --- |
| Class in a deleted package | **Delete**, **Keep**, **Move to default** | Delete |
| Association to a deleted class | **Delete**, **Keep** | Keep |
| Attribute with a deleted class as data type | **Delete**, **Keep** | Keep |
| Subclass of a deleted class | **Delete**, **Keep**, **Remove parent** (only the deleted one) | Keep |

![The delete dialog for the package OperationalLimits, listing contained classes, associations, subclasses and attributes with a choice for each](/img/screenshots/delete-dialog.png)

**Keep** leaves the reference in place although its target is gone. These deletions can be undone ([History](/user-guide/history)).
