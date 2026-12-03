---
title: Profile Header
---

# Profile Header

Edit the metadata that identifies a schema as a profile.

Every CGMES and ENTSO-E profile carries a header: title, keyword, version IRI, description, licence and similar fields. In a CGMES 3.0 profile it is an ontology object, which RDFArchitect calls the profile header. CGMES 2.4.15 profiles have no such object; they state keyword and version on a class whose name ends in `Version`.

Every action is in the **Edit** menu and in the context menu of the schema. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Edit the header

![The Edit Profile Header dialog of the CGMES 3.0 Equipment schema with its header entries](/img/screenshots/profile-header.png)

- Each entry has an IRI and a value. The value is a literal with a data type, or an IRI.
- **Add CGMES 3.0 Entries** (under **+**) offers the fields of a CGMES 3.0 header. Fields the header does not have yet are preselected.
  - **Override** replaces an existing entry.
  - **Autogenerate** derives the value: `dcterms:modified` from the last change to the schema, `dcterms:issued` from the existing value or the current date and time.
- The [schema export](/user-guide/exporting#schema) can generate the same values. It writes them into the header in the workspace too.
- Deleting the header uses the [delete dialog](/user-guide/structuring-schemas#delete-classes-and-packages).

## How the header names the schema

The navigation tree, schema pickers and the changelog name a schema by the first of:

1. the profile's own name (for example `Core Equipment Vocabulary`)
2. its keyword (for example `EQ`)
3. the schema name

- If the profile has a name, its keyword is shown as a badge next to it in the tree.
- Two schemas that would read alike get their schema name appended.
- Hovering a schema in the tree shows its version and description.
- Renaming the schema does not change this name.
