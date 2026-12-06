---
title: Code Style
---

# Code Style

Formatters, linters, license headers and pre-commit hooks for the backend and the frontend. CI fails on any violation.

## Backend {#backend}

In `backend/`:

```bash
mvn -B com.mycila:license-maven-plugin:format   # add missing license headers
mvn -B spotless:apply                           # format
mvn -B -Plint -DskipTests verify                # check everything
```

| Tool | Checks | Config |
| --- | --- | --- |
| Spotless | google-java-format (AOSP style), import order, unused imports | `pom.xml` |
| Checkstyle | style rules beyond formatting, including tests | `config/checkstyle/` |
| SpotBugs | bug patterns, main code only | `config/spotbugs/exclude.xml` |
| Mycila license-maven-plugin | license header on every Java file | `src/license/` |

The `lint` profile adds Spotless, Checkstyle and SpotBugs to the build. The Mycila header check runs in every build.

## Frontend {#frontend}

In `frontend/`:

```bash
npm run format   # prettier --write, then eslint --fix
npm run lint     # prettier --check, eslint, third-party license check
```

Prettier formats, ESLint (`eslint.config.js`) lints, including import order.

### ESLint custom rules {#eslint}

The project's own rules are in `frontend/eslint-rules/`, registered as plugin `rdfa-order`:

| Rule | Applies to | Enforces |
| --- | --- | --- |
| `rdfa-order/copyright-header` | `.js`, `.ts`, `.css` | the license header |
| `rdfa-order/svelte-file-structure` | `.svelte` | the license header, then `<script>`, markup, `<style>` in this order |
| `rdfa-order/svelte-script-sections` | `.js`, `.ts`, `.svelte` | the order of statements inside scripts, see [`frontend/docs/script-structure.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/frontend/docs/script-structure.md) |

## License header {#license-header}

Every source file carries the Apache 2.0 header.

- Java: `mvn -B com.mycila:license-maven-plugin:format` in `backend/` adds it from `backend/src/license/header.txt`. `spotless:apply` does not.
- JavaScript, TypeScript, Svelte, CSS: `npm run format` in `frontend/` adds it.

## Third-party licenses {#third-party-licenses}

Each part has a generated `LICENSES-THIRD-PARTY.md`. Regenerate and commit it after changing dependencies:

| Part | After changing | Run | CI check |
| --- | --- | --- | --- |
| Backend | `backend/pom.xml` | `mvn -B org.codehaus.mojo:license-maven-plugin:add-third-party` in `backend/` | Backend CI diffs the file |
| Frontend | `frontend/package.json` | `npm run licenses:generate` in `frontend/` | `npm run lint` (`licenses:check`) |

For Renovate PRs, CI regenerates and commits both files itself: [Renovate](/developer-guide/workflow/continuous-integration#renovate).

## Pre-commit hooks {#pre-commit}

`.pre-commit-config.yaml` defines hooks for [pre-commit](https://pre-commit.com/). Install it, then once per clone:

```bash
pre-commit install
```

| Staged changes in | Hooks |
| --- | --- |
| `backend/` | `spotless:apply`, `-Plint -DskipTests verify`, `test`, `verify` |
| `frontend/` | `npm run format`, `npm run test`, `npm run lint` |

- The hooks call `mvn` and `npm` directly; both have to be on the `PATH`.
- They do not add license headers to Java files; run the Mycila `format` goal yourself.
- Changing `.pre-commit-config.yaml` triggers all hooks.
