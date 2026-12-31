---
title: Editing Classes
---

# Editing Classes

Change a class and its attributes, associations and enum entries.

The class editor is the panel on the right of the diagram. It opens when you click a class in the navigation tree or the diagram and shows one class at a time. Changes are collected in the editor and written to the schema on **Save**.

![The class editor for ACLineSegment of CGMES 3.0 Equipment with its attributes, associations and comment](/img/screenshots/class-editor.png)

## Open editors from the diagram {#opening-editors-from-the-diagram}

Clicking an attribute, association or enum entry in a class of the diagram opens that class in the class editor and highlights the row of the property there. An inherited property (**Inherited Properties** filter) is highlighted on the class it was clicked on, in its list of inherited properties, which opens for it. The highlight fades after a moment.

A single property can also be edited directly from the diagram, without the class editor:

- Double-click an attribute, association or enum entry in a class to open its editor.
- Double-click a multiplicity or role name on an edge to open that association with the cursor in the clicked field.
- Double-click an association edge to open the association, or an inheritance edge to open the subclass with **Derived from** focused.
- An inherited property (**Inherited Properties** filter) opens on the superclass that defines it, and edits are saved there.
- **Alt+Click** on a property opens its class without highlighting the row. While **Ctrl**, **Shift** or **Alt** is held, clicks always go to the class.

If the class editor shows the same class, both editors work on the same unsaved state.

## Class

- **Label** and **Namespace** form the IRI of the class. The combination must be unique.
- **Package** empty means the default package.
- **Derived from** is the superclass. If a class has several, the field shows the first one by IRI and **Also derived from** lists the others.
  - Changing or clearing the field replaces or removes only the superclass it shows. Saving keeps the others.
  - After clearing the field and saving, it shows the next superclass.
- **Abstract** marks the class as abstract. Use it instead of a stereotype.
- **Stereotypes** suggests the stereotypes used in the schema and those the administrator configured ([Configuration](/admin-guide/configuration)).
- A class with the `enumeration` stereotype has enum entries instead of attributes and associations.
- The lists of **Derived from**, association targets and attribute types show prefixed names, such as `cim:ACLineSegment`. A label that differs from the IRI follows in parentheses, such as `ex:DemoZone (Bereich)`. A prefixed name, an IRI or a unique label can also be typed.
  - In **Derived from**, selecting `Bereich` saves `ex:DemoZone`. Typing the full IRI of `ex:Bereich` saves that IRI even if the schema does not declare it.
- Of labels in several languages, the editor shows the English one. Without an English label it shows one without a language, otherwise the first in alphabetical order.
- With the **Inherited Properties** filter on, each list starts with a collapsed row of inherited properties, grouped by the class they come from.

## Attributes and associations

- An attribute's **Type** is a CIM primitive, CIM data type, enumeration or XSD type.
- Every attribute has the `attribute` stereotype; others can be added.
- The association editor edits both ends. **Use association?** and **Use inverse association?** decide which ends are used.

## Removing entries

- Removing a saved attribute, association, enum entry or stereotype strikes it through until **Save**. Its restore button puts it back.
- Entries added since the last save disappear right away.

## Constraints and comments

- **Constraints** at the top of the editor, and the SHACL button in each property row, show the generated SHACL shapes of the class or property and the shapes that the workspace's constraints files hold for it, read-only ([SHACL](/user-guide/shacl#class-and-property)).
- The **Comment** field is AsciiDoc. **Preview** renders it.

## Validation and saving

Fields are checked while you type. **Save** stays disabled until all problems are fixed, for example:

- an empty label, or a label that is not unique
- a namespace that is not a valid IRI
- a lower bound greater than the upper bound, or a bound that is not a whole number of 0 or more
- a missing type or target

A save is refused with a message, and the edits stay in the editor, if:

- a new name is already taken by something the editor does not show
- the class was deleted in the meantime, for example in another browser tab
- an association was deleted together with its target class in the meantime

Each save is one undoable step in the [history](/user-guide/history). Opening another class with unsaved changes asks whether to save or discard them; leaving for another page, such as the changelog or the [constraints page](/user-guide/shacl#page), asks whether to discard them. Deleting a class: [Delete dialog](/user-guide/structuring-schemas#delete-classes-and-packages).
