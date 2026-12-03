---
title: CI, Releases, and Docker Images
sidebar_position: 12
---

# CI, Releases, and Docker Images

## Workflows

Two GitHub Actions workflows run on every push and PR:

- **`.github/workflows/backend-ci.yml`** — checkout, setup Java 25, resolve version, lint (`mvn -B -Plint -DskipTests verify`), unit tests (`mvn -B test`), integration tests (`mvn -B verify`), third-party license consistency check, build & push Docker image (only on `main` and tags).
- **`.github/workflows/frontend-ci.yml`** — checkout, setup Node 24, install, lint, test, build, third-party license check, build & push Docker image (only on `main` and tags).

Every Maven build of the backend fails in the `validate` phase when a test library (JUnit, Mockito, AssertJ, the Spring test modules and others) is in a scope other than `test`, because it would end up in the application jar. The rule is the enforcer execution `ban-test-libraries` in `backend/pom.xml`.

A third workflow, **`publish-test-images.yml`**, builds preview images for PRs from trusted contributors.

**`.github/workflows/desktop.yml`** builds the [desktop app](./desktop-app):

- It runs for release tags, and for pushes to `main` and pull requests that change the desktop packaging, `backend/pom.xml` or the desktop-only backend code.
- It builds the frontend once, then the app in one job per platform: Windows x64, macOS arm64 and x64, Linux x64. jpackage only builds for the system it runs on.
- Each job builds the portable archive and the installer, then starts the app with `desktop/smoke-test.sh`. For a release tag, Windows builds no installer (see [Signing the Windows downloads](#signing-the-windows-downloads)).
- Each job uploads what it built as a workflow artifact, also when the installer or the smoke test fails.

## Releases

Releases are tag-driven:

1. Run the **`Update Changelog`** workflow (`.github/workflows/update-changelog.yml`) with the new version and merge the PR it opens. It generates the `## [X.Y.Z] - YYYY-MM-DD` section of `CHANGELOG.md` from the squash commit titles since the last tag.
2. Push a tag of the form `vX.Y.Z` on `main`:

   ```bash
   git fetch origin
   git tag vX.Y.Z origin/main
   git push origin vX.Y.Z
   ```

   Do not create the release on GitHub's release page. That publishes it together with the tag, before it holds any download, and step 4 then fails.
3. CI builds and publishes Docker images tagged `X.Y.Z`, `X.Y`, and `X` (with `X` suppressed for `0.x.y`) plus `latest` on the default branch.
4. **Desktop App** creates a draft release `X.Y.Z`:
   - Its notes are the tag's section of the changelog.
   - It holds the portable archives of every platform and the macOS and Linux installers.
   - Only people with write access to the repository see it.
   - A run again for the tag attaches only the downloads the draft does not hold yet, so signed downloads stay. To replace a download, delete it from the draft first.
   - The workflow fails when the release is published already.
5. Sign the Windows downloads, as described below.
6. Check the draft release (its notes and the eight downloads listed below) and publish it by hand: **Edit → Publish release**, or `gh release edit vX.Y.Z --repo SOPTIM/RDFArchitect --draft=false`.

### Signing the Windows downloads

The two Windows downloads have to be signed before the release is published:

- A release tag builds no `.msi`. The `.msi` is built from the signed portable archive, so that the program it installs is signed as well.
- Set the repository variable `WINDOWS_SIGNER` (e.g. `SOPTIM AG`) before the first release. Without it, the installer workflow accepts any valid signature.
- The steps use the [GitHub CLI](https://cli.github.com/). The release page works as well: **Edit** on the draft, delete the old file, add the new one.

1. Download the portable archive from the draft:

   ```bash
   gh release download vX.Y.Z --repo SOPTIM/RDFArchitect --pattern "*-windows-x64.zip"
   ```

2. Unpack it, sign `RDFArchitect\RDFArchitect.exe`, and pack the `RDFArchitect` folder into an archive of the same name again, for example with `tar -a -c -f RDFArchitect-X.Y.Z-windows-x64.zip RDFArchitect` (`tar` is part of Windows 10 and later) or **Send to → Compressed (zipped) folder**.

3. Replace the unsigned archive in the draft with the signed one:

   ```bash
   gh release upload vX.Y.Z RDFArchitect-X.Y.Z-windows-x64.zip --clobber --repo SOPTIM/RDFArchitect
   ```

4. Build the installer from it: run **Actions → Desktop Windows Installer** with the tag, or

   ```bash
   gh workflow run desktop-windows-installer.yml --repo SOPTIM/RDFArchitect -f tag=vX.Y.Z
   ```

   The workflow:
   - refuses a tag that is not `vX.Y.Z`, a published release, and a draft that holds an `.msi` already,
   - refuses an archive whose `RDFArchitect.exe` is not validly signed, or not signed by the organization (`O=`) in `WINDOWS_SIGNER`,
   - builds the `.msi`, checks the program inside it again, and attaches `RDFArchitect-X.Y.Z-windows-x64.msi` to the draft.

   Its `allow-unsigned` input is only for trying the workflow. To build the `.msi` again, delete it from the draft first.

5. Download the `.msi`, sign it, and replace it in the draft the same way:

   ```bash
   gh release download vX.Y.Z --repo SOPTIM/RDFArchitect --pattern "*-windows-x64.msi"
   # sign RDFArchitect-X.Y.Z-windows-x64.msi
   gh release upload vX.Y.Z RDFArchitect-X.Y.Z-windows-x64.msi --clobber --repo SOPTIM/RDFArchitect
   ```

A finished release holds, for `X.Y.Z`: `RDFArchitect-X.Y.Z-windows-x64.zip` and `.msi` (both signed), `RDFArchitect-X.Y.Z-mac-arm64.zip` and `.dmg`, `RDFArchitect-X.Y.Z-mac-x64.zip` and `.dmg`, and `RDFArchitect-X.Y.Z-linux-x64.tar.gz` and `.deb`.

The macOS downloads are not signed.

## Docker images

Images are published to **GHCR**:

- `ghcr.io/soptim/rdfarchitect-backend`
- `ghcr.io/soptim/rdfarchitect-frontend`

The compose file in `docker/` builds them locally; you can substitute the published images by changing `build:` to `image:`.
