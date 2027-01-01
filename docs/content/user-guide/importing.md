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
- Importing a schema or opening a `.rdfa` workspace removes language tags from `rdfs:comment` values and stores those comments as `xsd:string`. Other comment datatypes stay unchanged.
- A schema with an IRI or a blank node as `rdfs:comment` is not imported.
- **Cancel** stops after the current file. The files read up to then are still imported.
- Closing the dialog while the import runs works like **Cancel**.
- If the files declare a prefix differently from the workspace, the dialog asks how to resolve it: [Prefix conflicts](/user-guide/namespaces#prefix-conflicts).
- At the end the dialog lists files that could not be read, and properties that were imported but are not shown in the editor (properties without the CIM attribute stereotype or association data).
- Properties that name their class only through `schema:domainIncludes`: [below](#domain-includes).
- A read-only workspace takes no imports ([Read-only workspaces](/user-guide/structuring-schemas#read-only)).

### Properties with schema:domainIncludes {#domain-includes}

Some vocabularies, such as DatasetMetadata, name the class of a property through `schema:domainIncludes` instead of `rdfs:domain`. The namespaces `https://schema.org/` and `http://schema.org/` are both read.

- The editor shows such a property in the class it names.
- With several classes, the property is shown in only one of them: the first by IRI that the schema defines. The import lists these properties as warnings.
- If the schema defines none of the classes, or the property has neither `cims:dataType` nor `rdfs:range`, the property is kept but not shown. The import lists it as a warning. `schema:rangeIncludes` is kept but not used as a type.
- If a property has both predicates, `rdfs:domain` decides.
- Deleting the class moves the property to the next class it names. It is deleted if there is none. An association moves if **Keep** is selected for it in the [delete dialog](/user-guide/structuring-schemas#delete-classes-and-packages), which is the default.
- Exports contain `schema:domainIncludes` as imported and no added `rdfs:domain`, also after the property was edited. Renaming a class, or choosing another target for the inverse association, changes it there too.

## Import a workspace from Git {#git-import}

Create a new workspace from a saved workspace file or the RDFS and SHACL files in a Git folder. Open the wizard from any of these locations.

- **Workspace from Git** in the **New Workspace** dialog (**+** next to the workspace tabs)
- **File > Import > Workspace from Git...**
- **Create Workspace from Git** in the empty editor

1. **Repository** — Paste the HTTP(S) clone URL, for example `https://github.com/entsoe/CGMES-AP.git`. Use a URL without credentials, query or fragment. For a private repository enter a read-only access token in **Token**. Choose **Next** to list the branches.
2. **Branch** — The repository's default branch is selected when available. Start typing to replace the preselection and filter the list without matching case. Click the field or press the down arrow to open the list. It shows at most 100 branches at a time; keep typing to find the others. Select the branch with its exact spelling. Choose **Next** to download the selected branch without its history.
3. **Folder** — Select a folder or enter its path, for example `CGMES/RDFS`. An empty path selects the repository root. Choose **Next**.
4. **Workspace name** — Check the suggested name or enter your own. Choose **Create Workspace**.

Press **Enter** in a text field to continue or on a focused button to activate it. Use **Back** to return one step or **Edit** to jump to a completed step. A name you entered stays in place when you change folders. Continuing with a different repository URL clears the branch and the folder.

A click outside the dialog does not close it. Use **Cancel**, **X** or **Escape**.

**Finding a folder**

- Type in **Folder** to filter the tree or paste a full path. Outer slashes are optional. Upper and lower case only matter if several folders differ in nothing else. Clear the field or select the repository root to remove the filter.
- Click a folder to select its exact path, including any leading or trailing spaces. A single click keeps it open or closed. Double-click the folder or click its arrow to expand or collapse it.
- While filtering, the tree hides files in folders shown only as parents. Select a parent to include its files in the tree until the next search.
- Grey folders contain no matching files of their own. You can expand them to reach subfolders, but cannot select them for import.
- Each count covers only files directly in that folder. Each ZIP counts once. The preview checks extensions only. The import checks file contents after you choose **Create Workspace**.
- When you change branches, the wizard keeps the selected folder if it still has candidates. Otherwise it selects the only folder with candidates, if there is just one. The workspace name defaults to the last path segment or the repository name for the root.
- When you return to the folder step, the tree is filtered by the selected folder.
- A very large branch (more than 100,000 files and folders) is not listed. Enter the folder path yourself. An empty path selects the repository root. The import then reads the newest commit of the branch.
- The import reads the displayed commit, even if the branch moves. The preview expires after ten minutes or when another branch preview replaces it in the same session. Reload the branch with **Next** in the branch step.

**What gets imported**

- If the folder contains one [workspace file](/user-guide/saving-workspaces#workspace-files) (`.rdfa`), the wizard shows its name. RDFArchitect opens that file with its schemas, diagrams, layouts and custom SHACL. The new workspace links to the selected Git revision.
- For each saved schema, the import checks the RDFS file with the same name before the extension. For example, `Equipment` matches `Equipment.rdf`. Names are case-sensitive. The comparison skips additional schemas, ZIP archives and dataset formats such as TriG and N-Quads.
- Matching graphs need no message. An `rdf:XMLLiteral` comment matches an `xsd:string` comment if their text, including any XML markup, is identical. Differences in whitespace and language tags still count.
- If only the `Package_` prefix differs in package names or labels, the summary shows an information note. Other differences and missing, unreadable, ambiguous or not comparable files produce warnings. The saved schema is kept in every case.
- If the folder contains several workspace files, choose another folder or move each workspace into its own folder in Git.
- If the folder has no workspace file, RDFArchitect imports the [RDFS files and ZIP archives](#rdfs-import) directly in that folder and asks about any [prefix conflicts](/user-guide/namespaces#prefix-conflicts). SHACL files become [constraints files](#shacl-files).

**Access and import**

- Editing or clearing the repository URL keeps the token. Clear or replace it before choosing **Next** if the new repository uses different credentials. Closing the dialog clears the token.
- Tokens work with GitHub and GitLab. Bitbucket Cloud requires a different user name. The browser sends the token to the RDFArchitect server to list branches and fetch the selected branch. RDFArchitect does not persist the token. Decline any browser prompt to save it. With an `http://` URL the token travels unencrypted to the Git host.
- Subfolders are excluded. Closing the dialog, creating an empty workspace or continuing to XMI releases the preview.
- Closing the dialog requests cancellation, even while the import is starting. The dialog stays open until the result is available. Shortcuts cannot open a second dialog during this time.
- When **Checking RDFS files** appears, the workspace is already imported. You can no longer cancel. Review the results and choose **Close** to open the workspace.
- You can rename or delete a workspace imported from a `.rdfa` file once the comparison finishes.
- A saved workspace can be empty. An import of individual files must complete with at least one schema or constraints file.
- All supported files in the selected folder count toward the [Git import size limit](/admin-guide/configuration#git-import), including files skipped during comparison.

**Errors** that prevent workspace creation appear in the dialog.

- the URL is refused (see **Repository**)
- the repository does not exist or cannot be accessed: a private repository without a token, or a token that is invalid or lacks access
- the branch or the folder does not exist
- two folder paths or two importable files in one folder have the same decoded name. Rename one of them in Git and reload the branch
- the folder contains no supported files
- the workspace file is invalid or incompatible. The dialog lists the problems and stops the import, even if the folder contains valid RDFS files
- the Git host cannot be reached, or the server does not allow it
- the server has no space for another preview. Try again later
- the repository is too large, or fetching it takes too long. The limits are set by the server administrator ([Git import](/admin-guide/configuration#git-import)).

Git submodules are not followed. For a repository whose profiles are in submodules, such as `entsoe/application-profiles-library`, enter the URL of the submodule repository instead.

## SHACL files among the imported files {#shacl-files}

The RDFS import and the [Git import](#git-import) of a folder without a workspace file decide by the content of a file, not by its name, what it becomes:

| Content | Becomes |
| --- | --- |
| Classes, properties, packages or anything else with an RDFS or OWL type, except the `owl:Ontology` header | a schema |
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
- **Onto a workspace tab:** switches to that workspace after a moment, so you can drop onto its tree. With unsaved changes in the class editor, it does not switch while you drag; dropping onto the tab asks whether to discard them.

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
- A class with several superclasses keeps all of them on import. The class editor changes one of them at a time ([Class](/user-guide/editing-classes#class)).
