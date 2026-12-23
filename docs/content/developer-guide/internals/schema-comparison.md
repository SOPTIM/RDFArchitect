---
title: Schema Comparison
---

# Schema Comparison

How two schemas are compared triple by triple. User view: [Comparing Schemas](/user-guide/comparing-schemas).

The result is used by the compare view and is the input of the migration wizard, which interprets it further: [Migration](/developer-guide/internals/migration#change-detection).

## Endpoints

Entry point: `SchemaComparisonService`, three overloads of `compareSchemas`:

| Endpoint | Compares |
| --- | --- |
| `GET api/workspaces/{workspaceName}/schemas/{schemaName}/compare?otherWorkspace=&otherSchema=` | two schemas, also from different workspaces |
| `POST api/workspaces/{workspaceName}/schemas/{schemaName}/compare`, part `file` | a schema with an uploaded file |
| `POST api/compare`, parts `fileA`, `fileB` | two uploaded files |

Schemas from different workspaces are deep-copied first: a thread may hold a transaction on only one workspace.

## Triple diff

`services/compare/TripleChangeAnalyser.compareGraphs` returns a tree: package -> class -> attributes, associations, enum entries -> `TriplePropertyChange` (predicate, from, to). Unchanged parts are left out.

- Resources are matched by IRI only, so a renamed class is one deleted and one added class.
- Classes are grouped by `cims:belongsToCategory` in either schema, so a class whose package changed appears in both. Classes without a package go into a package labelled `default`. A package that neither schema declares as `cims:ClassCategory` is marked `external`.
- Attributes and associations belong to the class that is their `rdfs:domain` in either schema. Attributes need the `attribute` stereotype, associations `cims:AssociationUsed`, enum entries the class as `rdf:type`. Other properties are skipped. A property with only `schema:domainIncludes` belongs to its [derived domain](/developer-guide/mappings/vocabulary#derived-domain), in files and in stored schemas.
- Associations are compared in one direction; the inverse end at its own class.
- Labels are IRI local names. Attributes and enum entries drop the `Class.` part. IRIs of enum entries must contain a `.`. Associations keep the part.
- UUIDs and derived domains (`DerivedDomainUtils.isInternal`) are ignored.
- Comparison and migration trim `rdfs:comment` values and compare `rdf:XMLLiteral` values as `xsd:string`. The comparison includes the literal XML markup and preserves other datatypes. The change objects carry these comparison values so that confirmed renames use the same rules.
- `GraphWithContext` removes language tags from comments when loading a schema into a workspace. Files uploaded directly for comparison or migration retain their tags, which participate in the comparison.
- `cims:stereotype` and `schema:domainIncludes` are compared as sets. For every other predicate only one value per resource is compared, the first in alphabetical order.

`compareGraphsDisregardingPackages` returns the class changes without packages, for the migration.

## Tests

`backend/src/test/java/org/rdfarchitect/services/schemaComparison/SchemaComparisonServiceTest`
