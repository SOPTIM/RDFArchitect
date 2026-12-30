---
title: Working Across Schemas
---

# Working Across Schemas

How to work with profiles that build on each other, such as an ENTSO-E Network Code profile on top of CGMES.

- RDFArchitect identifies a class across the schemas of a workspace by its IRI.
- A schema can define a class, or only refer to it while another schema defines it. A class that is only referred to is marked in the diagram ([Diagram conventions](/user-guide/diagrams#diagram-conventions)), and its package is shown as **External**.
- Several schemas can define the same class, each with its own properties. `IdentifiedObject.name`, for example, is defined in several CGMES profiles.
- The functions below work within a workspace, so put profiles that belong together into one workspace.

Every action is in the context menu of the workspace, schema or class. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Show properties from other schemas

- The **Other Schemas** [filter](/user-guide/diagrams#filters) shows, in package and schema diagrams, the properties that other schemas of the workspace define for each class, in one section per schema.
- Its default is **Include properties from other schemas** in [**File > Settings**](/user-guide/editor#settings).

## Edit a class in another schema

- The schema picker above the class in the class editor switches to the class as another schema defines it.
- Schemas that do not define the class are marked **not in schema**. Picking one offers **Create Class in Schema**, see [Extend a class into another schema](#extend-a-class-into-another-schema).
- A class that no schema defines offers **Create class**, which creates it in the current schema, in the package of the open diagram.

## Extend a class into another schema

**Extend Class** in the context menu of a class creates the selected classes in another schema, so they can be edited there. It has two variants, each with the list of target schemas:

- **Without Inheritance**: creates the classes only. A superclass the target schema does not define stays a reference there.
- **With Inheritance**: also creates the superclasses.

The new classes:

- A new class is a stub: same IRI, label, comment, superclass and stereotypes, but abstract and without attributes, associations or enum entries.
- A class goes into the package with the IRI of its source package. The target schema gets that package, with the comment of the source package, if it does not have it; an external package with that IRI becomes a package of the schema. A class without package stays in the default package.
- Classes the target schema already defines are left as they are, including their package.
- Schemas that already define the classes are listed as **already exists** and cannot be chosen, in both variants.
- If the schemas that define the class disagree on label, superclass, package, stereotypes or comment, a dialog asks which schema to copy from. This happens when extending from the merged view or with **Create Class in Schema**.

The Core package:

- With inheritance, all new superclasses go into one package, by default the Core package (IRI ending in `Package_Core`), or into the default package. Superclasses the target schema already defines stay where they are.
- If new superclasses are created, a dialog lists them and asks for the target package: a package with namespace and label, or the default package.
- The label is preset to `Core`, the namespace to the Core package of the target schema, or to the namespace of the superclasses if the schema has none. With several Core packages, the dialog offers each of them.
- The dialog shows the resulting package and whether it exists or is created.
- Closing the dialog creates nothing.
- One extension, with the packages it creates, is one step for undo.

![The dialog for the superclasses of ACLineSegment](/img/screenshots/core-package-dialog.png)

## The merged view

**Merged View** below the schemas in the navigation tree shows all classes of the workspace in one diagram. It appears once the workspace has classes in more than one package.

![The class IdentifiedObject in the merged view, with its properties grouped and colored by the schemas EQ, SSH and TP](/img/screenshots/merged-view.png)

- The arrow in front of **Merged View** lists its classes in the navigation tree.
- Each class is one node, however many schemas define it. Its properties are grouped by schema, and it shows the stereotypes of all schemas.
- Clicking a class opens it in the class editor with the [schema picker](#edit-a-class-in-another-schema).
- The diagram can be [arranged](/user-guide/diagrams#arrange-a-diagram) like any other. Copy, paste and delete are not available here.
- [Workspace diagrams](/user-guide/diagrams#custom-diagrams) show a chosen subset of the merged view.

## Schema colors {#schema-colors}

Every schema gets a color automatically. Colors belong to the workspace and are saved with it.

- **Edit Schema Colors** changes the colors of all schemas of the workspace in one dialog. It is in the **Edit** menu and in the context menu of the workspace.
- **Pick Schema Color** changes the color of a single schema. It is in the context menu of the schema.
- In a [read-only workspace](/user-guide/structuring-schemas#read-only) the entries read **View Schema Colors** and **View Schema Color**, and their dialogs only show the colors.

The color is used for:

- the schema icon in the navigation tree and in schema pickers
- property colors while the **Colored by Schema** [filter](/user-guide/diagrams#filters) is on: in the merged view, in workspace diagrams, and in package and schema diagrams with **Other Schemas** on

The default of **Colored by Schema** is **Use colored properties in merged view** in [**File > Settings**](/user-guide/editor#settings).
