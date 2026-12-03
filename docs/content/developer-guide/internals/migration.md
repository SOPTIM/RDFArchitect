---
title: Migration
---

# Migration

How the migration wizard detects changes, builds its SPARQL UPDATE script and report, and how to extend it. User view: [Migration](/user-guide/migration). The input is the triple diff from [Schema Comparison](/developer-guide/internals/schema-comparison).

## Wizard state

Wizard state: one `SchemaMigrationContext` per session, held by `context/MigrationSessionStore`.

- Each step stores its result in the context (table below). Going back to a step reads the stored result instead of computing it again, so detection only runs until a step is confirmed.
- Submitting **Review Default Values** again discards the edits from **Review Changes**.

## Wizard services

One service per step. Services do not call each other; they share only the context.

| Step in the UI | Endpoint (`/api/migrations/...`) | Service | Reads -> writes |
| --- | --- | --- | --- |
| Select Schemas | `context` | `MigrationContextService` | both schemas -> `tripleDiff`, `semanticDiff` |
| Validate Schemas | none: the schema validation (`api/workspaces/.../validate/{cgmesVersion}` or `api/validate/{cgmesVersion}` for an uploaded file) | `validation/SchemaValidationService` | each schema -> validation report shown in the step, not stored in the context |
| Review Class Renames | `class-renamings` | `renamings/ClassMappingService` | `semanticDiff` -> `diffAfterClassConfirm` |
| Review Property Mappings | `property-mappings` | `renamings/PropertyMappingService` | `diffAfterClassConfirm` -> `diffAfterPropertyConfirm` |
| Review Default Values | `default-values` | `defaults/DefaultValuesService` | `diffAfterPropertyConfirm` -> `diffAfterDefaultValueConfirm` |
| Review Changes | `changes` | `MigrationChangesService` | `diffAfterDefaultValueConfirm`, replaced by the user's edits |
| Generate Artifacts | `export`, `report` | `artifacts/MigrationArtifactsService` | `diffAfterDefaultValueConfirm` -> script, report |

Schemas from a workspace are deep-copied, so later edits do not affect the migration.

## Change detection

### Semantic diff

`SemanticChangeAnalyser.getSemanticChanges` maps each class change of the triple diff (`compareGraphsDisregardingPackages`) to a `SemanticClassChange` with attribute, association and enum entry children.

- Resource change type (`SemanticResourceChangeType`): `ADD` if `rdf:type` appeared, `DELETE` if it disappeared, `CHANGE` if it is untouched. A replaced `rdf:type` gives `null`, which rename detection does not handle.
- Field changes: `SemanticFieldChangeTypeMapper` maps each predicate to a `SemanticFieldChangeType`, per kind of resource, e.g. a removed `concrete` stereotype to `MADE_ABSTRACT`.
- Dropped: predicates without a mapping, and multiplicities that only changed their notation. An attribute or association left without changes disappears from the diff.

### Rename and move detection

All in `services/schemamigration/renamings/`. Detection only proposes; the user confirms every mapping in the wizard.

**Classes.** `RenameDetector.detectClassRenames` pairs deleted with added classes, 1:1 only.

**Properties and enum entries.** `PropertyMappingService.getPropertyMappings` runs `RenameDetector.detectPropertyMappings` per class, separately for attributes, associations and enum entries.

- Candidates: deleted properties of the class against added properties of the class and of changed classes above and below it in the updated schema (`PropertyMappingUtilities.findPotentialProperties`).
- Resulting `MappingType`:

| Type | Detected when |
| --- | --- |
| `SPLIT` | two or more added candidates have the label of a deleted one, and that label has fewer deletions than additions. Runs first and takes its candidates out. |
| `RENAME` | similarity match, same domain |
| `MOVE` | similarity match, other domain |
| `MERGE` | several `MOVE`s of one label point at the same new property, e.g. siblings losing it to their base class (`collapseMovesIntoMerges`) |
| `UNMAPPED` | no new element, e.g. the user removed the target |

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
- The weights and the threshold are estimates, not values tuned on real schema versions.

### After confirmation

- Each confirmed mapping becomes one change object on the new domain, old IRIs in `oldIRI` and `additionalOldIRIs` (`RenameObjectBuilder`). A `SPLIT` gives one object per target.
- A class that loses the property gets a `REMOVED_VIA_MAPPING` copy, shown in the wizard and the report only.
- `RenameReclassifier` runs after the class and the property step. Field changes caused by a confirmed class rename get their rename variant: `SUPERCLASS_CHANGE` -> `SUPERCLASS_RENAME`, `TARGET_CHANGE` -> `TARGET_RENAME`, `DATATYPE_CHANGE` -> `DATATYPE_RENAME`. These variants produce no script block.

## Default values step

`defaults/PropagatedChangeCalculator` copies `diffAfterPropertyConfirm` on every call and adds what follows from it:

- `InheritanceChangeHandler`: a changed superclass adds or removes inherited properties on deriving classes (`ADDED_FROM_INHERITANCE`, `DELETED_FROM_INHERITANCE`). Each property is listed once per class, also across a chain of changed superclasses.
- `CrossDomainPropertyPropagationHandler`: a moved, split or merged property changes what deriving classes of both domains inherit.

`DefaultValueAssigner` builds the input views, prefilled from `cims:isFixed`, else `cims:isDefault`.

## Migration script

`artifacts/MigrationScriptBuilder` -> `SparqlMigrationBuilder` picks the blocks and their order; `SparqlUpdateGenerator` fills the templates.

Templates are in `backend/src/main/resources/sparql-templates/migration/`, one per kind of change, loaded with `SparqlTemplateLoader.loadTemplate("migration/<name>")`.

Order and rules:

- Class order is not defined. Per class: the class block, then attributes, associations and enum entries. A block must not depend on blocks of other classes.
- Comments from **Review Changes** become `#` lines above their block.
- A class made abstract gets the same block as a deleted class (`class-deleted`).
- An added or newly inherited attribute gets a block only if it is required or the user chose **Init Optional** (`forceDefaultValue`).
- `association-added` is written for newly inherited associations and for the target instances of a moved or merged association, only if the user chose a target. `ADD`, `ASSOCIATION_USED_CHANGE` and `TARGET_CHANGE` write none. This is a known bug: `generateAddAssociationUpdate` looks up the class hierarchy of the user's mapping, which is SPARQL text and not a class, instead of the domain.
- `MOVE` and `MERGE` delete the old property from classes of the old domain's hierarchy that do not keep it, then rewrite the predicate. `SPLIT` writes its target blocks first, then the same deletes. For a renamed class, the delete is written for the old and the new IRI, because the class rename may have retyped the instances.
- A `SPLIT` is emitted once per group of siblings that share the old IRI, with one `property-split` block per instantiable class in each target's hierarchy.
- `property-split` moves the value, so with overlapping target hierarchies only the first block gets it.
- Blocks that write a value (`attribute-added`, datatype and fixed value changes) are skipped without a default value.
- No block: a datatype change the user marked as equivalent in **Review Default Values** (`dataTypesEquivalent`), `SUPERCLASS_RENAME`, `TARGET_RENAME`, `DATATYPE_RENAME`, `REMOVED_VIA_MAPPING`, and types without a case in `SparqlMigrationBuilder`.

## Migration report

`artifacts/MigrationReportBuilder` -> `MarkdownMigrationReportBuilder`, in a summary and a detailed variant. `MigrationArtifactsService` puts the validation reports of both schemas in front (`SchemaValidationReportToMarkdownService`, [Validation](/developer-guide/internals/validation)).

- `fieldChangeToSentence` turns field changes into sentences; a type without a case renders as an empty bullet.
- `ignorePrefixes` (**Select Schemas**) only changes the display. Prefix-only renames are hidden in **Review Class Renames** and **Review Property Mappings** (`isPrefixOnlyRename`, `filterRenameCandidates` in `migrationUtils.js`, still confirmed), and labelled **Changed** in **Review Changes** (`ResourceChangeCard.svelte`) and in the report (`applyPrefixRenameFilter`).
- A change that writes script blocks must also appear in the report.

## Extend the migration

`SemanticFieldChangeTypeMapper` covers the CIM predicates. Extensions are usually new kinds of detected changes, for example class splits and merges ([detection](#rename-and-move-detection) pairs classes 1:1 only).

1. Detect it: propose the mapping in `RenameDetector`. `ResourceMapping` has constructors for 1:n and n:1 mappings that set `SPLIT` or `MERGE`.
2. Apply the confirmation: turn confirmed mappings into change objects in the step's service (`ClassMappingService`, `PropertyMappingService`) with `RenameObjectBuilder`. Extend `RenameReclassifier` if field changes of other resources follow from it.
3. Show it: extend the step's DTOs and its view in `frontend/src/routes/migrate/steps/`, and keep `computeMappingType` in line with the `ResourceMapping` constructors.
4. Migrate it: add a template under `sparql-templates/migration/`, a method in `SparqlUpdateGenerator` that fills it, and emit it from `SparqlMigrationBuilder` in the right place of the order. A new `SemanticResourceChangeType` also needs cases in its switches.
5. Report it: `formatChangeType` and `fieldChangeToSentence` in `MarkdownMigrationReportBuilder`, and a label in `ResourceChangeCard.svelte`.
6. Regenerate `frontend/openapi.json` and the API client if DTOs or enums changed.
7. Test it. Script changes that move data between classes should run against instance data, like `MovedPropertyMigrationTest`.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/schemamigration/`:

- `SchemaMigrationFlowTest`: all steps end to end
- `scriptgeneration/MovedPropertyMigrationTest`: runs the script on instance data
- `ChangeObjectTestBuilder`: change objects for tests
- `renamings/`: `RenameDetectorTest`, `SimilarityCalculatorTest`, `PropertyMappingServiceTest`, `RenameObjectBuilderTest`
- unit tests in `scriptgeneration/`, `defaults/` and `artifacts/`
