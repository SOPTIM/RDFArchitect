---
title: Exporting
---

# Exporting

Export a schema as RDF, its SHACL, or documentation as HTML or AsciiDoc. Export a whole workspace to Git.

Exports are in **File > Export**. Those of a single schema are also in the schema's context menu. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts). To pass on a whole workspace instead, see [Saving Workspaces](/user-guide/saving-workspaces) and [Sharing](/user-guide/sharing).

## Schema {#schema}

- Formats: RDF/XML (default, the format of the CGMES and ENTSO-E profiles), Turtle, N-Triples. The default can be changed in [**File > Settings**](/user-guide/editor#settings).
- **Generate ontology entries** fills in [profile header](/user-guide/profile-header) entries from the schema. The selected entries are also written into the header in the workspace. Clear them to export the header unchanged.
- The file uses the namespaces of the workspace as prefixes.
- **Namespaces without prefix**: with RDF/XML selected, a warning lists the namespaces that the export writes with a generated prefix such as `j.0`. **Create Namespaces** opens the [namespace dialog](/user-guide/namespaces) on top of the export dialog with a new row for each of these namespaces. Configured namespaces get their configured prefix, the others need a prefix. After saving, the warning updates. The export stays possible.
- Package labels and IRIs are written without the prefix `Package_`, unless **Use 'Package_' prefix** is checked in **File > Settings**.
- By default, RDFS exports use `xsd:string` for all comments. To keep the workspace's comment datatypes, clear **Normalize comments to xsd:string on RDFS export** under [File > Settings > Normalization](/user-guide/editor#settings). This setting applies only to the exported copy. In RDF/XML, `rdf:XMLLiteral` comments that are not well-formed XML are always written as `xsd:string`.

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

## Export a workspace to Git {#git-export}

**File > Export > Workspace to Git...** writes the active workspace to a folder in a Git repository: the `.rdfa` file and the RDFS files of its schemas. They go into one commit, which is pushed to the branch. If RDFS files have to be reformatted, a separate commit comes first.

- For a workspace imported from or exported to Git, the dialog is filled in with the last repository, branch, folder and file name.
- **Token:** an access token that may push to the repository. It is used for this export only and not stored.
- **Branch:** an existing branch. Empty means the default branch. **Browse...** loads the branches of the repository to choose from and shows the name of the default branch in the empty field.
- **Folder:** empty means the repository root. A missing folder is created. **Browse...** shows the folders of the branch with their files, as in the [import from Git](/user-guide/importing#git-import). Every folder can be selected. A path that does not exist is marked as a new folder. A private repository needs the token first. If the branch is too large to list, enter the path.
- **File name:** empty means the name of the workspace. `.rdfa` is added if it is missing.
- **Commit message:** empty means `Export workspace` and the name of the workspace.
- **Author name** and **Author email:** the author of the commit, visible to everyone who can read the repository. Enter both or neither. Empty means `RDFArchitect`. They are used for this export only and not stored. If the Git host accepts only commits of known users, enter the email address of your account there.

**RDFS files**

- Each schema is compared with the RDFS file of the same name, as in the [import from Git](/user-guide/importing#git-import). Files whose content is the same are only written if they have to be reformatted. Language tags and datatypes of comments do not count as a difference.
- A changed file keeps its name and format (RDF/XML, Turtle or N-Triples). It is written anew: statements are sorted, IRIs are written in full in RDF/XML, and comments of the file format, for example `<!-- -->`, are lost, except for the license text at the top. The `rdfs:comment` texts are written as in the [export of a schema](#schema), without language tags, because a workspace does not keep them.
- A changed file keeps its own prefixes. Prefixes of the workspace are only added for properties whose namespace the file does not declare. A new file gets the prefixes of the workspace.
- Package names are written as they are in the workspace. The setting **Use 'Package_' prefix** has no effect here. A file that differs only in this prefix is not written.
- A schema without a file gets a new RDF/XML file named after the schema.
- Schemas from a ZIP archive in the folder are not written as RDFS files. Their changes are only in the `.rdfa` file.
- The same applies to schemas from files in formats that hold several graphs or not every statement, for example JSON-LD, TriG, N-Quads or SHACL Compact.
- A file with more than a dozen blank nodes is not written if all values match. The dialog lists it.
- RDFS files that belong to no schema, for example after a schema was renamed or deleted, stay in the folder.
- After the export, the dialog lists schemas in ZIP archives and in files of such formats, and files without a schema.

**Reformatted RDFS files**

RDFS files of the workspace that are not in the format of RDFArchitect, for example because another tool wrote them, are reformatted. This happens in a separate first commit `Reformat RDFS files`, which does not change their content. The second commit with your commit message contains the changes and the `.rdfa` file. Both are pushed together.

- **First export to a folder without a `.rdfa` file:** a dialog lists the files that are reformatted. **Reformat and Push** continues, **Cancel** writes nothing.
- **Keep license text:** keeps the comments at the top of the files. Checked by default, and only shown if a listed file has such comments.
- **Later exports:** files that another tool wrote again are reformatted without a dialog. The license text is kept.

**Existing files** are only replaced if the workspace comes from the newest commit of the folder. This also holds for a new branch that starts at this commit.

If somebody changed an RDFS file outside RDFArchitect, the workspace does not contain that change, even after an import: the `.rdfa` file takes precedence. A confirmation dialog then lists the schema files that do not match the `.rdfa` file in Git. **Replace and Push** replaces them with the state of the workspace. **Cancel** writes nothing. To keep the change, make it in the workspace too.

The dialog shows an error and nothing is written if:

- a file would have to be replaced, but the branch has new commits since the last import or export, or the workspace does not come from this folder. Import the workspace again, or choose another folder or branch
- several RDFS files match a schema, for example `Equipment.rdf` and `Equipment.ttl`, or a new file would differ from another one only in upper and lower case
- the folder has no `.rdfa` file yet and contains a file named like a schema that is not readable as RDF, for example an XMI export `Equipment.xml`
- a schema has changed, the folder has no `.rdfa` file yet, and the schema could come from several files, for example from `Equipment.rdf` and from a ZIP archive that also contains it
- the name of the workspace file, a new RDFS file or a new folder is not allowed on Windows, for example because it contains a colon
- the branch contains a folder whose path differs only in upper and lower case
- a schema contains a character that the file format does not allow, for example a control character in a comment
- the folder contains a workspace file with another name, because an import accepts only one per folder
- somebody pushes to the branch during the export, or the server is busy with other exports. Try again
- the Git host refuses the push, for example because the branch is protected or the token has no write access. The dialog shows the reason if the host gives one

If the connection breaks during the push, RDFArchitect checks whether the commit arrived. If the Git host does not answer in time, the dialog asks you to check the branch before you try again.

Every export creates a commit, also if the workspace has not changed.
