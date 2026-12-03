---
title: Namespaces
---

# Namespaces

Manage the prefixes and namespaces of a workspace.

Every workspace has one list of namespaces, each with a prefix such as `cim:` and an IRI such as `http://iec.ch/TC57/CIM100#`. All schemas of the workspace share it. Wherever the app asks for a namespace, you pick one from this list. **Edit Namespaces** is in the **Edit** menu and in the context menu of the workspace. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

![The Edit Namespaces dialog of a workspace with the CGMES 3.0 Equipment and Diagram Layout profiles](/img/screenshots/namespaces.png)

## Defaults and rules

- A new workspace starts with `rdf`, `rdfs`, `owl`, `xsd` and `dc`, plus the ones the administrator configured ([Configuration](/admin-guide/configuration)).
- Importing a schema adds the prefixes of the file.
- A prefix must be unique and a valid prefix name. A trailing `:` is optional.
- The IRI must be valid and end with `#` or `/`.
- Several prefixes may stand for the same IRI.

## Prefix conflicts on import {#prefix-conflicts}

If a schema file uses a prefix that the workspace, or another file of the same [import](/user-guide/importing), uses for a different namespace, the import stops before anything is stored. A dialog lists each conflicting prefix with the namespaces that claim it and where they come from.

![The import dialog asking how to resolve the prefix cim, claimed by the CIM100 namespace of the workspace and the CIM16 namespace of a CGMES 2.4.15 file](/img/screenshots/prefix-conflicts.png)

For each namespace you can:

- keep the prefix (only one namespace per prefix can)
- enter a different prefix, also for a namespace of the workspace
- clear the field to keep the namespace without a prefix
