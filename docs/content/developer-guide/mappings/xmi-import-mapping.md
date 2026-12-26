---
title: XMI Import Mapping
---

# XMI Import Mapping

How the importer maps an Enterprise Architect XMI export onto schemas, and where the limits are. Using the import: [Importing](/user-guide/importing#xmi-import).

The rules are derived from two UML models and the RDFS released for them, published at [ENTSO-E: CIM for grid models exchange](https://www.entsoe.eu/data/cim/cim-for-grid-models-exchange/#_ENTSO_E_CGMES_Extension_and_Profile):

- **CGMES 2.4.15**
- **CGMES 3.0**, including the Network Code profiles

Each is available as a profiles-only and as a full-model export. Where the two differ, the page says so.

## Scope

| Capability | Status |
| --- | --- |
| Classes, attributes, associations, enumerations, packages, documentation | supported |
| Multiplicities, default and fixed values, stereotypes | supported |
| `cims:AssociationUsed`, `cims:inverseRoleName` | supported, derived |
| `cims:stereotype ofAggregate` | imported; lost on the first edit of the association |
| Package nesting (`cims:belongsToCategory` between packages) | imported; lost when the package is edited, see [Package, class, enumeration](#package-class-enumeration) |
| Profile namespace and prefix table | supported where the export carries one |
| Profile header | supported in both conventions |
| Class diagrams with class positions | supported; label positions are not imported |
| Partial exports | imported with warnings, see [Warnings and refusals](#warnings-and-refusals) |
| OCL constraints, SHACL generated from them | not supported |
| EA styling, notes, ArchiMate, instance specifications | not supported |
| Node sizes, edge routing | not supported |

## How an export is structured

Three parts, joined over `xmi:id` / `xmi:idref`:

| Part | Holds |
| --- | --- |
| `<uml:Model>` | packages, classes, enumerations, associations, generalizations, attributes with type references and bounds, OCL constraints; also the UMLDI diagrams (`xmi:type="umldi:Diagram"`, `dc:bounds`, `dc:waypoint`) |
| `<xmi:Extension extender="Enterprise Architect">` | `<elements>`, `<connectors>`, `<diagrams>`: documentation, stereotypes, tagged values, role names, multiplicities, navigability, EA's own diagram list |
| stereotype applications, direct children of `<xmi:XMI>` | one element per application in EA's vendor namespaces (`<thecustomprofile:CIMDatatype base_Class="EAID_..."/>`); the only carrier of an element's full stereotype set, see [Stereotypes](#stereotypes) |

- Neither of the first two parts is sufficient alone.
- An `<uml:Association>` references both ends via `<memberEnd>`, but owns a varying number of them as `<ownedEnd>`. The importer reads the ends from the `<connector>`.
- Diagrams need both parts, see [Diagrams](#diagrams).
- The encoding is **windows-1252**.
- There are two `xmi:` namespaces: `omg.org/spec/XMI/20131001` for the model and `omg.org/spec/XMI/20161101` for the embedded UML profile section. The reader accepts both. The elements under the second one are all inside `<uml:Profile>` blocks, which [do not map](#what-does-not-map).

## Identifying a profile

A `uml:Package` is not flagged as a profile by a stereotype or a tagged value. **A package is a profile exactly when it directly contains a metadata class.** A metadata class has at least one attribute that:

- has a name that *begins with* `versionIRI`, `baseURI`, `entsoeURI`, `europeanProfileURI`, `uri` or `namespaceURI`, and
- has an absolute IRI as `defaultValue`.

Details:

- Prefix matching is required: `EquipmentVersion` names its attributes `baseURIcore`, `baseURIoperation`, `baseURIshortCircuit`.
- `isStatic` and `isReadOnly` are not checked, because not every metadata class carries them.
- The rule selects exactly the released profiles of both models.
- It excludes `DomainProfile`: `DomainVersion` has `baseUML`, `version` and `date`, but no profile URI.
- On the 2.4.15 full model it also selects `Extension`, whose `ExtensionVersion` holds the extension namespace rather than a profile.
- The rule matches the shape of the data, not a known model, because the conventions differ per release:

| Convention | Carrier | Profile URI from |
| --- | --- | --- |
| CGMES 2.4.15 | abstract class `<Profile>Version` | `baseURI` / `entsoeURI` |
| CIM100 / NC 3.0 | `<Profile>-EU_Ontology`, a class with stereotype `owl` | `versionIRI` |
| canonical CIM packages | tagged values on the package | `uri`, `nsuri` |

Profile namespace:

- Comes from `versionIRI`: the trailing version segment is replaced by `#`. `http://iec.ch/TC57/CIM/CoreEquipment-EU/3.0` becomes `.../CoreEquipment-EU#`.
- CGMES 2.4.15 has no profile namespace. Its package resource lives in the model namespace, as in the release.

A metadata class often offers several candidates. `EquipmentVersion` offers six, beside four IRI-valued attributes that are not profile URIs (`differenceModelURI`, `modelDescriptionURI`, `namespaceRDF`, `namespaceUML`). The candidates that are not the namespace become ontology header fields, or stay on the version class for 2.4.15, which has no header.

Packages that are not profiles can be imported too. They get no profile namespace and no header.

### Which namespace a resource gets

The profile namespace and the namespace of the model elements are not the same. In a released profile nearly every resource is in the CIM namespace, the `Entsoe`/`European` ones in the extension namespace, and only the package and the ontology in the profile namespace.

| Namespace | Used for | Source |
| --- | --- | --- |
| model | classes, attributes, associations, enum entries | the prefix table's `cim` entry (3.0); otherwise the `namespaceUML` default (2.4.15). Not the bare `nsuri` tag on the CIM package, which reads `.../CIM100.1.1.1#` and matches nothing |
| extension | elements stereotyped `Entsoe` or `European` | the prefix table's `eu` entry (3.0); otherwise `ExtensionVersion.namespaceURI` (2.4.15 full model). Absent from a 2.4.15 profiles-only export |
| network codes | elements stereotyped `NC`, and the members of an `NC` class; ahead of the extension namespace | the prefix table's `nc` entry; without one they stay in the model namespace |
| profile | the package resource and the ontology header | the profile URI above; the model namespace if there is none |

- The user can change the model and the extension namespace in the import dialog (`XmiNamespaces.Supplied`). The CGMES 3.0 model states `https://cim.ucaiug.io/ns#` and `https://cim.ucaiug.io/ns/eu#`, while its released RDFS uses `http://iec.ch/TC57/CIM100#` and `http://iec.ch/TC57/CIM100-European#`.
- The extension namespace of a 2.4.15 profiles-only export is not in the file, so it is left empty and has to be entered in the dialog.

Prefixes:

- CGMES 3.0 carries a prefix table of `nsuri:*` / `nsprefix:*` pairs. The importer binds every entry unchanged.
- `cim` is bound to the model namespace and, if the table does not already name it, `eu` to the extension namespace.
- CGMES 2.4.15 carries no prefix table.

## What maps

### Schema {#graph}

A selected package becomes one schema:

- **With sub-packages** (default, and always for a profile): the package and all its sub-packages, recursively.
- **Package only**: only the classes the package declares itself. Its sub-packages can be selected separately.
- Either way, the content is closed transitively over attribute types and superclasses, with the referenced classifiers copied in. Associations do not pull in their other end.
- The closure is required for CGMES 2.4.15: its attributes are typed with datatypes from a shared domain package, and without the closure each profile collapses to three classes.
- The schema name is taken from the dialog, or derived from the package name and made unique (`ImportedSchemaNames`).

| `GraphDTO` field | Source |
| --- | --- |
| `name` | the schema name; not the profile namespace, which belongs on the package and ontology IRIs and the prefix binding |
| `label` | metadata `title`, otherwise the package name |
| `keyword` | metadata `keyword` (3.0) or `shortName` (2.4.15) |
| `description` | metadata `description`, otherwise the package documentation |
| `versionIris` | `versionIRI` (3.0) or `baseURI` / `entsoeURI` (2.4.15) |
| `versionInfo` | `versionInfo` (3.0); no 2.4.15 source |
| `ontologyHeader`, `profileClassIri`, `profileClassUuid` | derived from the convention the export uses |

These fields are derived when the schema is read, not written directly. The importer writes the underlying `owl:Ontology` node or `<Profile>Version` class and the `cim` prefix. Profile recognition depends on both, see [Limitations](#limitations).

### Package, class, enumeration

| XMI source | RDFArchitect target |
| --- | --- |
| nested `uml:Package` | `CIMPackage`; name -> `rdfs:label`, documentation -> `rdfs:comment`, parent -> `cims:belongsToCategory`, see below |
| `packagedElement` `uml:Class` whose extension `<element xmi:type>` is also `uml:Class` | `CIMClass`; name -> `rdfs:label` + URI suffix |
| extension `properties/@documentation` | `rdfs:comment` |
| `generalization/@general` | `rdfs:subClassOf` |
| `properties/@isAbstract="false"` | stereotype `...UML#concrete`. EA models *abstract*, RDFArchitect *concrete*, so the flag is inverted. Not applied to a class carrying any of the four datatype stereotypes, enumerations included |
| stereotype applications | `cims:stereotype`, see [Stereotypes](#stereotypes) |
| owning package | `cims:belongsToCategory` |
| `uml:Enumeration` | class with stereotype `enumeration`, as an IRI; see [What the importer writes](#output-shape) |
| `ownedLiteral` | `CIMEnumEntry`, no stereotype; documentation from the matching extension `<attribute>`, joined by id |

Package nesting is imported but lost on edit:

- `XmiProfileMapper` sets the parent of a package and `CIMModelWriter.writePackage` writes `cims:belongsToCategory`.
- The read path serves it: `listInternalPackages` queries `cims:belongsToCategory` on the package and `PackageMapper` maps it into `PackageDTO`.
- `CIMUpdates.insertPackage` does not write it, and `replacePackage` is `deletePackage` plus `insertPackage`. Renaming or editing a package drops its parent.
- The frontend package model has no parent field, so the hierarchy is not shown.

### Attribute

| XMI source | RDFArchitect target |
| --- | --- |
| `ownedAttribute` without `@association` | `CIMAttribute`; owning class -> `rdfs:domain` |
| type -> classifier stereotyped `CIMDatatype`, `Primitive` or `Compound` | `cims:dataType`, as `CIMSDataType.Type.PRIMITIVE` |
| type -> classifier that is an enumeration | `rdfs:range`, as `CIMSDataType.Type.RANGE` |
| type -> EA built-in `uml:PrimitiveType` (no stereotype) | `cims:dataType` pointing at the profile's matching `Primitive` class, not at an `xsd:` IRI, as in the releases |
| `lowerValue` + `upperValue` | `cims:multiplicity` as `M:lower..upper`, `*` -> `n`; a missing bound is `1` |
| extension `documentation/@value` | `rdfs:comment` |
| stereotype applications | `cims:stereotype` |
| model `defaultValue` + extension `properties/@changeability="frozen"` | `cims:isFixed` |
| model `defaultValue` otherwise | `cims:isDefault` |

- `CIMSDataType.Type` selects the predicate. The stereotype of the type decides between `cims:dataType` and `rdfs:range`.
- The `isFixed` rule spans both parts of the file: `<defaultValue>` is in the model, `changeability` only in the extension. A CGMES 2.4.15 profile's keyword and version IRIs are read from the fixed values, so they depend on this rule.
- Type resolution succeeds for all but a handful of attributes: some use an EA built-in, a few have no type at all, a few reference a classifier present only in the extension.

Input defects that are normalised:

- **Two spellings of the unbounded upper bound.** `*` is the normal one. `n` occurs only in the CGMES 3.0 full model, 329 times against 2489 `*`, and never in 2.4.15. Both are accepted.
- A 2.4.15 profile URI default with a leading space. It is stripped.

### Association

Both halves of a `CIMAssociationPair` come from the EA `<connector>`. Both `properties/@ea_type="Association"` and `"Aggregation"` count.

**Each end produces the half owned by the class at the other end.** The end `role/@name="ConverterDCSides"` on `ACDCConverter`, opposite `Terminal`, becomes `Terminal.ConverterDCSides`, with domain `Terminal` and range `ACDCConverter`.

| XMI source, read at one connector end | Target for the half this end names |
| --- | --- |
| the opposite end's `model/@name` | `rdfs:domain` |
| this end's `model/@name` | `rdfs:range` |
| this end's `role/@name` | `rdfs:label` + URI suffix |
| the opposite end's `role/@name`, composed as `<model ns><opposite domain>.<opposite role>` | `cims:inverseRoleName` |
| this end's `type/@multiplicity` | `cims:multiplicity`, verbatim with an `M:` prefix and `*` -> `n`. Not expanded to two bounds, because the releases keep `M:1` and `M:1..1` apart |
| this end's `documentation/@value` | `rdfs:comment` |
| this end's `style/@value`, entry `Navigable=` | `cims:AssociationUsed`: `Navigable` -> `Yes`, `Non-Navigable` and `Unspecified` -> `No` |
| this end's `type/@aggregation` `shared` or `composite` | `cims:stereotype ofAggregate` on the opposite half |

Navigability:

- EA writes navigability twice, and the two disagree. The `;`-separated `style/@value` reproduces the release exactly ([Validation](#validation)); `modifiers/@isNavigable` often does not.
- `properties/@direction` is an equally exact carrier, with four values: `Bi-Directional` besides the three of `Navigable=`. It is the only case where both ends read `Navigable`.
- `Navigable=Unspecified` is written explicitly. It maps to `No` and is not an absent value.

Other rules:

- A malformed connector multiplicity with a trailing `..` (`"1.."`, once in a released export) loses the `..` and becomes `1` (`XmiBounds.normaliseMultiplicity`).
- An association half whose domain or range is outside the schema is left out.

### Ontology header

- The 3.0 metadata class declares an attribute for every field of `KnownOntologyFields`.
- `issued` never has a default, `backwardCompatibleWith` almost never.
- Each attribute becomes the field of the same local name, e.g. `license` becomes `dct:license`.
- `conformsTo` defaults are pipe-separated multi-values. They are split into separate triples, as in the release.
- The class also has an `imports` attribute, which matches no header field and is reported as a warning.
- CGMES 2.4.15 has no ontology header. The values stay in the `<Profile>Version` class, as in the released RDFS.
- A package without a metadata class has no header.

### Stereotypes

| Tier | Values | Effect |
| --- | --- | --- |
| Semantic | `CIMDatatype`, `Primitive`, `Compound`, `enumeration` | `DatatypeStereotypes.isDatatype()`; drives validation, SHACL generation and rendering |
| | `concrete`, `attribute`, `enum` | the **Abstract** checkbox; resource typing of attributes and enum entries |
| Documentation | `ShortCircuit`, `Description`, `Operation`, `European`, `Entsoe` | one section each in the AsciiDoc and HTML profile export |
| Everything else | any string without spaces | stored, rendered as `«value»`, exported, round-tripped, editable |

Every stereotype of a class, attribute or association is imported unchanged, with these exceptions:

- **Source**: the stereotype-application section at the root of the file, not `properties/@stereotype` or `stereotype/@stereotype`. Those two hold one value each and lose co-occurring stereotypes (`European` + `deprecated`, `Operation` + `ShortCircuit`). `GUIDBasedOn` and `IsBasedOn` are filtered out as UML bookkeeping.
- **Dropped** (`XmiStereotypes`):
  - `abstract`: neither release emits it; RDFArchitect uses the inverted `concrete` flag.
  - `attribute`: the writer adds it itself.
  - `enum`: not written. The CGMES 3.0 releases put it on the literals of some vocabularies and not of others, by no rule the export shows.
- **Translated**: `enumeration` is stored as the `...NonStandard/UML#enumeration` IRI.
- **Enum literals**: their stereotypes are not read. An edit writes an entry's stereotype as `enum` whatever it was, so RDFArchitect cannot hold others (CGMES 3.0 has `European` on `LimitKind`'s literals, for example).

Unmodelled values are a supported state: the releases keep values like `NC`, `profcim`, `European` and `deprecated` too, and CGMES 3.0 uses a few dozen names RDFArchitect does not model. Moving one to the documentation tier is a one-line change in `ProfileDocumentationStructure.STEREOTYPES`.

`ofAggregate` does not survive an edit. It is written (`CIMAssociation.stereotypes`), but not read back: the select query does not bind association stereotypes and the API has no field for them, so `replaceAssociations` drops it on the first save of either end.

### Diagrams

An imported diagram is a `CustomDiagramDTO` plus Diagram Layout data ([Diagram Layout](/developer-guide/mappings/diagram-layout)). UMLDI is joined to EA's diagram list on `umldi:Diagram@xmi:id` = `<diagram>@xmi:id`, and `@modelElement` = `<element>@subject`.

| XMI source | RDFArchitect target |
| --- | --- |
| `umldi:Diagram` of type `UMLClassDiagram` | one custom diagram; `UMLObjectDiagram` and `UMLPackageDiagram` are not imported |
| `UMLClassifierShape` + `dc:bounds` x, y | `DiagramObject` with `belongsToDiagramObjectStyle = CLASS` and one point, x and y multiplied by 1.5 (`XmiDiagrams.SPREAD`) |
| EA `<diagram>/<elements>/<element>@seqno` | order of the classes, written as z 1, 2, 3, ...; not in UMLDI, which has no `seqno` |
| `UMLMultiplicityLabel` + `dc:bounds` | read, not imported |
| `UMLAssociationEndLabel` + `dc:bounds` | read, not imported |

- Only `UMLClassifierShape` carries a classifier. `UMLShape` is used only for notes, boundaries and text. Every `UMLCompartmentableShape` points at an `EAPK_` id, so it is a package shape; a package here is a diagram, not a node on one. `UMLTypedElementLabel` (3.0 only) has no target either.
- `XmiDiagramStore` writes the Diagram Layout triples directly, not through `ClassPositionDTO`. It passes z instead of deriving it, because deriving it per class is too slow for large diagrams.
- The 1.5 factor makes room for the class boxes, which RDFArchitect draws larger than EA.
- Label positions are read (`XmiDiagram`), but `XmiDiagrams` and `XmiDiagramStore` keep only the classes. A label's `@modelElement` resolves differently from a shape's. It is the `xmi:id` of an `<ownedEnd>` / `<ownedAttribute>` in the model part, and appears in neither `<element>@subject` nor `<connector>@xmi:idref`. The chain: label `@modelElement` -> that end's `@association` -> the connector of the same id -> its source or target end -> the half that end names.
- A diagram can be imported only when every class it draws is part of the import (`XmiDiagramAvailability`). A diagram can draw classes from several selected packages; it then becomes a cross-schema diagram.
- A full-model export carries over a thousand diagrams. A profile's own diagrams are nearly always self-contained.
- About three quarters of the node entries resolve to a real classifier. The rest are notes, boundaries and package shapes without a counterpart, so an imported diagram can look thinner than in EA.

## What the importer writes {#output-shape}

Each schema is built from nothing and written through `ICIMModelWriter` (`CIMModelWriter`), not through the use cases a hand edit uses. The writer writes the complete triple set of each resource, including the package parent. Besides the mapped values, these triples are always written:

| Element | Invariant triples |
| --- | --- |
| profile package | `rdf:type cims:ClassCategory`, `rdfs:label`, `rdfa:uuid`. URI `<profile ns>Package_<Name>` |
| class | `rdf:type rdfs:Class`, `rdfa:uuid`, `cims:belongsToCategory`. URI `<model ns><Name>` |
| attribute | `rdf:type rdf:Property`, `rdfa:uuid`, `rdfs:domain`, `cims:stereotype <...UML#attribute>`, `cims:multiplicity`. URI `<model ns><Class>.<name>` |
| association half | `rdf:type rdf:Property`, `rdfa:uuid`, `rdfs:domain`, `rdfs:range`, `cims:multiplicity`, `cims:inverseRoleName`, `cims:AssociationUsed`. URI `<model ns><Domain>.<role>` |
| enumeration | like a class, plus `cims:stereotype <...UML#enumeration>` |
| enum entry | `rdf:type <the enumeration class>`, `rdfa:uuid`. URI `<model ns><Enum>.<literal>` |
| ontology (3.0 only) | `rdf:type owl:Ontology`; the IRI is fixed as `<namespace>Ontology` |

Without these triples a resource is stored but partly or wholly invisible:

- **`rdf:type`**: `GraphUtils.enhanceWithUUIDs` assigns `rdfa:uuid` only to typed resources, and the readers filter on `rdfa:uuid`.
- **The `attribute` stereotype**: `findUndisplayableProperties` reports any domain-bound `rdf:Property` carrying neither it nor `cims:AssociationUsed` as stored but invisible.
- **Literal or IRI**: `attribute`, `concrete`, `enumeration` and `ofAggregate` are `...NonStandard/UML#` IRIs. `enum`, `CIMDatatype`, `Primitive`, `Compound`, `European`, `Entsoe` and every unmodelled value are plain literals. `cims:multiplicity` and `cims:inverseRoleName` are absolute IRIs. The wrong form breaks datatype checks, SHACL generation and rendering without an error.

Further rules:

- Object UUIDs are generated fresh. EA ids (`ea_guid="{64EB5856-...}"`) do not seed them, because re-import is not supported (`XmiProfileMapper`).
- All schemas of one import are stored in a single transaction. Cancelling removes them again.

## Warnings and refusals {#warnings-and-refusals}

A partial export is valid input; it is what a vendor sends when exporting a subset. Losses are reported per schema as warnings (`XmiImportWarnings`), never passed over:

- **Unresolved types**: an attribute typed with something the export does not declare. EA writes an `EAStub` for it, so the attribute keeps pointing at the missing type. Without a name, the attribute is left out.
- **Duplicate classes**: a class declared twice under one URI. The first declaration is kept.
- **Dropped members**: an attribute or association half stereotyped as an extension, on a class that is not, while no extension namespace is known.
- **Unnameable members**: attributes and enum literals whose name no URI can hold, such as inner whitespace or `A<B>`.
- **Unmapped ontology fields**: header attributes that match no field of `KnownOntologyFields`.
- **Omitted elements**: classes, packages, members or associations that cannot be written as stated, or are written without their own package.

A package is refused with a reason (`XmiImportRefusal`), before any triple is written, when:

- neither the user nor the export states a model namespace, or
- classes of the package need an extension namespace and none is known.

The import as a whole fails when the file is not an EA export, cannot be read, or has no EA extension.

## What does not map

| XMI content | Why there is no target |
| --- | --- |
| OCL constraints (`ownedRule` -> `uml:OpaqueExpression`) | constraints are SHACL, generated from the model; no automatic translation |
| `uml:Dependency` other than `IsBasedOn` | package dependencies, `imports`, `use` have no counterpart |
| `IsBasedOn` / `GUIDBasedOn` | links a profile element to its canonical CIM element; no provenance field |
| `uml:InstanceSpecification`, `uml:Artifact`, `uml:Usage` | no instance-level or deployment concept |
| `uml:Stereotype` / `uml:Extension` profile definitions | no UML profile model, only stereotype literals |
| EA styling (`style`, `styleex`, `appearance`, colours, swimlanes) | not modelled |
| Notes, `uml:Boundary`, `NoteLink`, `ownedComment` | diagram annotations; class documentation comes from `properties/@documentation` |
| ArchiMate elements | not UML class model content |
| Node sizes, edge waypoints | Diagram Layout data stores positions only; edges are routed by SvelteFlow |
| EA `xrefs` custom properties (for example `isID`) | a proprietary string format, no field |
| `project/@author`, `created`, `modified`, `status` | RDFArchitect keeps its own change history |

## What the export cannot supply

| Field | Why |
| --- | --- |
| `RDFSLabel.lang` | the export carries no language information; the DTO mappers default it to `en` |
| `RDFSComment.format` | comments are plain text; normalisation to `xsd:string` also discards any language tag |
| `dct:issued` | declared on every metadata class but never valued |
| `owl:backwardCompatibleWith` | declared on the metadata class, almost never valued |
| `Diagram.orientation` | EA has no equivalent; RDFArchitect always writes `NEGATIVE` |
| extension namespace (2.4.15 profiles-only export) | present in the full-model export, absent here although the release uses it |
| everything from the metadata class, if the export omits it | a partial export is valid input |

Change history, snapshots, generated SHACL and migration scripts come from using RDFArchitect, not from the export.

## Validation {#validation}

Two integration tests compare the import with the RDFS released for the same profile:

- `XmiReproducesReleaseIT` (`xmi/read`): compares the names of the classes, attributes and association halves of each CGMES 2.4.15 profile. This checks the element selection, not the mapping rules.
- `XmiGraphReproducesReleaseIT` (`xmi/map`): builds each CGMES 2.4.15 profile and compares it with the release triple by triple. Excluded are `rdfa:uuid`, `cims:belongsToCategory` between packages (written by the importer, not in a release), and the text of `rdfs:comment`.
- Both need the EA exports in `external/cgmes-xmi/`, a 175 MB ENTSO-E download not in the repository. Without them, the tests skip themselves.

Results:

- **18 of the 19 CGMES profiles reproduce exactly**: same classes, attributes, associations and enum entries, nothing missing, nothing extra.
- The exceptions are CGMES 3.0 Dynamics and the Network Code profiles. There the UML and the release differ in both directions, tracking release dates rather than any selection rule. They are not reproducible until a matching UML revision is available.
- A name comparison alone cannot catch a wrong mapping rule: Geographical Location reproduces on names, but the datatype rule got four of its attributes wrong without the `Compound` branch.
- The closure is required for 2.4.15 and a no-op for 3.0, if the metadata class is lifted first.
- The metadata class stays a class in 2.4.15 and becomes the ontology header in 3.0.
- Only `style/@value` reproduces the release's navigability; `modifiers/@isNavigable` does not.
- Derived multiplicities and `cims:inverseRoleName` match the release on every profile that reproduces.

## Limitations

- **A CGMES 2.4.15 profile is not self-contained.** Its attributes reference datatypes in a shared `DomainProfile`. The closure copies them in. CGMES 3.0 packages do not have this problem.
- **A package can carry several namespaces.** `EquipmentVersion` defines `baseURIcore`, `baseURIoperation` and `baseURIshortCircuit`, matching the attribute stereotypes `Operation` and `ShortCircuit`. The importer writes one schema, keeps the stereotypes, and puts the surplus namespaces into the ontology header. The release ships the Equipment profile as four combinations of these stereotypes; the importer does not split it.
- **Dangling references occur even in complete exports**: type references dangle, superclasses are unresolvable, the metadata class may be missing. See [Warnings and refusals](#warnings-and-refusals).
- **Memory.** A full-model export reaches 100 MB. The reader is a single StAX pass and progress is reported through `ImportJob` and `ImportProgressListener`. Upload limits: [Upload size](/admin-guide/configuration#upload-size). `XmiIndex` holds the whole model (every package, class and association end) in memory, and each schema built from it is held alongside until the import is stored.
- **OCL bodies are double-escaped.** The file contains `self.BaseVoltage &amp;lt;&amp;gt; null`.
- **`uml:Boundary` and `uml:Text` are exported as `uml:Class`**, many of them nameless. The extension's `<element xmi:type>` tells them apart; one extension entry has no `xmi:type` at all, and the lookup tolerates that. Names a URI cannot hold are rejected as well: the 2.4.15 Dynamics profile has `dynamics model` and `static power system model`.
- **A class can have several `<generalization>` elements.** The import writes each as `rdfs:subClassOf`. `ClassDTO` holds a single `superClass` and a validation rule flags multiple inheritance, so saving the class in the editor keeps only the one it shows, which is the first by IRI unless another one is picked.
- **The prefix table is taken over unchanged.** In CGMES 3.0, `dcterms` and `dc` carry a trailing `#` the release does not use, and `prof` points at `http://www.w3.org/ns/dx/prof/#` where the release uses `.../CIM/prof-cim#`.
- **Profile recognition fails silently.** When a schema is read, `QueryDatasetService` wraps it as a CIM profile and ignores the `IllegalArgumentException` if that fails. The schema then has no `label`, `keyword`, `description`, `versionInfo`, `versionIris`, `ontologyHeader`, `profileClassIri` and `profileClassUuid`, without an error. Preconditions:
  - `cim` is bound to one of the CIM namespaces the profile library knows (CIM16, CIM100, UCAIUG). The importer binds `cim` to the model namespace, so this depends on the namespace chosen in the dialog.
  - For CGMES 2.4.15, the schema also contains a `...Version.shortName` and a `...Version.entsoeURI*` or `baseURI*` as fixed values. A partial export may omit them.

## Code

- Reading the export: `backend/src/main/java/org/rdfarchitect/xmi/read/` (`XmiReader`, one reader per part, `XmiIndex`). The `package-info.java` there shows the file layout.
- Mapping to triples: `backend/src/main/java/org/rdfarchitect/xmi/map/` (`XmiProfileMapper`, `XmiNamespaces`, `XmiUris`, `XmiStereotypes`, `XmiDiagrams`, `XmiDiagramAvailability`).
- Use case and service: `ImportXmiUseCase`, `ImportXmiService`, `XmiImportWarnings`, `XmiDiagramStore` in `services/update/graph/`.
- REST: `XmiImportRESTController`.
- Tests: `backend/src/test/java/org/rdfarchitect/xmi/`.
