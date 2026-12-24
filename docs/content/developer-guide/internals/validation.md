---
title: Validation
---

# Validation

How schema and workspace validation run, how a finding is reported, and how to add a check. Constraints files are checked separately: [Constraints files](#constraints-files). User view: [Validation](/user-guide/validation).

## Two kinds of rules

| | Schema rules | Workspace rules |
| --- | --- | --- |
| Checks | one schema on its own | the schemas of a workspace together |
| Package | `services/validation/rule/` | `services/validation/workspace/rule/` |
| Interface | `ValidationRule` | `WorkspaceValidationRule` |
| Service | `SchemaValidationService` | `WorkspaceValidationService` |
| Input | a Jena `Model` and a `CGMESVersion` | `WorkspaceValidationContext` |

Both services take every Spring bean of their rule interface: a `@Component` is active, there is no registry.

Endpoints:

- `GET api/workspaces/{workspaceName}/schemas/{schemaName}/validate/{cgmesVersion}`: schema rules on a schema in a workspace
- `POST api/validate/{cgmesVersion}`: schema rules on an uploaded file
- `GET api/workspaces/{workspaceName}/validate-workspace`: workspace rules over all schemas
- `GET api/workspaces/{workspaceName}/schemas/{schemaName}/validate-workspace`: workspace rules, report limited to one schema

`cgmesVersion` is `V2_4_15` or `V3_0`. Only `ProfileHeaderValidationRule` uses it:

- 2.4.15: a `Package_FileHeaderProfile` or ENTSO-E version header
- 3.0: an `owl:Ontology` with `owl:versionIRI` and `dcat:keyword`, plus a note for each missing known header field

The migration wizard runs the schema rules on both schemas for the [migration report](/developer-guide/internals/migration#migration-report).

## Schema rules

| Rule | Checks |
| --- | --- |
| `ClassValidationRule` | label, namespace prefix, package (`cims:belongsToCategory`) |
| `PropertyValidationRule` | domain, multiplicity, datatype or range, association target exists |
| `PackageValidationRule` | label, namespace prefix |
| `ProfileHeaderValidationRule` | the profile header, per CGMES version |

A rule appends `ValidationIssueDTO`s with a severity (`ERROR`, `WARNING`, `INFO`) and, where it has one, a resource URI. `ValidationRule` has default helpers for the label and namespace checks.

## Workspace rules

Each rule has:

- `id()`: kebab-case, stable, groups the findings in the UI, e.g. `label-consistency`
- `label()`: shown in the UI, e.g. `Label`. It comes with every finding, so a new rule needs no frontend change.

### The index

`WorkspaceValidationContext.getIndex()` builds a `WorkspaceIndex` on first use, shared by all rules. It maps classes, attributes, associations and enum entries by URI to their `Occurrence`s (schema, resource, owning class). `sharedClasses()` and its siblings return only URIs found in more than one schema. In a run limited to one schema, only those that occur in it.

Schema headers and keywords also come from the context (`getHeader`, `getKeyword`), read once per schema.

### ConsistencyCheck

`ConsistencyCheck` answers the question most workspace rules ask: does every schema describe this URI the same way? A rule passes one or more aspects (signature function, severity, message) and the shared resources:

```java
ConsistencyCheck.<ICIMClass>of(this, context, issues)
        .aspect(ValidationSeverity.INFO, "Label differs between schemas.", LabelConsistencyRule::label)
        .run(index.sharedClasses());
```

- Signatures are compared with `equals`: return strings or sets of strings, never DTOs.
- An unreadable resource is reported and skipped. Broken data never stops a rule.

## How a finding is reported

Workspace rules report through `IssueCollector`:

- `report(rule, severity, resourceUri, message, occurrences)`: one finding, with one `IssueOccurrenceDTO` per schema involved and its value there (built by `context.getOccurrences()`).
- `reportUnreadable(...)`: once per rule, resource and schema.

Findings of kind `INFRASTRUCTURE` (severity `WARNING`) come from:

- `reportUnreadable`, called by rules and by `ConsistencyCheck`
- a rule that threw: the run goes on with the other rules
- resources the index could not read

A run limited to one schema keeps only findings with an occurrence in that schema or with none. Findings are sorted by severity, rule id and resource URI.

## Add a check

- Needs other schemas: workspace rule. Implement `WorkspaceValidationRule` as a `@Component` in `services/validation/workspace/rule/`, with a new `id()` and a short `label()`. Compare schemas with the index and `ConsistencyCheck`.
- Otherwise: schema rule. Implement `ValidationRule` as a `@Component` in `services/validation/rule/`, or extend the rule for that resource type.
- Add a test next to the existing ones.

## Constraints files {#constraints-files}

Constraints files are checked apart from schema and workspace rules, with their own endpoints and findings. The findings are shown on the constraints page only ([Problems](/user-guide/shacl#problems)).

- `GET api/workspaces/{workspaceName}/shacl/files/{fileId}/findings`: one file
- `GET api/workspaces/{workspaceName}/shacl/findings`: every file, ordered by name
- Service: `services/shacl/files/ConstraintsFileFindingsService`. Findings are computed on each request and not cached, because a file's findings depend on the other files.
- A file that does not parse gets no findings; its parse error is part of `ConstraintsFileDTO`.

A request reads the files, their parsed graphs and the schemas in one read transaction, and does the slow work after it, so that saves and schema edits wait only for the reading:

- A text that has not been parsed yet is parsed after the transaction, and the graph is kept for later checks (`WorkspaceTransaction.keepConstraintsGraph`).
- The schema index is built after the transaction, from copies of the schema graphs (`SchemaIndexCache.lookUp`, then `resolve`).

A parsed graph is shared, so the checks read it as a union with a new graph of borrowed declarations.

| Kind | Code | From |
| --- | --- | --- |
| `SHACL` | `SHACL_PARSE` | Jena `Shapes.parse`. Jena stops at the first problem, so at most one per file. Whatever Jena throws counts, also an exception for an invalid `sh:pattern` and the stack overflow of a path that refers to itself. The line is that of the first shape the message names, otherwise of the first named shape with the same problem when it is read alone. |
| `SHACL` | `PREFIX_CONFLICT` | Two files declare the same prefix on the same node with different namespaces (`PrefixDeclarations`). |
| `SCHEMA` | the `SparqlValidationCode` | `cimvocabcheck-core` `validateShacl` with all profiles of the workspace, at the library's severity (`WARN` becomes `WARNING`). |
| `SHACL`, `SCHEMA` | `CHECK_FAILED` | Another exception or stack overflow in a step, or a schema index that could not be built (then only the SPARQL syntax is checked). A warning; the other step still runs, and the other files are checked. |

- **Borrowed declarations:** the `sh:declare` triples of all other files of the workspace that parse, on a named node, with their `sh:prefix` and `sh:namespace`. A contested prefix is borrowed from neither file. Files are not matched by `owl:imports` or ontology IRI; Jena resolves `sh:prefixes/owl:imports*/sh:declare` on the file's graph and the borrowed triples together.
- **Not shown:** `CARDINALITY_INCOMPATIBLE_WITH_MULTIPLICITY`, `PROPERTY_MAY_BE_ABSENT` and `GRAPH_NOT_CONFIGURED`, because they depend on the profile a file applies to.
- **Positions:** embedded SPARQL positions are mapped by the library's `EmbeddedSourceMapper`, which looks for the query text. Shapes often share one query text, so only the statements of the shape that holds the query are searched: its `sh:sparql` node, or the nearest named shape above it. A shape can have several statements. Otherwise the line of the shape (`TurtleSubjectLines`), otherwise none.
- **Schema index:** `SchemaIndexCache` builds it with `CgmesSchemaLoader.indexFromGraphs` from copies of the schema graphs, once per workspace and set of schema version ids (`GraphContext.getRdfGraphVersionId`). Saving a constraints file keeps it. The cache holds the indexes of the 8 most recently checked workspaces and drops the least recently used one, because workspaces and sessions end without notice. If no schema is a CIM profile, `SparqlValidationApi.checkShaclSyntaxOnly` runs instead and `schemasChecked` is `false`. The loader leaves out schemas that are not CIM profiles, and header profiles; `skippedSchemas` names them, because their terms are reported as unknown.
- Identical findings are collapsed: the library reports one problem once per shape that has it, and anonymous shapes report at the line of the named shape that holds them. Findings are ordered by line; those without a line come last.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/validation/`:

- schema rules: one test per resource type, base class `SchemaValidationTestBase`
- workspace rules, in `workspace/`: one `*RuleTest` per rule, base class `WorkspaceValidationTestBase`; `CgmesWorkspaceValidationTest` runs the official profiles
- Markdown output: `MarkdownConversionTest`

Constraints files: `ConstraintsFileFindingsServiceTest` and `SchemaIndexCacheTest` in `services/shacl/files/`, with synthetic files and schemas.
