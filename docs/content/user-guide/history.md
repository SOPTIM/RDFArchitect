---
title: History
---

# History

Undo changes, review what changed in a workspace, and go back to an earlier version.

Every change to a workspace is recorded in one history for the whole workspace, across all of its schemas. Undo, redo and the changelog are in the **Edit** and **View** menus and in the context menu of a workspace. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## What the history records {#what-is-recorded}

| Area | Recorded |
| --- | --- |
| Schema content | classes, attributes, associations, enum entries, packages, profile header |
| Schemas | importing, deleting, renaming |
| Workspace | namespaces, [schema colors](/user-guide/working-across-schemas#schema-colors) |
| Constraints | constraints files: creating, changing, renaming, deleting |
| Diagrams | custom diagrams, diagram layout (not the layout a diagram gets when it is opened for the first time) |

## Undo and redo {#undo-redo}

- Undo works on the whole workspace, so a step can take back a change in a schema you are not looking at. RDFArchitect says what it undid and in which schema.
- A change that spans two schemas, such as copying a class from one into another, is one step.
- If a step would remove a whole schema or diagram, RDFArchitect asks first.

## Review changes in the changelog {#changelog}

- **View > Changelog** opens it for the current schema, and on the [constraints page](/user-guide/shacl#page) for the whole workspace. **Workspace Changelog** in the context menu of a workspace opens it for the whole workspace. The tree on the left switches between the workspace and its schemas.
- Each change expands to its added and deleted triples, labelled with their schema.
- A change to a [constraints file](/user-guide/shacl) is listed under the workspace, for example "Changed EQ.ttl" or "Renamed a.ttl to b.ttl". It names each file it touched and what happened to it. **Show changes** opens the [line diff](#line-diff).
- **Show** filters by kind of change, e.g. schema content, SHACL, layout or namespaces.
- The change the workspace stands on is marked **Current version**.

![Changelog of a workspace with CGMES 3.0 Equipment, with the changed comment of the class Substation expanded to its added and deleted triples](/img/screenshots/changelog.png)

### Line diff of a constraints file {#line-diff}

**Show changes** shows the text of the file before (left) and after (right) the change. It is read-only and also available for undone changes and in read-only workspaces.

- The numbers of added and removed lines are shown above the texts. A created file counts all lines as added, a deleted file all lines as removed.
- Unchanged parts are collapsed. The button to the left of **hidden lines** shows them.
- The arrows go to the previous and next change. **Inline** shows both texts in one column, for changes that removed up to 2,000 lines.
- A file that was only renamed has no line diff.
- If no line changed, the dialog says that only line endings, the byte order mark or the final line break differ.
- The comparison stops after 10 seconds, for example when a large file was replaced by an unrelated one. The dialog then says that the result is incomplete: lines shown as changed may be the same in both texts.
- If a change is no longer in the history, for example because a new change replaced an undone one in another browser tab, the dialog says so. Reload the changelog.

![Line diff of a constraints file, with one changed line](/img/screenshots/constraints-line-diff.png)

## Restore an earlier version {#restore}

**Restore** on a change lists what will be taken back and asks for confirmation.

- **Whole workspace:** steps back through the history in all schemas. The changes taken back can be redone afterwards (**Advance**).
- **Single schema** (a schema selected in the tree, **Restore only this schema** ticked by default):
  - Puts back the schema's content and diagrams as they were at that version. Other schemas and the constraints files stay as they are.
  - Is recorded as a new change. It can be undone, but changes undone before it can no longer be redone.
  - Only possible for versions after the schema was created, not e.g. for the state before its import.
- If the workspace changes while the dialog is open, for example in another browser tab, the restore is refused and the changelog reloads.

## Keep a restore point

Before a large deletion or migration, keep a copy that does not depend on the history:

- **Desktop app:** save the workspace file (**File > Save Workspace**).
- **Server:** export the workspace file (**File > Export > Workspace (.rdfa)**).

## Limitations

- The history keeps up to 256 changes per workspace and merges older ones into the starting state. Administrators can change the limit (`graph.maxVersions`, see [Configuration](/admin-guide/configuration#backend-settings)).
- Workspace files and snapshots do not contain the history. A workspace opened from a file or snapshot starts with an empty history.
- In a read-only workspace, undo, redo and restore are disabled ([Read-only workspaces](/user-guide/structuring-schemas#read-only)).
