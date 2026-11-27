---
title: Migration
---

# Migration

How the migration wizard builds its SPARQL UPDATE script and report, and how to support a new kind of change. User view: [Migration](/user-guide/migration). How the changes are found: [Schema Comparison](/developer-guide/internals/schema-comparison).

## Wizard state

Wizard state: one `SchemaMigrationContext` per session, held by `context/MigrationSessionStore`.

- Submitting **Review Default Values** again discards the edits from **Review Changes**.
- Property mappings and default values are matched to classes by local name, so classes with the same local name collide.

## Wizard services

One service per step. Services do not call each other; they share only the context.

| Step in the UI | Endpoint (`/api/migrations/...`) | Service | Reads -> writes |
| --- | --- | --- | --- |
| Select Schemas | `context` | `MigrationContextService` | both schemas -> `tripleDiff`, `semanticDiff` |
| Review Class Renames | `class-renamings` | `renamings/ClassMappingService` | `semanticDiff` -> `diffAfterClassConfirm` |
| Review Property Mappings | `property-mappings` | `renamings/PropertyMappingService` | `diffAfterClassConfirm` -> `diffAfterPropertyConfirm` |
| Review Default Values | `default-values` | `defaults/DefaultValuesService` | `diffAfterPropertyConfirm` -> `diffAfterDefaultValueConfirm` |
| Review Changes | `changes` | `MigrationChangesService` | `diffAfterDefaultValueConfirm`, replaced by the user's edits |
| Generate Artifacts | `export`, `report` | `artifacts/MigrationArtifactsService` | `diffAfterDefaultValueConfirm` -> script, report |

Schemas from a workspace are deep-copied, so later edits do not affect the migration.

## Default values step

`defaults/PropagatedChangeCalculator` copies `diffAfterPropertyConfirm` on every call and adds what follows from it:

- `InheritanceChangeHandler`: a changed superclass adds or removes inherited properties on deriving classes (`ADDED_FROM_INHERITANCE`, `DELETED_FROM_INHERITANCE`). Each property is listed once per class, also across a chain of changed superclasses.
- `CrossDomainPropertyPropagationHandler`: a moved, split or merged property changes what deriving classes of both domains inherit.

`DefaultValueAssigner` builds the input views, prefilled from `cims:isFixed`, else `cims:isDefault`.

## Migration script

`artifacts/MigrationScriptBuilder` -> `SparqlMigrationBuilder` picks the blocks and their order; `SparqlUpdateGenerator` fills the templates.

Templates are in `backend/src/main/resources/sparql-templates/migration/`, loaded with `SparqlTemplateLoader.loadTemplate("migration/<name>")`:

| Template | Used for |
| --- | --- |
| `class-renamed` | class `RENAME` |
| `class-deleted` | class `DELETE`, class made abstract |
| `attribute-added` | added, newly required or newly inherited attribute, or target instances of a moved or merged attribute; only if required or forced |
| `association-added` | newly inherited association, or target instances of a moved or merged association; only if the user chose a target. `ADD`, `ASSOCIATION_USED_CHANGE` and `TARGET_CHANGE` write none: `generateAddAssociationUpdate` takes the hierarchy of the user's mapping instead of the domain. |
| `attribute-renamed`, `association-renamed` | `RENAME`, and the rewrite part of `MOVE` and `MERGE` |
| `enum-entry-renamed` | every enum entry mapping, including `SPLIT` |
| `property-deleted` | `DELETE`, `DELETED_FROM_INHERITANCE` (one class), changed association target, classes losing a moved, merged or split property |
| `property-split` | `SPLIT`, one block per instantiable class in each target's hierarchy |
| `domain-renamed` | domain renamed with its class |
| `attribute-datatype-changed`, `attribute-enum-datatype-changed` | `DATATYPE_CHANGE` |
| `attribute-fixed-value-changed` | `FIXED_VALUE_CHANGE` |
| `enum-entry-deleted` | enum entry `DELETE`, replaced by the value chosen in **Review Default Values** |

Order and rules:

- Class order is not defined. Per class: the class block, then attributes, associations and enum entries. A block must not depend on blocks of other classes.
- Comments from **Review Changes** become `#` lines above their block.
- `MOVE` and `MERGE` delete the old property from classes of the old domain's hierarchy that do not keep it, then rewrite the predicate. `SPLIT` writes its target blocks first, then the same deletes. For a renamed class, the delete is written for the old and the new IRI, because the class rename may have retyped the instances.
- A `SPLIT` is emitted once per group of siblings that share the old IRI.
- `property-split` moves the value, so with overlapping target hierarchies only the first block gets it.
- Blocks that write a value (`attribute-added`, datatype and fixed value changes) are skipped without a default value.
- No block: a datatype change the user marked as equivalent in **Review Default Values** (`dataTypesEquivalent`), `SUPERCLASS_RENAME`, `TARGET_RENAME`, `DATATYPE_RENAME`, `REMOVED_VIA_MAPPING`, and types without a case in `SparqlMigrationBuilder`.

## Migration report

`artifacts/MigrationReportBuilder` -> `MarkdownMigrationReportBuilder`, in a summary and a detailed variant. `MigrationArtifactsService` puts the validation reports of both schemas in front (`SchemaValidationReportToMarkdownService`, [Validation](/developer-guide/internals/validation)).

- `fieldChangeToSentence` turns field changes into sentences; a type without a case renders as an empty bullet.
- `ignorePrefixes` (**Select Schemas**) only changes the display. Prefix-only renames are hidden in **Review Class Renames** and **Review Property Mappings** (`isPrefixOnlyRename`, `filterRenameCandidates` in `migrationUtils.js`, still confirmed), and labelled **Changed** in **Review Changes** (`ResourceChangeCard.svelte`) and in the report (`applyPrefixRenameFilter`).
- A change that writes script blocks must also appear in the report.

## Support a new kind of change

1. Detect it: map the predicate in `SemanticFieldChangeTypeMapper`, or add a `SemanticFieldChangeType` / `SemanticResourceChangeType`.
2. Add a template under `sparql-templates/migration/` and a method in `SparqlUpdateGenerator` that fills it.
3. Emit it from `SparqlMigrationBuilder`, in the right place of the order. A new `SemanticResourceChangeType` also needs cases in its switches and in `formatChangeType`.
4. If the user confirms or overrides it, extend that step's DTOs and its view in `frontend/src/routes/migrate/steps/`.
5. Add a case to `MarkdownMigrationReportBuilder.fieldChangeToSentence` and a label in `ResourceChangeCard.svelte`.
6. Regenerate `frontend/openapi.json` and the API client (the enums are part of the DTOs).
7. Test it. Script changes that move data between classes should run against instance data, like `MovedPropertyMigrationTest`.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/schemamigration/`:

- `SchemaMigrationFlowTest`: all steps end to end
- `scriptgeneration/MovedPropertyMigrationTest`: runs the script on instance data
- `ChangeObjectTestBuilder`: change objects for tests
- unit tests in `scriptgeneration/`, `defaults/`, `artifacts/` and `renamings/` ([Schema Comparison](/developer-guide/internals/schema-comparison#tests))
