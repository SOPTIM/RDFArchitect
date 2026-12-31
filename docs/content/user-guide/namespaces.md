---
title: Namespaces
---

# Namespaces

Manage the prefixes and namespaces of a workspace.

Every workspace has one list of namespaces, each with a prefix such as `cim:` and an IRI such as `http://iec.ch/TC57/CIM100#`. All schemas of the workspace share it. Wherever the app asks for a namespace, you pick one from this list. **Edit Namespaces** is in the **Edit** menu and in the context menu of the workspace. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

![The Edit Namespaces dialog of a workspace with the CGMES 3.0 Equipment and Diagram Layout profiles](/img/screenshots/namespaces.png)

## Defaults and rules

- A new workspace starts with `rdf`, `rdfs`, `owl`, `xsd` and `dc`, plus the ones the administrator configured ([Configuration](/admin-guide/configuration)).
- A workspace imported from [Git](/user-guide/importing#git-import) starts with the prefixes of the imported files instead.
- Importing a schema adds the prefixes of the file.
- A prefix must be unique and a valid prefix name. A trailing `:` is optional.
- The IRI must be valid and end with `#` or `/`.
- Several prefixes may stand for the same IRI.

## Namespaces without prefix

A workspace can use namespaces that have no prefix, for example after importing a file that does not declare one. The application also configures default namespaces, such as `cim` and `uml`.

- An info above the list shows how many of these namespaces have no prefix. Hovering over its info icon explains how to define a prefix for them.
- The info counts every namespace that a schema of the workspace uses in a subject, predicate or object, plus the configured namespaces. Constraints files are not included.
- When typing an IRI, the IRI field suggests these namespaces. Picking a configured namespace fills in its configured prefix if the prefix field is empty.
- Each suggestion shows how the schemas use the namespace:
  - **Predicate**: used as a property. RDF/XML exports need a prefix for it and generate one such as `j.0` if the workspace defines none. Turtle and the other formats write the full IRI instead.
  - **Resource**: used as a subject or object.
  - No tag: configured in the application but not used.
- The [export dialog](/user-guide/exporting#schema) and the [workspace validation](/user-guide/validation#namespace-prefixes) warn about namespaces that RDF/XML exports write with a generated prefix.

## Removing prefixes

- Clicking **-** marks a row for removal: it is struck through and can no longer be edited. Saving deletes it. A new empty row is removed at once.
- A marked row that existed when the dialog was opened shows its original values, because those are what saving deletes. Restoring it brings back the original values.
- Click the restore button of a marked row to keep it.
- Marked rows do not count when checking that prefixes are unique.

## Prefix conflicts on import {#prefix-conflicts}

If a schema file uses a prefix that the workspace, or another file of the same [import](/user-guide/importing), uses for a different namespace, the import stops before anything is stored. A dialog lists each conflicting prefix with the namespaces that claim it and where they come from.

![The import dialog asking how to resolve the prefix cim, claimed by the CIM100 namespace of the workspace and the CIM16 namespace of a CGMES 2.4.15 file](/img/screenshots/prefix-conflicts.png)

For each namespace you can:

- keep the prefix (only one namespace per prefix can)
- enter a different prefix, also for a namespace of the workspace
- clear the field to keep the namespace without a prefix
