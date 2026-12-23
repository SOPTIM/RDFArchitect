---
title: Comparing Schemas
---

# Comparing Schemas

Compare two versions of a schema and see what changed.

A comparison takes a "before" and an "after" schema and lists every difference, grouped by package and class. It is in the **View** menu ([Keyboard Shortcuts](/user-guide/keyboard-shortcuts)) and is usually the first step of a [migration](/user-guide/migration).

## Compare two schemas

- Either side can be a schema in a workspace or an uploaded file, chosen with **Comparison type**.
- **Swap** exchanges the two sides.

## Read the result

![Comparison of Equipment CGMES 2.4.15 with CGMES 3.0, with the changed packages on the left and the card of the deleted class ControlArea on the right](/img/screenshots/compare.png)

- The left pane lists the packages with changes, the right pane the package changes and one card per changed class, with its attributes, associations and enum entries.
- Each change shows the old and new value with an inline diff. Added items are green, removed ones red.
- Comparison and migration ignore leading and trailing whitespace in comments. An `rdf:XMLLiteral` comment matches an `xsd:string` comment if their text, including any XML markup, is identical. Changes to the markup or other datatypes still count as differences.
- Files uploaded directly for comparison keep their comment language tags. [Importing a schema](/user-guide/importing#rdfs-import) removes these tags, so comparing a workspace schema with its source file can show a language difference.

**Start Migration** opens the [migration wizard](/user-guide/migration) with both sides filled in.
