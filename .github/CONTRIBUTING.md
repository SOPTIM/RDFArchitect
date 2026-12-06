# Contributing to RDFArchitect

Thank you for your interest in contributing to RDFArchitect.

## Before You Start

- Read the [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- For security issues, do not open public issues. Follow [SECURITY.md](SECURITY.md).
- For usage and support channels, see [SUPPORT.md](SUPPORT.md).

## Development Setup

The [developer guide](https://rdfarchitect.soptim.de/developer-guide/setup) describes the toolchain, running the backend and frontend from source, the generated API client and the [repository layout](https://rdfarchitect.soptim.de/developer-guide/architecture/overview).

## Branching and Pull Requests

- Create focused branches from `main`.
- Keep changes scoped and reviewable.
- Open a pull request using `.github/pull_request_template.md`.
- Pull requests are merged via squash commits.
- Ensure your PR description explains:
  - What changed
  - Why it changed
  - How it was tested

## Required Checks Before Opening a PR

Run the backend and frontend checks described in [Testing](https://rdfarchitect.soptim.de/developer-guide/workflow/testing) and [Code Style](https://rdfarchitect.soptim.de/developer-guide/workflow/code-style) before opening or updating a PR. The same checks run in [CI](https://rdfarchitect.soptim.de/developer-guide/workflow/continuous-integration) and must pass. [Code Style](https://rdfarchitect.soptim.de/developer-guide/workflow/code-style) also describes the pre-commit hooks.

## Code Quality Expectations

- Follow existing code style and naming conventions.
- Add or update tests for behavior changes.
- Keep public behavior and API changes documented.
- Avoid unrelated refactors in feature/fix PRs.

## Developer Certificate of Origin (DCO)

External contributors must sign off every commit with a DCO sign-off.
Add `-s` to your commit command:

```bash
git commit -s -m "feat: my change"
```

This appends a `Signed-off-by: Your Name <email@example.com>` to the commit message, certifying
that you wrote the change and have the right to submit it under the project license (see [DCO](../DCO)).

For amended or rebased commits, use `git commit --amend -s` or `git rebase --signoff`.

## Licensing and Headers

- This repository is Apache-2.0 licensed.
- License headers and third-party license files: see [Code Style](https://rdfarchitect.soptim.de/developer-guide/workflow/code-style).

## Squash Commit Format

Squash commit titles should follow this format:

```text
<type>[optional scope][!]: <description> (#<pr>, RDFA-<id>, GH-<issue>)
```

Examples:

```text
feat(editor): add class filter (#123, RDFA-456, GH-78)
fix(api)!: change namespace validation rules (#124, RDFA-457, GH-79)
```

Notes:

- `type` should be `feat` or `fix` for product-facing changes whenever possible.
- `#<pr>`, `RDFA-<id>`, and `GH-<issue>` are optional, but should be included in squash commits if available.
- Keep the description short, action-oriented, and specific.

## Breaking Changes

- Mark every change that breaks the [public API](https://rdfarchitect.soptim.de/reference/public-api) with `!` in the commit header (`feat!:` or `feat(scope)!:`). Changes to internal REST operations are not breaking.
- Only commits with `!` in the header are listed under Breaking Changes in the changelog.
- A `BREAKING CHANGE:` footer may add details.

## Changelog

- `CHANGELOG.md` is generated from the squash commit titles by the `Update Changelog` workflow when a release is prepared. Do not edit it by hand.
- Release versions are derived from git tags (`vX.Y.Z`).

## Contributor Checklist

- Keep branch changes scoped to one topic.
- Ensure the squash commit title follows the required format.
- Try to use conventional commits in the feature branch to make squash commit writing easier.
- Mark breaking changes with `!` or `BREAKING CHANGE:`.
- Run required checks locally before opening/updating the PR.

## Review Process

- Maintainers may request changes before merge.
- PRs should be rebased/updated to resolve conflicts.
- Merges happen after approval and passing CI.
