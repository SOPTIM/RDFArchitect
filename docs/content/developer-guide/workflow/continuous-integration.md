---
title: Continuous Integration
---

# Continuous Integration

The GitHub Actions workflows in `.github/workflows/` and what they check. Release-only workflows: [Releases](/developer-guide/workflow/releases).

## Workflows {#workflows}

| Workflow | File | Runs on |
| --- | --- | --- |
| Backend CI | `backend-ci.yml` | pushes to `main`, tags `vX.Y.Z`, every PR |
| Frontend CI | `frontend-ci.yml` | every push, tags `vX.Y.Z`, every PR |
| Desktop App | `desktop.yml` | tags `vX.Y.Z`; pushes to `main` and PRs that change the desktop packaging, `backend/pom.xml` or the desktop-only backend code; manual |
| Deploy Docs | `deploy-docs.yml` | pushes and PRs to `main` that change `docs/`; manual |
| Publish Test Images | `publish-test-images.yml` | manual |
| Update Changelog | `update-changelog.yml` | manual, before a release |
| Desktop Windows Installer | `desktop-windows-installer.yml` | manual, during a release |

All Java jobs use Temurin 25, all Node.js jobs Node.js 26. `.github/scripts/resolve_version.sh` sets the version of every build: [Version numbers](/developer-guide/workflow/releases#version-numbers).

Maven Central rate-limits the IP addresses shared by GitHub-hosted runners. Maven on the runners uses `.github/maven-settings.xml` as global settings to download dependencies and plugins from Google's mirror of Maven Central, with six retries on Maven 3.9 and 4.

**Backend CI** runs lint, unit and integration tests, the [OpenAPI drift check](#openapi-drift-check) and the third-party license check. On `main` and tags it pushes the backend image to GHCR.

Every Maven build of the backend fails in the `validate` phase when a test library (JUnit, Mockito, AssertJ, the Spring test modules and others) is in a scope other than `test`, because it would end up in the application jar. The rule is the enforcer execution `ban-test-libraries` in `backend/pom.xml`.

**Frontend CI** generates the API client, then runs `npm run test`, `npm run lint` (includes the third-party license check) and `npm run build`. On `main` and tags it pushes the frontend image to GHCR.

Image tags: [Releases](/developer-guide/workflow/releases#docker-images).

**Desktop App** runs `desktop/build.sh` ([Desktop App](/developer-guide/architecture/desktop-app#building)) on one runner per platform: `windows-x64`, `mac-arm64`, `mac-x64`, `linux-x64`.

- Each job builds the portable archive and the installer, then starts the app with `desktop/smoke-test.sh`. On tags, Windows builds no `.msi`; it is built after signing.
- The results are uploaded as artifacts `desktop-<platform>`, also when the installer or the smoke test fails.
- On tags, a further job creates the draft release: [Releases](/developer-guide/workflow/releases).

**Deploy Docs** builds the documentation site; it fails on broken links and anchors. A push to `main` or a manual run also deploys to GitHub Pages.

**Publish Test Images** pushes both images of the selected branch with the tag `test`.

## OpenAPI drift check {#openapi-drift-check}

Backend CI regenerates `frontend/openapi.json` and fails if it differs from the committed file. Fix: [The generated API client](/developer-guide/setup#api-client).

## Renovate {#renovate}

Renovate opens dependency update PRs, configured in `.github/renovate.json`.

For a PR from a `renovate/` branch of this repository, Backend CI and Frontend CI regenerate `LICENSES-THIRD-PARTY.md` and commit it to the PR branch as `github-actions[bot]`. For your own dependency changes, regenerate the files yourself: [Third-party licenses](/developer-guide/workflow/code-style#third-party-licenses).
