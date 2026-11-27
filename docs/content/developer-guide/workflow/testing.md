---
title: Testing
---

# Testing

How to run the tests, where they live, and what to check by hand before a PR. CI runs the same commands: [Continuous Integration](/developer-guide/workflow/continuous-integration).

## Backend

In `backend/`:

```bash
mvn -B test                              # unit tests (Surefire, *Test.java)
mvn -B verify                            # plus integration tests (Failsafe, *IT.java) and coverage
mvn -B test -Dtest=ClassName             # one test class
mvn -B test -Dtest=ClassName#methodName  # one test method
```

- Tests live in `src/test/java/`, in the package of the code they test. RDF fixtures sit next to them, e.g. `shacl/testdata/`.
- Tests that need workspaces use the in-memory database (`InMemoryDatabaseImpl`). Integration tests start Spring with `@SpringBootTest`.
- Good examples: `shacl/SHACLFromCIMGeneratorTest` and the conversion tests in `cim/data/`.

### Test data {#test-data}

- Realistic input comes from the public ENTSO-E profiles in the submodule `external/entsoe-application-profiles-library/`. Without the submodule, tests that read it fail. Cloning: [Setup](/developer-guide/setup).
- Otherwise use small synthetic fixtures.
- Never use internal or customer data, even as a starting point.
- The XMI reproduction tests (`XmiReproducesReleaseIT`, `XmiGraphReproducesReleaseIT`) also need Enterprise Architect exports in `external/cgmes-xmi/`, which are not in the repository. Without them they are skipped.

### Coverage

JaCoCo runs with `mvn -B verify` and writes `backend/target/site/jacoco/index.html`. There is no enforced threshold; new code should be covered at least as well as the code around it.

## Frontend

In `frontend/`, after `npm run api:generate` ([why](/developer-guide/setup#api-client)):

```bash
npm run test                                      # all tests (Vitest, jsdom)
npm run test -- tests/components/progressBar.test.js  # one file
npx vitest                                        # watch mode
```

- Tests live in `frontend/tests/`, mirroring `src/lib/` and `src/routes/`.
- `npm run build` also catches errors that tests and lint miss, e.g. a [stale API client](/developer-guide/setup#api-client).

## Test names

`<method>_<condition>_<expectedResult>` in camelCase:

- backend: `void listSchemaNames_emptyCollection_returnsEmptyList()`
- frontend: `test("listSchemaNames_emptyCollection_returnsEmptyList", ...)`

A bug fix comes with a regression test that fails without the fix.

## Before a PR

```bash
cd backend
mvn -B -Plint -DskipTests verify
mvn -B verify

cd ../frontend
npm run lint
npm run test
npm run build
```

Formatting and lint details: [Code Style](/developer-guide/workflow/code-style). The pre-commit hooks run most of this automatically.

## Manual checks

There are no end-to-end browser tests.

[`.github/FEATURE_CHECKLIST.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/FEATURE_CHECKLIST.md) lists the areas of the app to check by hand. Walk through those your change touches, and list them under **Testing Notes** in the PR.
