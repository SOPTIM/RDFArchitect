---
title: SHACL — Constraints
sidebar_position: 7
---

# SHACL — Constraints

SHACL (Shapes Constraint Language) is how CGMES and ENTSO-E express the data-quality rules that an exchange file must satisfy: "every `ACLineSegment` must have exactly one `length`", "every `Terminal` must reference a `ConductingEquipment`", and so on. RDFArchitect can generate, import, edit, view, and export SHACL rules; validation of instance data is done outside RDFArchitect.

![SHACL view](/img/screenshots/shacl.png)

## Two sources of SHACL

RDFArchitect distinguishes two kinds of shapes and stores them separately:

- **Generated SHACL.** SHACL shapes that can be derived from the schema itself. They include, among other things, constraints for the multiplicity of associations and the datatype of attributes. This set is always in sync with the current state of the graph.
- **Custom SHACL.** Shapes that you import or author separately — typically the official SHACL files that ship with a CGMES or ENTSO-E release. These can be edited freely in RDFArchitect and are *not* regenerated when the schema changes.

When you view SHACL for a graph, both sets are shown and clearly labelled.

### Datatypes of attributes

Generated SHACL, fixed and default values, and migrations type an attribute with a CIM primitive as follows:

- Most primitives map to the XSD datatype of the same name, for example `Float` to `xsd:float`.
- `MonthDay` maps to `xsd:gMonthDay`.
- `URI`, `IRI`, `StringIRI` and `URL` map to `xsd:anyURI`.
- `StringFixedLanguage`, `UUID` and `Version` map to `xsd:string`.
- `LangString` maps to `rdf:langString`. Fixed and default values have no language tag, so on these attributes they are typed `xsd:string`.
- Any other primitive, such as one a profile defines itself, maps to `xsd:string`.

## Viewing SHACL at graph level

**View → View Constraints (SHACL)** opens the full-view dialog. Two tabs: **Generated** (read-only TTL output) and **Custom** (editable TTL). The custom tab can be saved after editing.

## Viewing SHACL at class level

In the class editor, every attribute and association row has a SHACL icon. Clicking it opens the **property-specific constraints (SHACL) dialog** — the subset of both generated and custom shapes that target that exact property on that exact class. This is by far the fastest way to answer the question *"what constraint is enforced on this attribute?"* without leaving the class you are looking at.

A similar dialog exists at the class level to inspect the NodeShapes and the PropertyShapes related to the properties of the selected class. Its PropertyShapes are grouped by property and sorted by `sh:order`:

- The groups are sorted by the lowest `sh:order` of their shapes. Groups with the same order are sorted by name.
- The shapes within a group are sorted by their `sh:order`.
- Fractional values such as `0.1` are kept. A missing or non-numeric `sh:order` counts as 0.
- Derived PropertyShapes are sorted the same way within each superclass.

## Editing Turtle

The constraints (SHACL) dialogs show Turtle in a code editor:

- Turtle is highlighted, and so is the SPARQL inside `sh:select`, `sh:ask`, `sh:construct` and `sh:update`.
- The editor has undo and redo, find and replace (Ctrl+F, Ctrl+H), line comments (Ctrl+/), folding and word completion (Ctrl+Space).
- In the class and property dialogs, each editable shape has its own editor, which is as tall as its text. Only the dialog scrolls vertically.
- Read-only shapes in these dialogs, such as generated and inherited shapes, are shown as highlighted text without an editor.

## Importing custom SHACL

**File → Import → Constraints (SHACL)** uploads a SHACL file into the currently selected graph. Supported formats are the same as for schema import (TTL, RDF/XML, N-Triples); TTL is the default and recommended format.

## Exporting SHACL

**File → Export → Constraints (SHACL)** downloads a SHACL file. The dialog asks which workspace and graph to use, which parts to include (generated, custom, or both), and in which format. TTL is the default.
