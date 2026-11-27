---
title: Schema Comparison
---

# Schema Comparison

How two schemas are compared, and how the migration wizard detects renamed, moved, split and merged elements. User view: [Comparing Schemas](/user-guide/comparing-schemas).

Two layers:

1. **Triple diff**, `services/compare/TripleChangeAnalyser`: which triples differ. Used by the compare view and the migration.
2. **Semantic diff**, `services/schemamigration/SemanticChangeAnalyser`: what the changes mean, plus rename and move detection. Used only by the [migration wizard](/developer-guide/internals/migration).

## Triple diff

Entry point: `SchemaComparisonService`, three overloads of `compareSchemas`:

| Endpoint | Compares |
| --- | --- |
| `GET api/workspaces/{workspaceName}/schemas/{schemaName}/compare?otherWorkspace=&otherSchema=` | two schemas, also from different workspaces |
| `POST api/workspaces/{workspaceName}/schemas/{schemaName}/compare`, part `file` | a schema with an uploaded file |
| `POST api/compare`, parts `fileA`, `fileB` | two uploaded files |

Schemas from different workspaces are deep-copied first: a thread may hold a transaction on only one workspace.

`TripleChangeAnalyser.compareGraphs` returns a tree: package -> class -> attributes, associations, enum entries -> `TriplePropertyChange` (predicate, from, to). Unchanged parts are left out.

- Resources are matched by IRI only, so a renamed class is one deleted and one added class.
- Classes are grouped by `cims:belongsToCategory` in either schema, so a class whose package changed appears in both. Classes without a package go into a package labelled `default`. A package that neither schema declares as `cims:ClassCategory` is marked `external`.
- Attributes and associations belong to the class that is their `rdfs:domain` in either schema. Attributes need the `attribute` stereotype, associations `cims:AssociationUsed`, enum entries the class as `rdf:type`. Other properties are skipped.
- Associations are compared in one direction; the inverse end at its own class.
- Labels are IRI local names. Attributes and enum entries drop the `Class.` part, so their IRIs must contain a `.`. Associations keep it.
- `rdfa:uuid` is ignored.
- `rdfs:comment` is compared after trimming, with language and datatype.
- `cims:stereotype` is compared as a set. For every other predicate only one value per resource is compared.

`compareGraphsDisregardingPackages` returns the class changes without packages, for the migration.

## Semantic diff

`SemanticChangeAnalyser.getSemanticChanges` maps each class change to a `SemanticClassChange` with attribute, association and enum entry children.

- Resource change type (`SemanticResourceChangeType`): `ADD` if `rdf:type` appeared, `DELETE` if it disappeared, `CHANGE` if it is untouched. A replaced `rdf:type` gives `null`, which rename detection does not handle.
- Field changes: `SemanticFieldChangeTypeMapper` maps each predicate to a `SemanticFieldChangeType`, per kind of resource, e.g. a removed `concrete` stereotype to `MADE_ABSTRACT`.
- Dropped: predicates without a mapping, and multiplicities that only changed their notation. An attribute or association left without changes disappears from the diff.

## Rename and move detection

All in `services/schemamigration/renamings/`. Detection only proposes; the user confirms every mapping in the wizard.

### Classes

`RenameDetector.detectClassRenames` pairs deleted with added classes, 1:1 only.

### Properties and enum entries

`PropertyMappingService.getPropertyMappings` runs `RenameDetector.detectPropertyMappings` per class, separately for attributes, associations and enum entries.

- Candidates: deleted properties of the class against added properties of the class and of changed classes above and below it in the updated schema (`PropertyMappingUtilities.findPotentialProperties`).
- Resulting `MappingType`:

| Type | Detected when |
| --- | --- |
| `SPLIT` | two or more added candidates have the label of a deleted one, and that label has fewer deletions than additions. Runs first and takes its candidates out. |
| `RENAME` | similarity match, same domain |
| `MOVE` | similarity match, other domain |
| `MERGE` | several `MOVE`s of one label point at the same new property, e.g. siblings losing it to their base class (`collapseMovesIntoMerges`) |
| `UNMAPPED` | no new element, e.g. the user removed the target |

- Detection runs only until a step is confirmed; going back shows the stored mappings.
- Edited mappings get their type from `computeMappingType` (`frontend/src/lib/utils/migrationUtils.js`). Keep it in line with the `ResourceMapping` constructors.

### Similarity

`RenameDetector.matchBySimilarity` takes, in order, for each deleted element the best unused added one with a score of at least `0.8`.

- Same label: score `1.0`. Association labels keep the class, so this rule, `SPLIT` and `MERGE` match associations of different classes only with equal local names.
- Otherwise `SimilarityCalculator`: `0.7 * label + 0.3 * structure`. Enum entries use the label score alone.
- Label score: cosine similarity of character bigrams.
- Structure score, averaged per kind:
  - class: superclass, stereotypes, share of property labels it kept
  - attribute: datatype, multiplicity, fixed value, default value
  - association: target class, multiplicity, association used
- Ties go to the candidate on the class of the deleted property.

### After confirmation

- Each confirmed mapping becomes one change object on the new domain, old IRIs in `oldIRI` and `additionalOldIRIs` (`RenameObjectBuilder`). A `SPLIT` gives one object per target.
- A class that loses the property gets a `REMOVED_VIA_MAPPING` copy, shown in the wizard and the report only.
- `RenameReclassifier` runs after the class and the property step. Field changes caused by a confirmed class rename get their rename variant: `SUPERCLASS_CHANGE` -> `SUPERCLASS_RENAME`, `TARGET_CHANGE` -> `TARGET_RENAME`, `DATATYPE_CHANGE` -> `DATATYPE_RENAME`. These variants produce no script block.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/`:

- `schemaComparison/SchemaComparisonServiceTest`
- `schemamigration/renamings/`: `RenameDetectorTest`, `SimilarityCalculatorTest`, `PropertyMappingServiceTest`, `RenameObjectBuilderTest`
