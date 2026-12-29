---
title: SHACL
---

# SHACL

View, import and edit the SHACL constraints of a schema.

SHACL (Shapes Constraint Language) expresses the rules that data exchanged against a profile must meet, for example "every `ACLineSegment` has exactly one `length`". CGMES and ENTSO-E releases ship such rules as SHACL files.

Every action is in the **File** or **View** menu and in the context menu of the schema or class. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Generated and custom SHACL

Each schema has two kinds of SHACL. Every SHACL view switches between them.

- **Generated Constraints** are derived from the schema, for example from multiplicities and data types. They always match the current schema and cannot be edited ([SHACL Generation](/developer-guide/internals/shacl-generation)).
- **Custom Constraints** are shapes you import or write, typically the official SHACL of a release. They can be edited freely and do not change when the schema changes.

## View and edit

- SHACL can be viewed for a whole schema, a class (**Constraints** in the [class editor](/user-guide/editing-classes)) or a single property (the SHACL button in its row).
- The class view also lists the classes that refer to this class, and its superclasses, closest first.
- Compound classes without the stereotype `rdf`, such as `StreetAddress`, have generated constraints like concrete classes: a node shape and the property shapes of their attributes. They check the nested values of the compound class.
- Custom SHACL is edited as Turtle. In the class and property views, only the shapes that concern that class or property are shown.
- In the class view, the PropertyShapes are grouped by property. The groups are sorted by the lowest `sh:order` of their shapes, then by name. Within a group, the shapes are sorted by `sh:order`.

![The generated SHACL of the class ACLineSegment, with its node shape, the property shapes of bch and the classes referring to it](/img/screenshots/shacl.png)

### Turtle editor {#turtle-editor}

- Turtle is highlighted, and so is the SPARQL inside `sh:select`, `sh:ask`, `sh:construct` and `sh:update`.
- The editor has undo and redo, find and replace (Ctrl+F, Ctrl+H), line comments (Ctrl+/), folding and word completion (Ctrl+Space).
- In the class and property views, each shape has its own editor, as tall as its text. Only the dialog scrolls vertically.
- Generated and inherited shapes are read-only.

## Datatypes of attributes {#datatypes}

Generated SHACL, fixed and default values, and migrations type an attribute with a CIM primitive as follows:

- Most primitives map to the XSD datatype of the same name, for example `Float` to `xsd:float`.
- `MonthDay` maps to `xsd:gMonthDay`.
- `URI`, `IRI`, `StringIRI` and `URL` map to `xsd:anyURI`. Generated SHACL accepts an IRI or an `xsd:anyURI` literal as their value.
- `StringFixedLanguage`, `UUID` and `Version` map to `xsd:string`.
- `LangString` maps to `rdf:langString`. Fixed and default values have no language tag, so on these attributes they are typed `xsd:string`.
- Any other primitive, such as one a profile defines itself, maps to `xsd:string`.

Generated SHACL checks attributes of other types as follows:

- Enumeration: the value is one of its entries.
- Compound, such as `StreetAddress`: the value is a blank node of that class, with an `rdf:type`. The attributes inside it are checked like those of any other class, by the node shape of the compound class.
  - A value of a subclass is only accepted if the validated data contains the `rdfs:subClassOf` statement and the value has no attributes that only the subclass defines.
  - An `rdf:XMLLiteral`, such as a value written with `rdf:parseType="Statements"`, is reported. This includes `forwardDifference` and `reverseDifference` in NC Dataset Metadata, whose class `dcatcim:Statements` does not have the stereotype `rdf`.
- Compound with the stereotype `rdf`, such as `Statements` of a difference model header or `rdf:Statement` in NC Dataset Metadata: the value is either an `rdf:XMLLiteral` or a blank node of that class, with an `rdf:type`. The attributes inside the blank node are not checked.
- Any other type, such as a class without one of these stereotypes or from another schema: the type of the value is not checked.

## Import and export

- Importing a file replaces the schema's custom SHACL.
- Any RDF format works, for example RDF/XML, Turtle, N-Triples or JSON-LD. The file extension decides the format.
- Export options: [Exporting](/user-guide/exporting#shacl).

## Validating instance data

RDFArchitect does not validate instance data against SHACL. Export the SHACL and run it against your data with a SHACL engine, for example Apache Jena's `shacl` command, pySHACL or TopBraid.
