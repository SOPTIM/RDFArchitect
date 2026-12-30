---
title: SHACL
---

# SHACL

Keep SHACL constraints files in a workspace, edit them, and view the shapes of a class or property.

SHACL (Shapes Constraint Language) expresses the rules that data exchanged against a profile must meet, for example "every `ACLineSegment` has exactly one `length`". CGMES and ENTSO-E releases ship such rules as SHACL files.

Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Generated shapes and constraints files

- **Generated constraints** are derived from a schema, for example from multiplicities and data types. They always match the current schema and cannot be edited ([SHACL Generation](/developer-guide/internals/shacl-generation)).
- **Constraints files** are Turtle files kept in the workspace, typically the official SHACL files of a release or rules of your own.
  - A file belongs to the workspace, not to a schema. One file can hold rules for classes of several schemas.
  - The text is kept as written, with its comments, order and line endings.
  - Each file has a name that is unique in the workspace. Names follow the rules for schema names.

## Constraints page {#page}

**View > Constraints Files** (Ctrl+Shift+L) opens the constraints files of the workspace selected in the editor.

- The workspace is named above the list.
- The list on the left shows the files by name, with a filter. A file whose text does not parse is shown in red.
- Selecting a file opens it in the [Turtle editor](#turtle-editor).
- **Save** stores the text; on a server, so does Ctrl+S. **Discard** goes back to the saved text.
- A link to a file, such as **line &lt;n&gt;** in the class view, opens it at that line. The address then shows the page without the file again, so reloading the page does not open it once more.
- **New** creates an empty file, **Import** adds a file ([Import](#import)).
- The buttons next to the file name rename, download and delete the open file.
- Undo and redo in the **Edit** menu cover creating, changing, renaming and deleting files. Ctrl+Z inside the editor undoes typing only.
- In a [read-only workspace](/user-guide/structuring-schemas#read-only) the files can be read and downloaded, not changed.

![The constraints page with the official Equipment SHACL file opened at the shape ACLineSegment.r-datatype](/img/screenshots/constraints-files.png)

### Files of a schema {#profiles}

A release describes its profiles in PROF files, such as `CGMES-EQ-PROF.rdf`. They tell which SHACL files belong to which profile. [Import](#import) them like the SHACL files of the release. The list then shows an **Applies to** select below the filter, and marks the PROF files.

- **All files** is selected first.
- Each schema that belongs to a profile can be selected, for example "Equipment (EQ)". The list then shows:
  - the files that a profile of the schema names, each with the role the profile gives it (**constraints** or **validation**);
  - the files that a profile names but the workspace lacks, in gray and marked **missing**.
- Below the select, the page counts the files that apply and those that are missing. **Show &lt;n&gt; files that no profile names** adds the files that belong to no profile of the workspace. PROF files are not counted there.
- A schema belongs to a profile by the version IRI in its [profile header](/user-guide/profile-header). A schema without a version IRI, or with another one, is not offered.
- A file belongs to a profile by its exact name. Percent-encoded characters in the PROF file count as the characters they stand for: `my%20file.ttl` names `my file.ttl`. For a file that the import converts to Turtle, `<name>.ttl` counts too.
  - Renaming a file breaks the link: the name in the profile is then shown as missing, and the renamed file counts as named by no profile. Rename it back, or change the name in the PROF file.
- The links follow every change to the files and schemas, also undo and redo. They are not stored.
- RDFArchitect never downloads a file that a profile names.
- A PROF file that does not parse, names no resource or holds more than 10,000 links to resources and files is treated as any other constraints file.

![The constraints page with the files that apply to the schema Topology, their roles and the missing files](/img/screenshots/constraints-profiles.png)

### Unsaved changes

- Opening another file, deleting the file, selecting another workspace or leaving the page with unsaved changes asks **Save**, **Discard** or **Cancel**.
- Undo and restore save the open file first; undo then takes that save back. Redo stops with a message until the unsaved changes are discarded, because saving them would remove the changes that can be redone.
- In the desktop app, **Save Workspace** (Ctrl+S, also while typing in the editor) saves the open file first, so the workspace file holds what the editor shows. If the file cannot be saved, for example because it was changed elsewhere, the workspace is not saved either.
- **Cancel** on another workspace keeps the file open and selects its workspace again, so that menus and undo act on the workspace the page shows.
- Renaming the workspace keeps the file open with its unsaved changes. Deleting the workspace deletes its files, so their unsaved changes are dropped without asking.
- In a read-only workspace, unsaved changes can only be discarded. Until then, undo, redo, restore and **Save Workspace** stop with a message.
- A file deleted elsewhere stays open while it has unsaved changes, so that its text can be copied. Saving it fails with "The file was deleted elsewhere."

### Saving

- One save runs at a time. A save asked for while another runs waits for it and then stores what is still unsaved.
- A text that does not parse is saved anyway. The page shows the error with its line and column, and **Go to line** jumps there. The file is skipped in the class and property views until it parses.
- If the file was changed elsewhere since it was opened, for example in another browser tab, saving asks first:
  - **Reload** opens the stored text and drops the edits made here.
  - **Overwrite** saves the edits made here over the stored text.

## Import {#import}

**File > Import > Constraints File (SHACL)** (Ctrl+Shift+I), **Import** on the constraints page, or **Constraints (SHACL) > Import File into Workspace** in the context menu of a schema adds a file to the workspace.

- Accepted formats: Turtle (`.ttl`), RDF/XML (`.rdf`, `.xml`, `.owl`) and N-Triples (`.nt`). The file extension decides the format.
- Turtle is kept as written. Turtle and N-Triples must be UTF-8.
- RDF/XML and N-Triples are converted to Turtle once and stored as `<name>.ttl`.
- Turtle that does not parse, for example because it uses a prefix it does not declare, is imported anyway, also when it replaces a file. The constraints page opens it and shows the error, as after [saving](#saving) such a text.
- RDF/XML and N-Triples that do not parse are not imported.
- A file name that is not allowed is changed: characters such as `;` and `:` become `_`, a name Windows reserves gets a `_` (`CON.ttl` becomes `CON_.ttl`), and a long name is cut to 200 characters.
- If the workspace already has a file with this name, RDFArchitect asks whether to replace it. Replacing changes its text; undo brings the old text back.

Workspace files of earlier versions hold custom SHACL per schema. Opening such a file turns each schema's custom SHACL into a constraints file named `<schema name>-shacl.ttl` ([Workspace files](/user-guide/saving-workspaces#workspace-files)).

## Constraints of a class or property {#class-and-property}

**Constraints** in the [class editor](/user-guide/editing-classes) and the SHACL button in each property row show the shapes of a class or property. Both views are read-only.

- **Constraints Files** lists, per constraints file, the shapes that mention the class or property, in the class view also those of its inherited properties. A file only appears if it holds such a shape. A file mentioning a class does not mean its rules apply to the schema: profiles share class IRIs.
- **Applies to &lt;schema&gt; (&lt;profile&gt;)** next to a file name marks a file that a [profile of the schema](#profiles) names. These files come first. A file without this mark only mentions the class or property.
- **Generated Constraints** shows the shapes generated from the schema.
  - Compound classes without the stereotype `rdf`, such as `StreetAddress`, have generated constraints like concrete classes: a node shape and the property shapes of their attributes. They check the nested values of the compound class.
- Until the shapes are loaded, both tabs show **Loading constraints…**; if they cannot be loaded, **The constraints could not be loaded.**
- The file name opens the file on the constraints page. Unsaved changes of the class are asked about first. **line &lt;n&gt;** next to a shape opens the file at the line where the shape starts. Shapes without a name (blank nodes) are listed under the name of their `sh:path` and have no line link.
- A property shape is any subject of `sh:path`, also without `rdf:type sh:PropertyShape`. It belongs to every property its path names, also in a list, in `sh:alternativePath` or as `sh:inversePath` of the opposite association. Shapes that hold nothing but `sh:path`, as in the property lists of `sh:closed` shapes, are left out.
- The class view lists the shapes of every attribute and association of the class and its superclasses, as their property views do, whatever their node shape targets, and the other property shapes of node shapes with `sh:targetClass` of the class.
- The NodeShapes of the class view are those with `sh:targetClass` of the class or `sh:targetSubjectsOf` one of its attributes or associations.
- In the class view, the PropertyShapes are grouped by property. The groups are sorted by the lowest `sh:order` of their shapes, then by name. Within a group, the shapes are sorted by `sh:order`.
- The class view also lists the classes that refer to this class, and its superclasses, closest first.

**Constraints (SHACL) > View Generated** in the context menu of a schema shows the generated shapes of the whole schema.

![The generated SHACL of the class ACLineSegment, with its node shape, the property shapes of bch and the classes referring to it](/img/screenshots/shacl.png)

### Turtle editor {#turtle-editor}

- Turtle is highlighted, and so is the SPARQL inside `sh:select`, `sh:ask`, `sh:construct` and `sh:update`.
- The editor has undo and redo, find and replace (Ctrl+F, Ctrl+H), line comments (Ctrl+/), folding and word completion (Ctrl+Space).
- After an edit, the editor writes one line ending throughout (the one most lines use) and no byte order mark.
- In the class and property views, each shape has its own editor, as tall as its text. Only the dialog scrolls vertically.

## Datatypes of attributes {#datatypes}

Generated SHACL, fixed and default values, and migrations type an attribute with a CIM primitive as follows:

- Most primitives map to the XSD datatype of the same name, for example `Float` to `xsd:float`.
- `MonthDay` maps to `xsd:gMonthDay`.
- `URI`, `IRI`, `StringIRI` and `URL` map to `xsd:anyURI`. Generated SHACL accepts an IRI or an `xsd:anyURI` literal as their value.
- `StringFixedLanguage`, `UUID` and `Version` map to `xsd:string`.
- `LangString` maps to `rdf:langString`. Fixed and default values have no language tag, so on these attributes they are typed `xsd:string`.
- Any other primitive, such as one a profile defines itself, maps to `xsd:string`.

Generated SHACL checks attributes of other types as follows:

- Enumeration: the value is one of its entries.
- Compound, such as `StreetAddress`: the value is a blank node of that class, with an `rdf:type`. The attributes inside it are checked like those of any other class, by the node shape of the compound class.
  - A value of a subclass is only accepted if the validated data contains the `rdfs:subClassOf` statement and the value has no attributes that only the subclass defines.
  - An `rdf:XMLLiteral`, such as a value written with `rdf:parseType="Statements"`, is reported. This includes `forwardDifference` and `reverseDifference` in NC Dataset Metadata, whose class `dcatcim:Statements` does not have the stereotype `rdf`.
- Compound with the stereotype `rdf`, such as `Statements` of a difference model header or `rdf:Statement` in NC Dataset Metadata: the value is either an `rdf:XMLLiteral` or a blank node of that class, with an `rdf:type`. The attributes inside the blank node are not checked.
- Any other type, such as a class without one of these stereotypes or from another schema: the type of the value is not checked.

## Export

- The download button on the constraints page saves a file as stored.
- The generated shapes of a schema: [Exporting](/user-guide/exporting#shacl).
- There is no export that merges generated shapes and constraints files.

## Limitations

- [Snapshots](/user-guide/sharing) do not contain the constraints files. Send the workspace file when they matter.
- RDFArchitect does not check whether a file's rules fit the schemas. A rule that names a class no schema has is kept and shown nowhere.

## Validating instance data

RDFArchitect does not validate instance data against SHACL. Download the files and run them against your data with a SHACL engine, for example Apache Jena's `shacl` command, pySHACL or TopBraid.
