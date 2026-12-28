---
title: Importing
---

# Importing

Bring schemas and constraints files into a workspace: from RDFS and SHACL files, from a Git repository, or from an Enterprise Architect model.

Each imported profile becomes one [schema](/concepts#schema). How CGMES releases and Network Code Profiles are usually split into workspaces and schemas: [Typical setup](/concepts#typical-setup). The RDFS and XMI imports are in **File > Import**. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

Other imports have their own pages: constraints files in [SHACL](/user-guide/shacl#import), workspace files (`.rdfa`) in [Saving Workspaces](/user-guide/saving-workspaces).

## Import a schema (RDFS) {#rdfs-import}

![The Import Schema (RDFS) dialog after importing three CGMES 3.0 files, each marked as imported](/img/screenshots/import-schema.png)

**Files:**

- RDF/XML (`.rdf`), Turtle (`.ttl`), N-Triples (`.nt`). CGMES and ENTSO-E releases ship as RDF/XML and import as they are.
- Several files at once, or a `.zip` archive. Every schema file in the archive, also in subfolders, becomes a schema of its own.
- SHACL files, on their own or among the others. They become constraints files ([below](#shacl-files)).
- Turtle and N-Triples files must be UTF-8. Others are listed as failed.
- Folders cannot be imported; pack them into a `.zip`.

**Behavior:**

- Without a workspace chosen, the import goes into the workspace `default`.
- A schema is named after its file without the extension. Characters not allowed in a schema name become `_` ([Schema names](/user-guide/structuring-schemas#manage-schemas)). A name already taken gets a number appended.
- **Cancel** stops after the current file. The files read up to then are still imported.
- Closing the dialog while the import runs works like **Cancel**.
- If the files declare a prefix differently from the workspace, the dialog asks how to resolve it: [Prefix conflicts](/user-guide/namespaces#prefix-conflicts).
- At the end the dialog lists files that could not be read, and properties that were imported but are not shown in the editor (properties without the CIM attribute stereotype or association data).
- A read-only workspace takes no imports ([Read-only workspaces](/user-guide/structuring-schemas#read-only)).

## Import a workspace from Git {#git-import}

Creates a new workspace from the RDFS and SHACL files in a folder of a Git repository. Open it with:

- **Workspace from Git** in the **New Workspace** dialog (**+** next to the workspace tabs)
- **File > Import > Workspace from Git...**
- **Create Workspace from Git** in the empty editor

**Fields:**

- **Name:** the name of the new workspace. Suggested from the last folder of **Path**, or from the repository name if **Path** is empty, until you edit it.
- **Repository URL:** the `https://` or `http://` clone URL, for example `https://github.com/entsoe/CGMES-AP.git`. Works with every Git host that serves Git over HTTP(S), unless the administrator allows only some hosts. A URL with a user name, token, query (`?...`) or fragment (`#...`) is refused; enter the token in **Token**.
- **Branch:** empty for the default branch of the repository.
- **Path:** the folder in the repository, for example `CGMES/RDFS`. Empty for the repository root.
- **Token:** a personal or project access token, only for private repositories. Works with GitHub and GitLab, not with Bitbucket Cloud. Use a token that can only read this one repository.

**Behavior:**

- Only the newest commit of the branch is fetched, without history.
- Imported are the schema files (same formats as the [RDFS import](#rdfs-import)) and `.zip` archives directly in **Path**. Subfolders and other files are ignored.
- The token is sent to the RDFArchitect server with this import only. RDFArchitect does not store it: not in the browser, not in the workspace, not in workspace files. If the browser offers to save it as a password, decline. With an `http://` URL, the dialog warns that the token is sent unencrypted to the Git host.
- While the repository is read, the dialog shows **Reading the repository...**. **Cancel** stops reading.
- After the files are read, the import works like the [RDFS import](#rdfs-import): progress, [prefix conflicts](/user-guide/namespaces#prefix-conflicts) and **Cancel**. SHACL files become [constraints files](#shacl-files).
- A cancelled or failed import, or one that imports neither a schema nor a constraints file, leaves no workspace behind.

**Errors** are shown in the dialog next to the fields, and no workspace is created:

- the URL is refused (see **Repository URL**)
- the repository does not exist or cannot be accessed: a private repository without a token, or a token that is invalid or lacks access
- the branch or the folder does not exist
- the folder holds no RDFS files, SHACL files or `.zip` archives
- the Git host cannot be reached, or the server does not allow it
- the repository is too large, or fetching it takes too long. The limits are set by the server administrator ([Git import](/admin-guide/configuration#git-import)).

Git submodules are not followed. For a repository whose profiles are in submodules, such as `entsoe/application-profiles-library`, enter the URL of the submodule repository instead.

## SHACL files among the imported files {#shacl-files}

The RDFS import and the [Git import](#git-import) decide by the content of a file, not by its name, what it becomes:

| Content | Becomes |
| --- | --- |
| Classes, properties or packages | a schema |
| SHACL | a [constraints file](/user-guide/shacl) of the workspace |
| Both | a schema and a constraints file, each with the whole content |
| Neither, but a profile description (`prof:Profile`), such as `CGMES-EQ-PROF.rdf` | a constraints file |
| Neither, but the SHACL prefix is declared, for example a file that only imports other SHACL files | a constraints file |
| Neither | a schema |

- A constraints file is named after its file, with the extension `.ttl`. A name entered for the schema does not apply to it. A name already taken gets a number appended; no constraints file is replaced.
- Turtle is stored as written, other formats are converted to Turtle.
- Turtle with SHACL or a profile description that does not parse is stored as a constraints file and reported as a warning with the line of the error. If schema content was found before the error, or in any other format, the file is not imported.
- Constraints files keep their own prefixes and are not part of [prefix conflicts](/user-guide/namespaces#prefix-conflicts).
- The result names the number of schemas and constraints files and says for each file what it became.
- One import is one undo step.

## Drop files onto the editor {#drop-files}

Files dragged from the file manager open the import dialog with the files already selected:

- **Onto the navigation tree:** imports into the active workspace.
- **Into the middle of an empty workspace** (**No schema yet**): imports into that workspace.
- **Into the middle of the editor when there is no workspace** (**No workspace yet**): imports into a new workspace.
- **Onto + next to the workspace tabs:** imports into a new workspace. An Enterprise Architect export dropped here opens the [model import](#xmi-import).
- **Onto a workspace tab:** switches to that workspace after a moment, so you can drop onto its tree.

## Import a model (Enterprise Architect XMI) {#xmi-import}

Imports the Enterprise Architect model that the profiles are maintained in, instead of the RDFS released from it. One export becomes one new workspace. The import is also offered as **From XMI...** in the **New Workspace** dialog.

**Supported exports:**

- Enterprise Architect XMI 2.5.1
- Enterprise Architect XMI 2.1; such an export carries no diagrams

Export the entire model including its metadata, so that no references are missing.

**Choosing schemas:**

- Every package can become a schema. A schema is the package you pick plus everything its classes need, shown per row as `26 classes + 7 dependencies`.
- A package marked `profile` declares a namespace of its own and is taken whole, the way a release ships it.
- A class diagram that draws a class you did not pick is greyed out.

**Namespaces:**

- **Model** is the namespace of nearly every resource, **Extension** that of the elements with the stereotype `Entsoe` or `European`.
- An export carries the namespaces of the CIM generation it was made in, which are not always the ones the schema is to be written in. Check both before importing.
- All other prefixes are taken over unchanged.

**Warnings:** what could not be taken over as the export states it is reported as `n warnings`:

- attributes typed with something the export does not declare
- classes declared more than once
- header fields that match no field of the profile header

Such an attribute keeps its type as a dangling reference. Importing the package that declares the type completes it.

## Limitations

- Uploads are limited to 256 MB by default; a server administrator can raise the limit ([Upload size](/admin-guide/configuration#upload-size)). A CGMES profile has a few MB.
- XMI import: multiple inheritance is not supported. A class with several superclasses keeps all of them on import, but editing the class can lose all superclasses except one.
