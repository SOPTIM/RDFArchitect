---
title: Diagrams
---

# Diagrams

How to use package diagrams and your own diagrams, and how to arrange them.

The diagram shows classes with their properties, associations and inheritance. Every package has a diagram, and you can put together your own. The [merged view](/user-guide/working-across-schemas#the-merged-view) shows all classes of a workspace in one diagram. Every action is in the context menu of the element or in the toolbar above the diagram. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Package diagrams {#package-diagrams}

- Selecting a package in the navigation tree shows its diagram.
- With the **External Relations** filter on, it also shows, in grey, classes of other packages that its classes are associated with or inherit from.
- The **default** package diagram shows the classes that belong to no package.

## Custom diagrams {#custom-diagrams}

A custom diagram shows classes you choose. It holds references, not copies: a change to a class shows in every diagram, and a deleted class disappears from all of them.

- **Schema diagrams** contain classes of one schema. They are listed under **Schema Diagrams** below the schema's packages.
- **Workspace diagrams** contain classes of any schema of the workspace. They are listed under **Workspace Diagrams** at the bottom of the tree. Like the merged view, they draw a class defined in several schemas as one node.
- Classes are added from the context menu of a class, a package or the diagram background. Entering a new diagram name there creates the diagram.
- Removing a class from a custom diagram, or deleting the diagram, does not delete the class.

## Arrange a diagram

- A diagram that has never been arranged is laid out automatically when it is first opened.
- Classes without a position in an arranged diagram, e.g. added to a custom diagram or pasted into a package, are placed next to the classes they are connected with when the diagram is loaded. Their edges are routed around the other classes. Everything else keeps its position.
- New edges between arranged classes, e.g. a new association or an association whose target changed, are routed the same way. An edge you made straight stays straight, and the edges of an imported layout stay as they were imported.
- The placement is saved with the latest change in the history, usually the one that brought the classes or edges into the diagram, so undoing that change also undoes the placement.
- **Reset Layout** replaces all class positions, edge courses and label positions with a new automatic layout.
- Dragging a class moves it. Selected classes move together.
- The **Move** submenu of a class decides which of overlapping classes lies on top.
- **Layout Class** in the context menu of a class places it anew next to the classes it is connected with and routes its edges. With several classes selected, it lays out all of them.
- **Alt+Q** does the same for the class under the cursor, or routes the edge under the cursor anew.
- Every such layout is one step in the history.

## Shape edges

![A selected association edge with a blue bend point, a green docking point and faint circles for adding more points](/img/screenshots/edge-points.png)

The course of an edge is set by its edge points:

- **Bend points** (blue) are the corners of the edge.
- **Docking points** (green) pin an end of the edge to a place on the class border. An end without one docks where the line towards the class crosses the border.

Shaping an edge:

- Click an edge to select it. A selected edge is drawn above the classes and shows its edge points.
- Drag the faint circle in the middle of a segment to create a bend point there, or the faint circle at an end to pin that end with a docking point.
- Drag an edge point to move it. A docking point keeps its place on the class when the class moves or changes size.
- **Ctrl+Q** adds a bend point to the edge closest to the cursor.
- **Ctrl+Shift+Q** deletes the edge point under the cursor. Held down, it deletes every point the cursor passes over.
- **Reroute edge** in the context menu of an edge, or **Alt+Q** over the edge, routes it anew around the classes. Its labels go back to their default places. For a loop of a class to itself, the entry is **Reset to default shape** and gives the loop its default shape again.
- **Reroute All Edges** in the context menu of a class routes all edges of the class, or of all selected classes, anew.
- With **Reroute edges of moved classes** in [**File > Settings**](/user-guide/editor#settings), the edges of the classes you move are routed anew when you drop them, together with the move in one step of the history. Edges between classes moved together and loops keep their course. If routing takes longer than 1.5 seconds, e.g. in very large diagrams, the edges keep their course and a message says so.
- A bend point on a straight line between its neighbours is removed when the edge is saved.

Other edge details:

- An association from a class to itself is drawn as a loop above the class. It keeps at least one bend point and one docking point.
- Multiplicities and role names can be dragged to another place near their end of the edge. Double-clicking one opens the association ([Editing Classes](/user-guide/editing-classes#opening-editors-from-the-diagram)).
- **Smoothed edges** in [**File > Settings**](/user-guide/editor#settings) rounds off the corners at bend points.

## Show and hide parts with filters {#filters}

**Filters** in the toolbar switches parts of the diagram on and off. The defaults are set in [**File > Settings**](/user-guide/editor#settings) under **Visualization**.

| Filter | Shows | Offered in |
| --- | --- | --- |
| **Other Schemas** | properties other schemas define for the class, see [Working Across Schemas](/user-guide/working-across-schemas#show-properties-from-other-schemas) | package and schema diagrams |
| **Colored by Schema** | properties in the color of their schema | all diagrams |
| **Inherited Properties** | inherited properties inside the class, below the name of the class they come from | all diagrams |
| **Attributes** | attributes | package and schema diagrams |
| **Associations** | association edges | package and schema diagrams |
| **Association Labels** | multiplicities and role names on edges | all diagrams |
| **Associations in Class** | associations listed inside the class, like attributes | package and schema diagrams |
| **Enum Entries** | enum entries | package and schema diagrams |
| **Inheritance** | inheritance edges | package and schema diagrams |
| **External Relations** | classes of other packages that the package's classes are related to | package diagrams |

A hidden edge keeps its course. After **Reset Layout**, hidden edges are drawn straight.

## When the layout is saved

- Every layout change is saved right away and is one step in the [history](/user-guide/history). The automatic layout on first open is not a step.
- **Reroute edge**, **Reroute All Edges**, **Layout Class** and **Reset Layout** show a short message when they are done and appear in the history under their name, e.g. "Rerouted all edges of class "Terminal" in package "Core"". If the new layout cannot be saved, an error is shown instead. Moving classes, edge points and labels shows no message.
- The layout is part of the workspace file. Format: [Diagram Layout](/developer-guide/mappings/diagram-layout).
- In a [read-only workspace](/user-guide/structuring-schemas#read-only) diagrams cannot be rearranged.

## Diagram conventions {#diagram-conventions}

- **Header:** stereotypes in `«...»` above the class name. A class that is not concrete shows `«abstract»`, an enumeration `«enumeration»`, data types `«CIMDatatype»` or `«Primitive»`. The class's package appears as `Package ::` above its name.
- **Properties:** `label: Type [multiplicity]`. Enumerations list their enum entries.
- **Inheritance:** a line with a hollow triangle at the superclass.
- **Associations:** a line with multiplicity and role name at each end.
- **Classes of other packages:** grey background.
- **Classes not defined in this schema:** dashed border, grey, with the note **not defined in this schema**.
