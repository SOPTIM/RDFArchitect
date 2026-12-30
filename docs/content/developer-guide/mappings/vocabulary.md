---
title: CIM RDFS Vocabulary
---

# CIM RDFS Vocabulary

Which RDFS and CIMS terms RDFArchitect reads and writes, and the triples it writes for each element of a schema. Default namespaces: `schema.namespaces` in `backend/src/main/resources/application-schema.yml`, on top of Jena's standard prefixes (`rdf`, `rdfs`, `owl`, `xsd`, `dc`).

## Namespaces

| Prefix | Namespace |
| --- | --- |
| `rdf` | `http://www.w3.org/1999/02/22-rdf-syntax-ns#` |
| `rdfs` | `http://www.w3.org/2000/01/rdf-schema#` |
| `cims` | `http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#` |
| `uml` | `http://iec.ch/TC57/NonStandard/UML#` |
| `dct` | `http://purl.org/dc/terms/` |
| `dcat` | `http://www.w3.org/ns/dcat#` |
| `owl` | `http://www.w3.org/2002/07/owl#` |
| `schema` | `https://schema.org/`, also `http://schema.org/` |

## RDF and RDFS terms

- `rdf:type`: whether a resource is a package, class, attribute, association or enum entry.
- `rdfs:Class`: marks a class.
- `rdf:Property`: marks an attribute or association.
- `rdfs:subClassOf`: the super class of a class.
- `rdfs:domain`: the class an attribute or association belongs to.
- `schema:domainIncludes`: read if a property has no `rdfs:domain`, see [Derived domain](#derived-domain).
- `rdfs:range`: the enum class of an enum-typed attribute, or the target class of an association.
- `rdfs:label`: the name of a resource.
- `rdfs:comment`: the comment of a resource. If a class or property has several, the editor shows and edits one, initially the first in alphabetical order, and keeps the others as `RDFA.furtherComment`. Importing a schema or opening a workspace converts language-tagged comments to `xsd:string` and preserves other datatypes. The [RDFS export setting](/user-guide/exporting#schema) applies only to the exported copy.
- `rdfs:Literal`: wraps fixed and default values written as blank nodes.

## CIMS terms

- `cims:ClassCategory`: type of a package.
- `cims:belongsToCategory`: the package a class or package belongs to.
- `cims:stereotype`: stereotypes of a class, attribute or enum entry, e.g. whether a class is concrete or an enumeration. A resource can have several.
- `cims:dataType`: the datatype of an attribute that is not enum-typed.
- `cims:multiplicity`: how often an attribute or association is instantiated, as an IRI in the `cims` namespace with the local name `M:<min>..<max>`, e.g. `cims:M:0..1`, `cims:M:1..1` or `cims:M:0..n`. `M:1` means exactly one, `M:n` any number.
- `cims:isFixed`: the fixed value of an attribute, as a literal or as a blank node with `rdfs:Literal`.
- `cims:isDefault`: the default value of an attribute, in the same two forms.
- `cims:AssociationUsed`: `"Yes"` or `"No"`, whether the association is instantiated in this direction.
- `cims:inverseRoleName`: the IRI of the inverse association end.

## Profile header terms

Properties of the profile header that RDFArchitect knows (`KnownOntologyFields`):

- `dct:conformsTo`, `dct:creator`, `dct:description`, `dct:identifier`, `dct:issued`, `dct:language`, `dct:license`, `dct:modified`, `dct:publisher`, `dct:rights`, `dct:rightsHolder`, `dct:title`
- `owl:backwardCompatibleWith`, `owl:incompatibleWith`, `owl:priorVersion`, `owl:versionIRI`, `owl:versionInfo`
- `dcat:keyword`, `dcat:landingPage`, `dcat:theme`

Editing the header: [Profile Header](/user-guide/profile-header).

## Derived domain {#derived-domain}

The class view, diagrams, search, comparison, migration and SHACL generation find the class of a property through a single `rdfs:domain`. For a property that has only `schema:domainIncludes`, `DerivedDomainUtils` adds one when a file is read:

- Several `rdfs:domain` mean that an instance belongs to all of the classes, several `schema:domainIncludes` that it belongs to one of them. Only one class is therefore taken over: the first by IRI that is an `rdfs:Class` in the schema.
- `https://rdf-architect.soptim.de#derivedDomain` names the same class and marks the `rdfs:domain` as derived.
- Schema and workspace content exports, workspace files and `writeToDatabase` leave out both and write all comments as `rdfs:comment`. Comparison and changelog do not show them (`DerivedDomainUtils.isInternal`).
- Opening a workspace file and loading a schema from Fuseki derive the domain again. Of several comments, the editor then shows the first in alphabetical order. Snapshots keep both statements and the shown comment.
- The migration treats a derived domain like a stated one. A property stays in its old class while it still includes it. A property that only the new schema has prefers a class that lost a property, because it can be a renamed one (`DerivedDomainUtils.keepDomains`).

## Saving {#saving}

`ClassSave` saves a class with its members, or single attributes, associations and enum entries. It compares every value with the one the editor shows and writes only those the user changed. All other statements stay, such as `schema:rangeIncludes`, the stereotypes of an association, a further `rdfs:domain` or the datatype of a fixed value.

A save runs in this order:

1. Delete the members the user removed.
2. Write the changed values. All resources still have their stored IRIs.
3. Apply all new IRIs at once, so that members can exchange their names.
4. Add the new members.

Rules:

- A new IRI that has statements of its own in the schema is refused (HTTP 409). An IRI that is only referenced can be used.
- Whitespace around a label is not part of the IRI. Removing it changes only the label.
- The class comes from the UUID in the request, not from the IRI the editor builds from namespace and label.
- Of several labels, the editor shows the English one, then one without a language, then the first in alphabetical order. An edited label keeps its language.
- A multiplicity keeps its notation if the new one means the same, such as `M:1..1` and `M:1`. One that cannot be parsed, such as `M:1..`, is replaced by the one the editor sends.
- The inverse of an association keeps its own class, target and `cims:inverseRoleName`. If the target of the association changes, the inverse moves to the new class if it names the association back.
- Only members the class editor shows can be deleted. An association is deleted together with its inverse if that names it back. An end that another association of the class names as its inverse stays.
- A new superclass replaces only the one the editor shows. All others stay.
- Exception: packages are written anew.

## Triples per element

`pre:` is the prefix of the schema. Values in braces are placeholders. `# required` triples are always there, `# optional` ones only in some cases.

- The editor writes new and edited comments as `xsd:string`. Unchanged comments keep their datatypes (`^^{format}`).
- `^^{datatype}` on fixed and default values is only written when the value has a datatype.

### Package

```turtle
pre:Package_{packageName}  rdf:type      cims:ClassCategory ;          # required
                           rdfs:label    "Package_{packageName}"@en ;  # required
                           rdfs:comment  "{comment}"^^{format} .       # optional
```

- A new package gets `Package_` in front of its label, unless the label already starts with it.
- The user setting **Use 'Package_' prefix** decides on export whether IRI and label of every package start with `Package_` (`CIMModifyingUtils.standardizePackagePrefix`).

### Class

```turtle
pre:{className}  rdf:type                rdfs:Class ;              # required
                 rdfs:label              "{className}"@en ;        # required
                 rdfs:subClassOf         {superClassIRI} ;         # optional
                 rdfs:comment            "{comment}"^^{format} ;   # optional
                 cims:belongsToCategory  {packageIRI} ;            # optional
                 cims:stereotype         {stereotype} .            # optional
```

- Common stereotypes (`schema.stereotypes`): `uml:concrete`, `uml:enumeration`, `"Primitive"`, `"CIMDatatype"`, `"Entsoe"`.

### Attribute

```turtle
pre:{classLabel}.{attributeName}  rdf:type           rdf:Property ;                         # required
                                  rdfs:label         "{attributeName}"@en ;                 # required
                                  rdfs:domain        {classIRI} ;                           # required
                                  rdfs:range         {enumClassIRI} ;                       # required, or cims:dataType
                                  cims:dataType      {dataTypeIRI} ;                        # required, or rdfs:range
                                  rdfs:comment       "{comment}"^^{format} ;                # optional
                                  cims:stereotype    uml:attribute ;                        # required
                                  cims:multiplicity  cims:M:{min}..{max} ;                  # required
                                  cims:isFixed       "{value}"^^{datatype} | [ rdfs:Literal "{value}"^^{datatype} ] ;  # optional
                                  cims:isDefault     "{value}"^^{datatype} | [ rdfs:Literal "{value}"^^{datatype} ] .  # optional
```

- An attribute has either `rdfs:range` (enum-typed) or `cims:dataType`, not both.
- The prefix of an attribute can differ from the prefix of its class.
- An existing attribute or association keeps its IRI until its prefix, label or class changes. An IRI without a `{classLabel}.` part, such as `dcterms:title`, does not depend on the class.
- The multiplicity is usually `M:0..1` (optional) or `M:1..1` (required).
- Whether new fixed and default values are written as blank nodes: `attributes.newValuesBlankNode` in [Configuration](/admin-guide/configuration).

### Association

An association is two association ends, one per direction:

```turtle
pre:{classLabel}.{label}          rdf:type              rdf:Property ;                 # required
                                  rdfs:label            "{label}"@en ;                 # required, the target label by default
                                  rdfs:domain           {classIRI} ;                   # required
                                  rdfs:range            {targetIRI} ;                  # required
                                  rdfs:comment          "{comment}"^^{format} ;        # optional
                                  cims:AssociationUsed  "Yes" | "No" ;                 # required
                                  cims:inverseRoleName  pre:{targetLabel}.{inverseLabel} ;  # required
                                  cims:multiplicity     cims:M:{min}..{max} .          # required

pre:{targetLabel}.{inverseLabel}  rdf:type              rdf:Property ;                 # required
                                  rdfs:label            "{inverseLabel}"@en ;          # required, the class label by default
                                  rdfs:domain           {targetIRI} ;                  # required
                                  rdfs:range            {classIRI} ;                   # required
                                  rdfs:comment          "{inverseComment}"^^{format} ; # optional
                                  cims:AssociationUsed  "Yes" | "No" ;                 # required
                                  cims:inverseRoleName  pre:{classLabel}.{label} ;     # required
                                  cims:multiplicity     cims:M:{min}..{max} .          # required
```

- The prefix of an association end can differ from the prefixes of its domain and range.

### Enum entry

```turtle
pre:{classLabel}.{enumEntryName}  rdf:type         {enumClassIRI} ;          # required
                                  rdfs:label       "{enumEntryName}"@en ;    # required
                                  rdfs:comment     "{comment}"^^{format} ;   # optional
                                  cims:stereotype  "enum" .                  # optional
```
