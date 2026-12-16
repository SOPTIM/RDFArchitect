---
title: Frontend
---

# Frontend

How the frontend code is structured and which patterns new code follows. Paths are relative to `frontend/src/`.

## Stack

- SvelteKit with Svelte 5 runes, built as a static site (`@sveltejs/adapter-static`), with Vite.
- Tailwind CSS, with the theme in `app.css`.
- bits-ui for headless dialogs, menus and dropdowns, wrapped in `lib/components/bitsui/`.
- SvelteFlow (`@xyflow/svelte`) for diagrams, elkjs for the automatic layout.
- Mermaid for the alternative renderer (`rendering.renderer` in the backend). It is deprecated and marked for removal; new diagram features go into SvelteFlow only.
- Monaco Editor with TextMate grammars (`vscode-textmate`, `vscode-oniguruma`) for the Turtle editors ([Turtle editor](#turtle-editor)), Asciidoctor.js for class comments.
- `@hey-api/openapi-ts` for the generated API client.
- Vitest with jsdom for tests.

## Routes

| Route | Page |
| --- | --- |
| `/` | home page |
| `/mainpage` | editor: navigation tree, diagram, class editor |
| `/changelog` | change history |
| `/compare` | schema comparison results |
| `/migrate` | migration wizard |
| `/shacl` | constraints files of the selected workspace, with the Turtle editor |
| `/validate` | validation results |

Most dialogs live as components next to the routes (`routes/*.svelte`), not as routes of their own. `routes/shacl/` holds the constraints page and the SHACL dialogs.

URL parameters:

- `/mainpage?workspace=...&schema=...&package=...&class=...`: deep link, resolved in `lib/utils/deep-link.js`. For users: [Sharing](/user-guide/sharing).
- `?snapshot=<token>`: loads a snapshot (`routes/+layout.svelte`).
- `/mainpage?open=<ids>`: desktop app only, opens workspace files the operating system handed over.
- `/shacl?file=<id>&line=<n>`: opens a constraints file of the selected workspace at a line; `line` is optional. Links of the class and property views use it (`constraintsFileHref` in `routes/shacl/constraintsFiles.js`). The page drops both parameters from the address once it acted on them.

## Import trees

`lib/components/TreeSelect.svelte` renders expandable nodes and their items. The `row` and `contents` snippets define the controls for each import. The Git folder picker filters paths and selects one folder. The XMI package picker manages checkboxes for packages and diagrams. Bind `expanded` to keep open nodes when returning to a step.

## Reactive models

Every editable domain object has a reactive wrapper in `lib/models/reactive/models/` (e.g. `reactive-class.svelte.js`). A wrapper holds the original DTO and a working copy, and derives `isModified`, `isValid` and the violations per field, which drive the inline validation in dialogs.

The mapping between DTOs and wrappers lives in `lib/models/reactive/mapper/`. A new backend field that the frontend edits needs changes to the backend DTO, the frontend type in `lib/models/dto/`, the wrapper, both mappers and the UI component.

## Validity rules

`lib/models/reactive/validity-rules/validityFunctions.js` holds the shared validation functions. Reuse a function from there before adding a new one, and add new ones there.

## Backend communication

- New backend calls go through the generated client (`lib/api/generated`) or a store in `lib/stores/`, not through hand-written `fetch` calls.
- Existing exceptions: file downloads (`lib/GraphExport.svelte`, `routes/DocumentationExportDialog.svelte`) and the connection monitor (`lib/api/backendConnectionMonitor.svelte.js`).
- `lib/api/hey-api.ts` configures the client.
- Client functions and mutating store methods return `{ data, error }`. Store getters return the object, or `null` on an error.
- Generating the client: [The generated API client](/developer-guide/setup#api-client).

## Shared state

`lib/sharedState.svelte.js` holds cross-component state. Read global selections from there instead of passing them down as props:

- `editorState`: the selected workspace, schema (`selectedGraph`), diagram, class and more
- `forceReloadTrigger`: makes every component reload, used after destructive actions
- `compareState`, `migrationState`: wizard state across pages

## Keyboard shortcuts

`lib/eventhandling/shortcutStore.svelte.js` holds the global shortcuts. `+layout.svelte` passes every keydown to it.

- Register a shortcut with `shortcutStore.register(id, keys, handler, options)`. The options are described in its JSDoc.
- Of several shortcuts for the same keys, the one registered last and active wins.
- `lib/eventhandling/keyboardTargets.js` tells the global handler which elements handle their own keys, such as the [Turtle editor](#turtle-editor).

## Desktop app

- `lib/desktop/` holds the code that only runs in the desktop app, behind `{#if PUBLIC_DESKTOP}`.
- Unlike the stores, `desktopApi.js` throws when a request fails.
- A component that holds edits it has not sent to the backend yet reports them with `registerUnappliedEdits(check, save)`, so that closing the window asks first. With `save`, saving a workspace to a file sends the edits first and stops if that fails (the constraints page); `save` resolves to `null` once nothing is left unsent, or to the file's name and the error to show, `null` where the component shows the reason itself. Without `save`, the file holds what the backend has (the class editor).
- Details: [Desktop App](/developer-guide/architecture/desktop-app).

## Diagram interaction

The SvelteFlow diagram lives in `lib/rendering/svelteflow/`.

- Node and edge components get no props from the diagram. State they share with it lives in small modules in `interaction/`.
- A property opened from the diagram is shown by `routes/mainpage/classEditor/PropertyEditorHost.svelte`. Its editors share the `classEditor` context (`class-editor-context.js`) with the class editor, so both edit one unsaved state.
- Edges are polylines (`components/edge/PolylineEdge.svelte`). Editing edge points: `interaction/edgePoints.svelte.js`; saving them: `interaction/edgeLayoutPersistence.js`.
- The full layout (`layout/elkLayout.js`, ELK Layered in a web worker) runs only when every class of the diagram needs a layout, which the rendering data tell with `needsLayout`, or on **Reset Layout** in the filter bar. The worker starts when a diagram opens.
- From 500 classes and edges together, the full layout uses the Brandes-Koepf node placement instead of network simplex, which takes too long for such diagrams and overflows the stack of the worker for the largest ones.

## Diagram layout

The partial layout places single classes and routes single edges and leaves everything else where it is. It lives in `lib/rendering/svelteflow/layout/`; settings that several modules share or that are tuned together are kept in `layoutConfig.js`.

- `partialLayout.js` places the given classes and routes their edges and further given edges.
  - New classes are placed in groups of classes connected among each other. ELK lays out only the new classes and their neighborhood, at most two edges away.
  - `freeSpotSearch.js` moves each group to a free spot near that position, scored by distance, edge length, crossings and edges running under the group.
  - A new class without an edge to a placed class goes next to a class connected to it by an attribute type, or else right of the diagram.
  - The result depends only on the diagram, not on the order of its nodes and edges.
- `edgeRouter.js` routes edges around the classes: the cheapest path over the corners of the classes near the straight line between its two classes; bends and crossings cost extra. Parallel edges between the same two classes run side by side, 20 px apart, if there is room beside them. It runs in a web worker of its own (`edgeRouter.worker.js`).
- `layoutGeometry.js` holds the rectangle and segment geometry and the grid indexes.
- When a diagram is loaded, `svelteFlowWrapper.svelte` lays out every class and edge marked with `needsLayout` in one run and saves the result as an automatic layout, part of the latest step in the history. If no class has a layout yet, the full layout runs instead. `applyPartialLayout` runs the partial layout on request, from the context menus of classes and edges and with Alt+Q at the cursor, as a step of its own. With the setting "Reroute edges of moved classes", `svelteFlowWrapper.svelte` routes the edges of moved classes when they are dropped and saves them with the move; routing that takes longer than `moveTimeoutMs` (`layoutConfig.js`) is given up. While a redo is possible, the result is only shown and not saved, because saving it would drop the redo. If routing fails or times out, the placed classes are kept and their edges drawn straight.
- `lib/components/LoadingOverlay.svelte` covers the diagram while it is opened or laid out anew. While a diagram that is already shown lays out new elements, it only blocks input, also of the filter bar: the new classes and edges stay hidden until they are laid out, and only work that takes longer than 400 ms dims the diagram and shows the spinner, then for at least 500 ms. While any layout runs, undo, redo and the edge point hotkeys are ignored.

How the layout is stored: [Diagram Layout](/developer-guide/mappings/diagram-layout#implementation).

## Turtle editor

`lib/monaco/` holds the Turtle editor:

- `TurtleEditor.svelte` is a Monaco editor bound to `value`. It fills its parent, or, with `autoGrow`, is as tall as its text and leaves vertical scrolling to the page. A new `documentKey` opens `value` as another document, with an undo history of its own.
- `monaco.js` loads Monaco once, on first use, with the Turtle language, the editor contributions and the theme. Monaco cannot run during server-side rendering.
- `textmate.js` and `syntaxes/` highlight Turtle, and the SPARQL inside `sh:select`, `sh:ask`, `sh:construct` and `sh:update`.
- `theme.js` holds the editor colours, copied from the palette in `src/app.css`.
- Monaco does not load in jsdom. Tests mock `$lib/monaco/monaco.js` with the fake in `tests/monaco/fakeMonaco.js`.

## Svelte script ordering

Script blocks follow a fixed order ([`frontend/docs/script-structure.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/frontend/docs/script-structure.md)), enforced by a custom ESLint rule: [Code Style](/developer-guide/workflow/code-style#eslint).
