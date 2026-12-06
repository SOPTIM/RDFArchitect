---
title: Adding a Feature
---

# Adding a Feature

The path of a change from backend to frontend. Example: an endpoint that lists the abstract classes of a schema, rendered in italics in the navigation tree.

## 1. Use case

```java
// services/select/ListAbstractClassesUseCase.java
public interface ListAbstractClassesUseCase {
    List<ClassDTO> listAbstractClasses(GraphIdentifier graphIdentifier);
}
```

Rules for use cases and services: [Backend](/developer-guide/architecture/backend).

## 2. Service

Implement the use case in an existing service that uses the same ports and fits the topic (e.g. `services/select/QueryClassService`), or in a new one.

## 3. Controller endpoint

Add the endpoint, `GET .../abstract`, to the controller of its path tier, here `AllClassesRESTController` (`api/workspaces/{workspaceName}/schemas/{schemaName}/classes`). Keep it thin like the other endpoints there.

Annotation conventions: [REST API](/developer-guide/architecture/overview#rest-api).

## 4. Backend tests

Unit-test the service; add an integration test if routing or the DTO shape is not trivial: [Testing](/developer-guide/workflow/testing).

## 5. Contract and client

```bash
cd backend
mvn -B compile exec:java@export-openapi   # writes ../frontend/openapi.json, commit it
cd ../frontend
npm run api:generate                      # regenerates src/lib/api/generated
```

Details: [The generated API client](/developer-guide/setup#api-client).

## 6. Frontend

Call the generated function from a store in `lib/stores/` or directly from a component:

```javascript
const { data, error } = await listAbstractClasses({
    path: { workspaceName, schemaName },
});
```

For the navigation tree, add the flag to each class node in `routes/mainpage/packageNavigation/build-nav-object.js` and render it in `ClassEntry.svelte`. Patterns: [Frontend](/developer-guide/architecture/frontend).

## 7. Frontend tests and manual check

- Vitest tests for new logic in `lib/`.
- Check the feature in the UI, with a running Fuseki if it touches snapshots.

## 8. Pull request

- Squash commit format and checklist: [`CONTRIBUTING.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/CONTRIBUTING.md).
- Changelog: [Releases](/developer-guide/workflow/releases#changelog).
- Update the documentation and affected [screenshots](/developer-guide/workflow/screenshots) in the same PR.

## Typical cases

- **UI bug:** usually only `frontend/src/`. Add a Vitest test if the bug is in plain logic.
- **New field on a class, attribute or association:** touches every layer, see [Frontend](/developer-guide/architecture/frontend#reactive-models). Keep it in one PR.
- **SHACL generation:** backend only, see [SHACL Generation](/developer-guide/internals/shacl-generation).
- **New migration pattern:** see [Migration](/developer-guide/internals/migration).
- **Validation check:** see [Validation](/developer-guide/internals/validation).
- **Workspace file content:** see [Workspace File](/developer-guide/internals/workspace-file).
- **Documentation:** pages live in `docs/`, see [`docs/README.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/docs/README.md).
