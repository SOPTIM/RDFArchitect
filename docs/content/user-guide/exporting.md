---
title: Exporting
---

# Exporting

Export a schema as RDF, its SHACL, or documentation as HTML or AsciiDoc.

Every export covers one schema and is in **File > Export** and in the schema's context menu. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts). To pass on a whole workspace instead, see [Saving Workspaces](/user-guide/saving-workspaces) and [Sharing](/user-guide/sharing).

## Schema {#schema}

- Formats: RDF/XML (default, the format of the CGMES and ENTSO-E profiles), Turtle, N-Triples. The default can be changed in [**File > Settings**](/user-guide/editor#settings).
- **Generate ontology entries** fills in [profile header](/user-guide/profile-header) entries from the schema. The selected entries are also written into the header in the workspace. Clear them to export the header unchanged.
- The file uses the namespaces of the workspace as prefixes.
- **Validate against CGMES Version** (3.0 or 2.4.15) decides which checks the schema is validated against. It is preselected from the schema's profile header and can be changed.
- Package labels and IRIs are written without the prefix `Package_`, unless **Use 'Package_' prefix** is checked in **File > Settings**.
- By default, RDFS exports use `xsd:string` for all comments. To keep the workspace's comment datatypes, clear **Normalize comments to xsd:string on RDFS export** under [File > Settings > Normalization](/user-guide/editor#settings). This setting applies only to the exported copy. In RDF/XML, `rdf:XMLLiteral` comments that are not well-formed XML are always written as `xsd:string`.

### Validation {#schema-validation}

The dialog runs the schema checks of [Validation](/user-guide/validation#validate-a-schema) on the selected schema and reports what they find. The export stays possible, whatever is found.

- A hint names how many errors, warnings and infos there are. **Show Findings** lists them, grouped by severity, in the same table the validation report uses.
- The hint takes the color of its most severe finding: red for an error, orange for a warning, blue when there are only infos.
- With RDF/XML selected, the findings also cover the namespaces that the export writes with a generated prefix such as `j.0`. **Create Namespaces** opens the [namespace dialog](/user-guide/namespaces) on top of the export dialog with a new row for each of them. Configured namespaces get their configured prefix, the others need a prefix. After saving, the findings update.
- Nothing is shown when the schema passes the checks.

## SHACL {#shacl}

- **File > Export > Generated Constraints (SHACL)** exports the SHACL generated from a schema. A constraints file is downloaded from the constraints page ([SHACL](/user-guide/shacl#export)).
- The default format is Turtle, unless a default export format is set in **File > Settings**.

## Documentation {#documentation}

The export is a ZIP file with the document (HTML or AsciiDoc, same content) and a folder `images/` with one diagram per package (PNG or SVG).

- The document lists the classes by stereotype, then concrete classes, abstract classes and enumerations. Each class has its comment, own and inherited properties, and its package diagram.
- Package diagrams are either linked from each class or shown inline with every class. Inline makes the document much longer.
- The diagrams are drawn in the browser, so a large schema takes a while. A diagram that cannot be drawn is left out and named in the dialog.

### AsciiDoc output {#asciidoc}

For documentation toolchains such as Asciidoctor, Antora or PDF conversion:

- Sections start at level 1 (`==`). To include the file deeper in a larger document, use `include::EQ.adoc[leveloffset=+1]`.
- Every class has an anchor prefixed with the schema name, for example `[[EQ_BoundaryPoint]]`, so several schemas can be included in one document. Link to a class with `xref:EQ_BoundaryPoint[]`.
- Types and superclasses are cross-referenced only when the class is part of the same export.
- Keep `images/` next to the `.adoc` file, or set `:imagesdir:`.
