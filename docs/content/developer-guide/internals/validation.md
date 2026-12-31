---
title: Validation
---

# Validation

How schema and workspace validation run, how a finding is reported, and how to add a check. User view: [Validation](/user-guide/validation).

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
- `GET api/workspaces/{workspaceName}/schemas/{schemaName}/validate-namespace-prefixes`: the namespace prefix rule alone, for one schema

`cgmesVersion` is `V2_4_15` or `V3_0`. Only `ProfileHeaderValidationRule` uses it:

- 2.4.15: a `Package_FileHeaderProfile` or ENTSO-E version header
- 3.0: an `owl:Ontology` with `owl:versionIRI` and `dcat:keyword`, plus a note for each missing known header field

The migration wizard runs the schema rules on both schemas for the [migration report](/developer-guide/internals/migration#migration-report).

The schema export dialog runs the schema rules on the schema it is about to export and shows the findings inline. It picks the CGMES version from the profile header: an `owl:Ontology` means 3.0, its absence 2.4.15.

With RDF/XML selected it also calls `GET api/workspaces/{workspaceName}/schemas/{schemaName}/validate-namespace-prefixes` and shows those findings in the same list. That endpoint runs `NamespaceWithoutPrefixRule` on the one schema (`findingsForSchema`), without the other workspace rules and without loading the other profiles, so the id, label, severity and message are the ones the workspace report uses. The findings carry no occurrences, since they are all about the schema that was asked for.

The two calls are keyed apart in `frontend/src/routes/SchemaValidationHint.svelte`: the schema rules on the schema and the CGMES version, the namespace check on the schema and the format. Changing the media type therefore does not validate the schema again.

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

## Tests

In `backend/src/test/java/org/rdfarchitect/services/validation/`:

- schema rules: one test per resource type, base class `SchemaValidationTestBase`
- workspace rules, in `workspace/`: one `*RuleTest` per rule, base class `WorkspaceValidationTestBase`; `CgmesWorkspaceValidationTest` runs the official profiles
- Markdown output: `MarkdownConversionTest`
