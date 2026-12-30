---
title: SHACL Generation
---

# SHACL Generation

Which shapes are generated from a schema, by which builder, and where to start when fixing a bug. User view: [SHACL](/user-guide/shacl).

## Entry points

- `shacl/SHACLFromCIMGenerator`: the generator. `generate()` for a schema, `generateForClassOnly(classUUID)` for the shapes in the class editor.
- `services/shacl/SHACLGenerateService`: `GET .../shacl/generate/string`.
- `services/shacl/SHACLExportService`: `GET .../shacl/generate/file` and the generated prefixes.
- `services/shacl/SHACLRelationsService`: the shapes in the class and property dialogs, generated ones and those of the constraints files ([Constraints files](#constraints-files)).

All callers pass `closed = true` and the prefix `rdfash:` (`http://example.com/shacl#`, `RDFA.NS_PREFIX_SHACL`, `RDFA.NS_URI_SHACL`).

## What is generated

- One `sh:NodeShape` per instantiable or compound class, property shapes per the table below.
- Packages and enum entries get no shapes. Enum entries appear in `sh:in` of the attributes that use the enumeration.
- No ontology header (`owl:Ontology`) is written.

### Node shapes

- Instantiable: stereotype `concrete`, and neither `enumeration` nor `CIMDatatype` (`CIMClassUtils.isInstantiableClass`).
- Compound: stereotype `Compound` (`CIMClassUtils.isCompoundClass`), but not `rdf`. Compound values are nested blank nodes with an `rdf:type`, so `sh:targetClass` selects them. A compound class with stereotype `rdf`, e.g. `Statements`, gets no node shape.
- IRI: `rdfash:` + local name of the class; `sh:targetClass` the class.
- `sh:closed true` with `sh:ignoredProperties (rdf:type)`.
- `sh:property` lists the shapes of all properties of the class, inherited ones included. Each property gets its shapes once; inheriting classes share them.
- `generate()` creates a node shape for every instantiable or compound class, also without properties. `generateForClassOnly()` creates it only if there are property shapes, and returns the property shapes of an abstract class if it has subclasses with a node shape.

### Property shapes

One generator per shape type in `shacl/property/shapegenerator/`, each with a builder in `shacl/property/shapebuilder/`. A generator returns `null` if the property does not need its shape.

| Generator | Builder | IRI suffix | Applies to | Content |
| --- | --- | --- | --- | --- |
| `CardinalityPropertyShapeFromCIMPropertyGenerator` | `CardinalityPropertyShapeBuilder` | `-cardinality` | attributes, used associations | `sh:minCount` if lower bound is above 0, `sh:maxCount` if bounded. No shape for `0..*`. |
| `DatatypePropertyShapeFromCIMAttributeGenerator` | `DatatypePropertyShapeBuilder` | `-datatype` | attributes | primitive: `sh:datatype` + `sh:nodeKind sh:Literal`, for `xsd:anyURI` in `sh:or` with `sh:nodeKind sh:IRI`; enumeration: `sh:in` (enum entries) + `sh:nodeKind sh:IRI`; compound: `sh:class` + `sh:nodeKind sh:BlankNode`; compound with stereotype `rdf`: `sh:or` of literal and blank node; other types: only `sh:path`, see [Datatype mapping](#datatype-mapping) |
| `ValueTypePropertyShapeFromCIMAssociationGenerator` | `ValueTypePropertyShapeBuilder` | `-valueType` | used associations | `sh:path (association rdf:type)`, `sh:in` the target class and its instantiable subclasses, `sh:nodeKind sh:IRI` |
| `CIMAssociationToHasTypePropertyShapeConverter` | `HasTypePropertyShapeBuilder` | `-hasType` | used associations | nested node shape: the target needs an `rdf:type`. Severity `sh:Warning`. |
| `InverseCardinalityPropertyShapeFromCIMAssociationGenerator` | `InverseCardinalityPropertyShapeBuilder` | `-InverseCardinality` | associations whose inverse end is used and whose target is instantiable or has subclasses | `sh:path [ sh:inversePath <inverse role> ]`, bounds from this end's multiplicity |

- IRI and `sh:name`: local name of the property plus suffix, e.g. `rdfash:IdentifiedObject.name-cardinality`.
- Shape IRIs use only the local name. Classes or properties with the same local name in different namespaces share a shape.
- "Used" association: `cims:AssociationUsed "Yes"`.
- Severity `sh:Violation` unless stated otherwise.
- `sh:description` and `sh:message` are fixed English texts, constants in each builder.

### sh:order

`CIMPropertySHACLUtils.getOrder`:

- Position among the properties of its class that are not marked `cims:AssociationUsed "No"`, sorted case-insensitively by IRI, counted from 1.
- Such properties of a class with local name `IdentifiedObject` get `0.1`.
- Other properties get `0`, e.g. the unused end that carries an inverse cardinality shape.
- All shapes of one property share the order. Written as `xsd:decimal`.

### Property groups

Each generator puts its shapes in one group: `rdfash:CardinalityGroup`, `DatatypeGroup`, `ValueTypeGroup`, `HasTypeGroup`, `InverseCardinalityGroup`. `PropertyGroupFactory` writes only referenced groups, with `rdfs:label` and `sh:order` 0, 1, 2, ... The order of the groups is not fixed.

### Datatype mapping

`CIMAttributeUtils.getPrimitiveDatatype` resolves the `cims:dataType` of an attribute:

- Primitive class, e.g. `Float`: `XSDDatatypeMapper` maps the CIM aliases first (`MonthDay`, `URI`, `LangString` and others, see [Datatypes of attributes](/user-guide/shacl#datatypes)), then matches the label case-insensitively against the XSD types Jena knows (`xsd:float`). Unknown labels become `xsd:string`.
- `CIMDatatype`, e.g. `ActivePower`: the datatype of its `value` attribute.
- An XSD IRI: used as is.

`DatatypePropertyShapeFromCIMAttributeGenerator` checks the other types as follows:

- Enumeration (`rdfs:range`): `sh:in` with its entries.
- Class with stereotype `Compound`, e.g. `StreetAddress`: `sh:class` the compound class and `sh:nodeKind sh:BlankNode`, on the path of the attribute. The value is a nested blank node with an `rdf:type`.
  - The node shape of the compound class checks the attributes inside the blank node, nested compounds included. No shapes use sequence paths such as `(Location.mainAddress StreetAddress.postalCode)`.
  - `sh:class` accepts a value of a subclass only if the validated data contains the `rdfs:subClassOf` statement. The shape does not list the subclasses. With that statement, `sh:targetClass` of the compound class selects the value too, and its closed node shape reports attributes that only the subclass defines. Closed node shapes of instantiable classes do the same.
- Class with stereotype `rdf`: `sh:datatype rdf:XMLLiteral`. RDF/XML parsers read `rdf:parseType="Statements"` as an XML literal.
- Class with both stereotypes, e.g. `Statements` of the difference model header or `rdf:Statement` in NC Dataset Metadata: `sh:or` of the two forms above. A wrong value is reported once, with a message that names both forms. The attributes inside a blank node of such a class are not checked, because the class has no node shape.
- Any other type, e.g. a class that the schema does not define: a `-datatype` shape with `sh:path` but no constraint. Closed node shapes accept the attribute through its path, also when its multiplicity is `0..*` and it has no `-cardinality` shape.

## Errors

A generator that throws is logged as a warning and skipped. Its message goes into an `rdfs:comment` on the resource `rdfa:Errors` in the output.

## Fix a bug or add a shape

1. Reproduce it in `SHACLFromCIMGeneratorTest` (`backend/src/test/java/org/rdfarchitect/shacl/`). It generates shapes from `testdata/ontology.ttl` and validates the instance files in `testdata/` against them, with `closed` on and off. Add an instance file that should pass or fail, and a test case.
2. Fix the generator or builder. A new shape type is a new `PropertyShapeFromCIMPropertyGenerator` plus builder, added to the `propertyConverters` list in `SHACLFromCIMGenerator`.
3. Order: `CIMPropertySHACLUtilsTest`.

## Constraints files {#constraints-files}

Hand-written SHACL lives in the workspace's constraints files, not in a schema.

- `database/ConstraintsFile`: immutable; id, name, revision (SHA-256 of the UTF-8 text), parse error, and the deflated text. IRIs resolve only against a base the text declares (`ConstraintsFile.iriResolver`).
- `database/inmemory/ConstraintsFileCollection`: the workspace's files as one history participant (`ParticipantId.Kind.SHACL`, workspace-scoped). It caches parsed graphs by revision (`WorkspaceTransaction.constraintsGraph`) and drops the graphs of revisions it no longer holds.
- `services/shacl/files/ConstraintsFileService`: the REST use cases under `/api/workspaces/{workspaceName}/shacl/files`.
- `services/shacl/SHACLRelationsService`: runs `SHACLShapesFetcher` and `PropertyShapeToClassAssigner` on each file that parses, never on a merged graph, and adds each shape's line from `TurtleSubjectLines`.
  - `appliesVia` holds the tokens of the schema's profiles that name the file ([Profiles](#profiles)).
  - It reads the schema once per request: `ClassShapeTargets` holds the class, its superclasses and their attributes and associations, and the inverse properties of a property. The work per file reads only the file's graph.

## Profiles {#profiles}

Which constraints files apply to a schema comes from the PROF files among them. Nothing of it is stored; `GET /api/workspaces/{workspaceName}/shacl/profiles` and the dialogs read it in one read transaction.

- `ConstraintsFile.isProfFile`: whether the text declares a `prof:Profile`, noted by the parse that also finds the parse error. Only these files are read for profiles.
- `shacl/profile/ProfileReader`: reads the profiles from the cached graph of one file.
  - Token: `prof:hasToken`, else `dcat:keyword`, `dcterms:title` or `rdfs:label`.
  - A profile without a `prof:hasResource` is ignored. So is a file with more than `MAX_LINKS` links, because profiles that share resources multiply the answer.
- `services/shacl/profiles/WorkspaceProfiles`: matches the profiles with the workspace.
  - Schema: a version IRI of its header (`CIMProfileHeaders`) equals the `owl:versionIRI` of the profile (CGMES) or the IRI of one of its resources with the role `vocabulary` (Network Codes). Class IRIs are not used, because profiles share them.
  - File: its name equals the last path segment of the `prof:hasArtifact` of a resource with the role `constraints` or `validation`, as written or percent-decoded as UTF-8. For an artifact in a format the import converts, `<name>.ttl` matches too. Other roles are ignored.
  - Artifact IRIs are never fetched.
- `routes/shacl/profiles.js`: the lists of the constraints page, from the profiles and the files.
