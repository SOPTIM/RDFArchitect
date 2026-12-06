---
title: Releases
---

# Releases

Version numbers, breaking changes, the changelog, and how a release with Docker images and desktop downloads is made. The workflows involved: [Continuous Integration](/developer-guide/workflow/continuous-integration).

## Version numbers {#version-numbers}

Semantic Versioning, from git tags `vX.Y.Z`:

- **Patch:** bug fixes, internal changes, no change in behaviour.
- **Minor:** new features, backward-compatible changes to the public API.
- **Major:** breaking changes to the [public API](/reference/public-api).

Every build gets its version from `.github/scripts/resolve_version.sh`:

- on a tag: `X.Y.Z`
- after a tag: `X.Y.Z-<commits>-g<sha>`
- without a tag in the history: `0.0.0-SNAPSHOT`

## Breaking changes {#breaking-changes}

Only the [public API](/reference/public-api) counts. A change to an internal REST operation is never breaking, even if it removes the operation.

Breaking:

- removing a public REST operation, or changing its path, method or parameters incompatibly
- removing a field from a request or response DTO of a public operation
- changing the type or meaning of an existing field of a public operation
- a new required request parameter or field of a public operation
- changing a public URL, the session cookie, the session handshake, or the `.rdfa` format incompatibly
- renaming or removing a configuration property
- anything that needs existing custom SHACL or stored data (such as `.rdfa` files) to be migrated

Not breaking:

- a new public operation, or a new optional field in a public response
- a new optional request parameter with a sensible default
- any change to an internal REST operation

How to mark a breaking change in the commit: [`CONTRIBUTING.md`](https://github.com/SOPTIM/RDFArchitect/blob/main/.github/CONTRIBUTING.md#breaking-changes).

## Changelog {#changelog}

`CHANGELOG.md` is generated; never edit it by hand. The **Update Changelog** workflow builds it from the squash commit titles since the last tag (`.github/scripts/update_changelog.py`):

| Commit type | Section |
| --- | --- |
| any type with `!` in the header | Breaking Changes |
| `feat` | Added |
| `fix` | Fixed |
| `perf`, `refactor`, `revert`, `style`, `build`, `ci`, `chore`, `docs`, `test` | Changed |

- Commits with the scope `deps` or `deps-dev` are left out.
- The documentation site shows the same file: [Changelog](/reference/changelog).

## Making a release {#release-process}

```mermaid
flowchart TD
    a["You: run Update Changelog with X.Y.Z"] --> b["You: merge the changelog PR"]
    b --> c["You: push tag vX.Y.Z on main"]
    c --> d(["CI: Backend CI and Frontend CI push the Docker images"])
    c --> e(["CI: Desktop App builds on four platforms"])
    e --> f(["CI: draft release X.Y.Z with notes and all downloads except the .msi"])
    f --> g["You: sign RDFArchitect.exe, replace the windows-x64.zip"]
    g --> h["You: run Desktop Windows Installer"]
    h --> h2(["CI: checks the signature, attaches the .msi"])
    h2 --> i["You: sign the .msi, replace it"]
    i --> j["You: check notes and the eight downloads"]
    j --> k["You: publish the release"]
```

1. Run **Actions > Update Changelog** with the new version (`X.Y.Z`). Merge the PR it opens.
2. Push the tag `vX.Y.Z` on `main`:

   ```bash
   git fetch origin
   git tag vX.Y.Z origin/main
   git push origin vX.Y.Z
   ```

   Do not create the release on GitHub's release page. That publishes it together with the tag, before it holds any download, and step 4 then fails.

3. Backend CI and Frontend CI publish the Docker images ([below](#docker-images)).
4. **Desktop App** creates a draft release `X.Y.Z`:
   - Its notes are the tag's section of the changelog.
   - It holds all downloads except the Windows installer.
   - Only people with write access to the repository see it.
   - A run again for the tag attaches only the downloads the draft does not hold yet, so signed downloads stay. To replace a download, delete it from the draft first.
   - The workflow fails when the release is published already.
5. Sign the Windows downloads ([below](#signing-windows)).
6. Check the draft (notes and the eight downloads listed below) and publish it by hand: **Edit > Publish release**, or `gh release edit vX.Y.Z --repo SOPTIM/RDFArchitect --draft=false`.

A finished release `X.Y.Z` holds:

| Platform | Downloads |
| --- | --- |
| Windows x64 | `RDFArchitect-X.Y.Z-windows-x64.zip`, `.msi` (both signed) |
| macOS arm64 | `RDFArchitect-X.Y.Z-mac-arm64.zip`, `.dmg` |
| macOS x64 | `RDFArchitect-X.Y.Z-mac-x64.zip`, `.dmg` |
| Linux x64 | `RDFArchitect-X.Y.Z-linux-x64.tar.gz`, `.deb` |

The macOS downloads are not signed.

### Signing the Windows downloads {#signing-windows}

Both Windows downloads are signed before publishing:

- A tag builds no `.msi`. The `.msi` is built from the signed portable archive, so the program it installs is signed too.
- Set the repository variable `WINDOWS_SIGNER` (e.g. `SOPTIM AG`) before the first release. Without it, the installer workflow accepts any valid signature.
- The steps use the [GitHub CLI](https://cli.github.com/). The release page works as well: **Edit** on the draft, delete the old file, add the new one.

1. Download the portable archive from the draft:

   ```bash
   gh release download vX.Y.Z --repo SOPTIM/RDFArchitect --pattern "*-windows-x64.zip"
   ```

2. Unpack it, sign `RDFArchitect\RDFArchitect.exe`, and pack the `RDFArchitect` folder into an archive of the same name, e.g. `tar -a -c -f RDFArchitect-X.Y.Z-windows-x64.zip RDFArchitect` (`tar` comes with Windows 10 and later).

3. Replace the unsigned archive in the draft:

   ```bash
   gh release upload vX.Y.Z RDFArchitect-X.Y.Z-windows-x64.zip --clobber --repo SOPTIM/RDFArchitect
   ```

4. Build the installer: **Actions > Desktop Windows Installer** with the tag, or

   ```bash
   gh workflow run desktop-windows-installer.yml --repo SOPTIM/RDFArchitect -f tag=vX.Y.Z
   ```

   The workflow:
   - refuses a tag that is not `vX.Y.Z`, a published release, and a draft that holds an `.msi` already,
   - refuses an archive whose `RDFArchitect.exe` is not validly signed, or not signed by the organization (`O=`) in `WINDOWS_SIGNER`,
   - builds the `.msi`, checks the program inside it again, and attaches `RDFArchitect-X.Y.Z-windows-x64.msi` to the draft.

   The input `allow-unsigned` skips the signature check, only to try the workflow. To build the `.msi` again, delete it from the draft first.

5. Download the `.msi`, sign it, and replace it in the draft:

   ```bash
   gh release download vX.Y.Z --repo SOPTIM/RDFArchitect --pattern "*-windows-x64.msi"
   # sign RDFArchitect-X.Y.Z-windows-x64.msi
   gh release upload vX.Y.Z RDFArchitect-X.Y.Z-windows-x64.msi --clobber --repo SOPTIM/RDFArchitect
   ```

## Docker images {#docker-images}

Published to GHCR on pushes to `main` and on tags:

- `ghcr.io/soptim/rdfarchitect-backend`
- `ghcr.io/soptim/rdfarchitect-frontend`

| Trigger | Tags |
| --- | --- |
| tag `vX.Y.Z` | `X.Y.Z`, `X.Y`, `X` (not for `0.y.z`), and `latest` |
| push to `main` | `main` |
| Publish Test Images (manual) | `test` |

`latest` points at the last pushed tag.
