---
title: Validation
---

# Validation

How to check schemas for errors and for inconsistencies between the schemas of a workspace.

- **Schema validation** checks one schema on its own.
- **Workspace validation** checks whether the schemas of a workspace fit together, for example whether a class has the same superclass everywhere.
- Neither validates instance data, see [SHACL](/user-guide/shacl#validating-instance-data). How the checks work: [Validation internals](/developer-guide/internals/validation).

Both are in the **View** menu and in the context menu of the schema or workspace. Shortcuts: [Keyboard Shortcuts](/user-guide/keyboard-shortcuts).

## Validate a schema

- The dialog asks for the **CGMES Version** (3.0 or 2.4.15).
- Besides a stored schema, it can check a file from your disk (**Uploaded schema**). This is only offered via **View > Validate Schema**.
- Findings include missing labels, classes without a package and incomplete profile headers.
- The same checks run in the export dialog, see [Exporting](/user-guide/exporting#schema-validation).

## Validate a workspace

- Runs right away, without a dialog. The CGMES version is derived from the schemas.
- **Validate Schema in Workspace** in the schema's context menu checks one schema against the other schemas of its workspace and shows only the findings that involve it.
- A workspace is invalid as soon as one error is reported. Warnings and infos do not make it invalid.

## Read the report

![Workspace validation report for CGMES 3.0 Equipment, Topology and SteadyStateHypothesis, with the warnings and infos and one finding expanded to the multiplicity in each schema](/img/screenshots/validation.png)

- Each row is one finding with severity, check, resource, finding and the schemas involved.
- Clicking a row shows the full URI and the value found in each schema, for instance the different superclasses. **Open Class** opens the class in that schema.
- Clicking a column header groups the table by that column. Grouped by schema, a finding appears under every schema it involves.

## The checks

### Inheritance

| Finding | Severity |
| --- | --- |
| Class inherits from different superclasses in different schemas | Error |
| Inheritance cycle across the schemas | Error |
| Class has more than one superclass | Warning |
| Class has a superclass in some schemas but none in others | Info |

The last case is normal in CGMES: SV, for example, uses `ConductingEquipment` without repeating its superclass.

### Data types

| Finding | Severity |
| --- | --- |
| Data type is defined as a different kind of class in another schema | Error |
| Data type has different attributes in different schemas | Error |
| Data type attribute has a different data type, fixed value, default value or multiplicity | Error |
| Data type or data type attribute has different comments | Info |

The first row covers a `CIMDatatype`, `Primitive`, `Compound` or enumeration in one schema that is a concrete class in another.

### Duplicate properties

| Finding | Severity |
| --- | --- |
| Attribute or association belongs to different classes in different schemas | Error |
| Attribute has different data types, or association points to different classes | Error |
| Attribute or association is defined in several schemas | Warning |
| Attribute or association has different multiplicities | Warning |

- A property defined in several schemas is legitimate (`IdentifiedObject.name` exists in several CGMES profiles), so it is only a warning.
- Multiplicities are compared normalised: `M:1` and `M:1..1` count as equal.

### Profiles and versions

| Finding | Severity |
| --- | --- |
| Schemas of the workspace use different CIM versions | Error |
| One schema uses classes of several CIM versions | Error |
| Keyword or version IRI is used by several schemas | Error |

### Associations, enum entries, labels

| Finding | Severity |
| --- | --- |
| Association has different inverse associations in different schemas | Error |
| Enum entry belongs to different enumerations in different schemas | Error |
| Label differs between schemas | Info |

### Namespace prefixes

| Finding | Severity |
| --- | --- |
| Namespace has no prefix, so RDF/XML exports write it with a generated prefix such as `j.0` | Warning |

- Only namespaces of properties count, because RDF/XML writes properties as XML element names. Subjects, objects and datatypes are written as full IRIs.
- Namespaces that the RDF/XML writer declares itself (rdf, rdfs, dc, owl) are not reported.
- Define a prefix in the [namespace dialog](/user-guide/namespaces).

### Technical findings

A resource that cannot be read, or a check that fails unexpectedly, is reported as a warning. The other checks keep running.

## The official CGMES profiles

The ENTSO-E profiles of CGMES 3.0 and 2.4.15 pass without errors. Their warnings (properties defined in several profiles) and infos (superclass omitted in some profiles) are intended.
