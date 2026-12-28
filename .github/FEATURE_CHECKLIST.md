# Feature Checklist

Reference document for manual testing. Verify the areas relevant to your change before marking a PR as tested.

## General Behavior

- Components reload automatically when data changes
- Editing features are disabled in readonly datasets
- Dialogs pre-select current dataset/graph
- Required fields are validated in dialogs
- Discarding unsaved changes opens a confirm dialog
- Leaving the editor for another page with unsaved changes opens the same dialog, once

## Global MenuBar

- Navigate to home page
- File menu: Import / Export Schema, Import Constraints File (SHACL), Export Generated Constraints (SHACL), Settings, Share Snapshot, Delete Dataset/Schema
- Edit menu: New Class/Package, Copy class, Paste (4 variants), Edit/View Profile header & Package, Undo/Redo (Ctrl+Z / Ctrl+Y), Enable/Disable editing, Manage namespaces, Delete Profile header/Package
- View menu: Changelog, Compare Schemas, Schema Migration, Constraints Files
- Help menu: Help link, Submit Feedback link, About

## Welcome Page

- Navigation to Editor
- Tips displayed
- Security and data information displayed
- Copyright and version information displayed

## Editor – MenuBar

- Search with all filters (All Datasets, Current Dataset, Current Graph, Current Package)
- Search finds classes, attributes, associations, packages
- "Enable Editing" button appears for readonly datasets

## Editor – Navigation

- Hierarchical display (Datasets → Schemas → Packages)
- Selection highlighting
- Selecting a class does not change dataset/schema/package selection
- Class selection stays highlighted when switching dataset/schema/package
- Datasets and schemas are collapsible
- Single click selects; double click or chevron toggles expand/collapse
- State persists on reload (non-browser)
- Context menus act on the correct node (dataset/schema/package/class)
- Hover labels show prefixes when configured
- Dataset context menu: Add schema, Import schema, New Dataset Diagram, Share Snapshot, Enable/Disable editing, Manage namespaces, Delete dataset
- Schema context menu: New package, New Profile Diagram, Undo/Redo, Create/Edit/Delete profile header, Changelog, Compare, Migrate schema, Constraints (SHACL): Import File into Workspace, Export Generated, View Generated, Export schema, Delete schema
- Package context menu: Create class, Add to Profile/Dataset Diagram, Paste class, View/Edit package, Copy URL, Delete package
- Class context menu: Show in diagram, Copy class, Constraints, Add to Profile/Dataset Diagram, Delete class
- Multi-select classes: Ctrl/Cmd+click toggles a class, Shift+click selects a range
- Diagram context menu: Edit diagram, Delete diagram

## Editor – Package View

- Class diagram renders correctly
- Moving classes, edge points and labels persists after reload
- Loading animation shown while loading
- Info cards shown when no package or no classes available
- Drag and zoom
- Reset View, Filter View, Reset Layout buttons; Reset Layout replaces class positions, edge points and label positions
- Click on class opens class editor
- Class context menu: Move to Front/Up/Down/Bottom; Layer slider
- Multi-select: Ctrl/Cmd+click toggles a class, Shift+click adds a class, Ctrl/Cmd+drag toggles a selection box, Shift+drag adds, plain drag on the pane replaces the selection
- Right-drag pans the diagram, right-click opens the context menu without selecting the class
- Pane context menu: Add class, Paste class

## Editor – Edges

- Click selects only that edge; selected edge drawn above the classes
- Edge points only on a single selected edge; bend points blue, docking points green; box selection in large diagrams does not lag
- Drag inactive bend point (faint blue, segment middle) creates a bend point; bend points draggable
- Drag inactive docking point (faint green, class border) pins the edge end; docking point slides along the border
- Ctrl+Q: one bend point per key press; Ctrl+Shift+Q: deletes the edge point under the cursor, held it works as a brush
- Point context menu: Delete edge point; deleted docking point docks on its own again
- Edge context menu: Add bend point here; Remove all edge points; Remove bend points (docking points stay); Remove docking points; Edit/View Association or Inheritance; remove entries disabled when nothing to remove
- Double-click on edge: association editor, or class editor of the sub class with Derived from focused
- Self-association: drawn as a loop above the class (two docking points, two bend points), new or unlaid-out loops get it right away and keep it after reload; points editable; last bend point and last docking point not deletable (context menu, Ctrl+Shift+Q, brush); loops without a docking point or bend point get the default shape; context menu offers Reset to default shape instead of the remove entries; Reset Layout uses the routing of the layout
- Docking points follow moved and resized classes; bend points move along when both classes are dragged
- Collinear bend points removed on save
- Dragging a point near the border pans the view
- Edges hidden by a filter keep their edge points; straight after Reset Layout
- Settings: Smoothed edges; Corner rounding (%) slider; segments stay straight, only corners rounded
- Readonly: no inactive edge points; edge point entries disabled; nothing saved

## Editor – Paste

- Paste submenu: Paste, Paste without Attributes/Enum Entries, Paste without Associations, Paste Bare
- The dialog opens only when the paste would point at classes the target schema does not contain
- Missing data types, association targets and super classes are listed by name, preselected and selectable individually
- Only the reference groups the chosen paste variant copies are listed, e.g. Paste without Associations leaves out the association targets and Paste Bare opens no dialog at all
- Group checkbox selects and clears its whole list, partial selections show as indeterminate
- A selected data type also brings the classes it needs itself, without them being listed
- Pasting a class together with a class it points at: when that one is renamed, the pasted class points at the renamed one
- Copying several classes, deleting one of them, then pasting: nothing is pasted and a "Paste failed" toast appears

## Editor – Class Editor

- Display and edit: Label, Namespace, Package, Derived from, Abstract, Stereotypes, Attributes, Associations, Comment
- "Derived from" shows and keeps a super class the schema does not contain (e.g. after pasting without it)
- Delete, Save, Discard, Close
- Attribute Editor
- Association Editor
- Attribute/association Constraints View and Class Constraints View: read-only, tabs Constraints Files and Generated Constraints, links to file and line

## Editor – Delete Dialog

- Package, Classes, Attributes and Associations listed correctly
- Deleting a multi-selection lists all selected classes with their dependencies
- Delete, Keep, Move to default actions
- Set all

## Editor – Custom Diagram View

- Class diagram renders correctly
- Moving classes, edge points and labels persists after reload
- Loading animation shown while loading
- Info cards shown when no diagram or no classes available
- Drag and zoom
- Reset View, Filter View, Reset Layout buttons
- Click on class opens class editor
- Multi-select: works the same as in the package view
- Class context menu: Delete class, Remove from diagram, Move between layers; Layer slider
- Pane context menu: Add class

## Prefixes Page

- View, add, remove and edit namespaces

## Constraints Page

- File list with filter; New, Import (Turtle, RDF/XML, N-Triples), Rename, Download, Delete
- Edit, Save (Ctrl+S), Discard; parse error with Go to line
- Importing a file with a name that is taken asks before replacing
- Unsaved changes ask before opening another file, leaving the page or switching the workspace
- Saving a file changed elsewhere offers Reload or Overwrite
- Undo, redo and restore cover the files
- Read-only workspace: files can be viewed, not changed

## Changelog Page

- Select graph and display write operations
- Operations in reverse chronological order
- Detailed view of changed triples
- Restore graph to a version

## Compare Page

- Compare two graphs

## Migrate Schema Page

- Schema migration
