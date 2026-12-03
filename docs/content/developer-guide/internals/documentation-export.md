---
title: Documentation Export
---

# Documentation Export

How the HTML and AsciiDoc documentation of a schema is built. User view: [Exporting](/user-guide/exporting).

## Who does what

| Part | Where |
| --- | --- |
| Dialog, document request, renaming, zip | `frontend/src/routes/DocumentationExportDialog.svelte` |
| Package diagrams as PNG or SVG | `frontend/src/lib/utils/packageImageExport.svelte.js` |
| HTML document | `services/select/ExportHTMLService` (`ExportGraphHTMLUseCase`) |
| AsciiDoc document | `services/select/ExportAsciiDocService` (`ExportGraphAsciiDocUseCase`) |
| Sections and inheritance, shared by both | `services/select/ProfileDocumentationStructure` |

Endpoints:

- `GET api/workspaces/{workspaceName}/schemas/{schemaName}/htmlexport/{fileEnding}`
- `GET api/workspaces/{workspaceName}/schemas/{schemaName}/asciidocexport/{fileEnding}`

`fileEnding` is the image ending in the references (`png` or `svg`, not checked by the backend). `embedDiagrams` (default `false`) shows the package diagram in the document instead of only linking it.

## Images and zip

- `generatePackageImages` renders the diagram of every internal and external package with `PackageSnapshotRenderer` and `html-to-image`. Only SvelteFlow diagrams render; with `rendering.renderer: mermaid` the zip has no images. Empty packages are skipped; a failed package is logged and left out.
- The backend references images as `images/<package uuid>.<ending>` (`images/default.<ending>` for the default package). The frontend renames the others to `<label slug>-<uuid>.<ending>` and replaces the references in the document.
- JSZip writes the document and `images/` into `<schema name>-<format>-export.zip`.

## Document structure

Both services write a list of the known stereotypes (`ProfileDocumentationStructure.STEREOTYPES`), then the sections from `ProfileDocumentationStructure.buildSections`:

1. One section per known stereotype, in that order, for the classes that carry it.
2. **Concrete Classes** (`concrete` stereotype), **Abstract Classes** (every other class except enumerations), **Enumerations**, for the classes not yet placed.

Each class is documented once, in the first matching section. Inherited members only come from super classes in the same schema; the chain stops at the first one it cannot find.

## AsciiDoc specifics

- Output conventions (section levels, anchors, image links): [AsciiDoc output](/user-guide/exporting#asciidoc).
- Characters that would start AsciiDoc formatting are escaped in `ExportAsciiDocService.escape` and `protectLineStart`.

## Change the output

- Content or order of sections: `ProfileDocumentationStructure`. It changes both formats.
- Layout of one format: the service of that format. HTML styles are inline in `ExportHTMLService.style()`.
- Image naming: keep the backend's `images/<uuid>.<ending>` and the frontend's renaming in step.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/select/`: `ExportHTMLServiceTest`, `ExportAsciiDocServiceTest`.
