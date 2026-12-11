---
title: Git Import
---

# Git Import

How a workspace is imported from a Git repository. User view: [Import a workspace from Git](/user-guide/importing#git-import). Settings: [Git import](/admin-guide/configuration#git-import).

## Entry points

- `api/controller/datasets/GitImportRESTController`: `POST /api/workspaces/{workspaceName}/git-imports` with `GitImportRequestDTO` (`repositoryUrl`, `branch`, `path`, `token`). Registered only with `git.import.enabled`.
- `services/git/ImportWorkspaceFromGitService`: checks, fetches, creates the workspace and starts the import job.
- `services/git/GitRepositoryUrls`: accepts only `https` and `http` URLs with a host, without credentials, on an allowed host.
- `services/git/GitFolderReader`: fetches with JGit and reads the files of the folder.
- `config/GitImportProperties`: `git.import.*`.

## Flow

1. Check the URL (`GitRepositoryUrls`) and that the workspace name is free.
2. `ls-remote`: resolves an empty branch to the target of `HEAD` and checks that the branch exists.
3. Fetch the branch with depth 1 into a new temporary bare repository.
4. Read the files directly in the folder: schema files (`RDFFileLanguages`) and `.zip`. Subfolders, symlinks and submodules are skipped.
5. Delete the temporary repository, also on errors.
6. Create the workspace, set its `GitLink` (`models/git/GitLink`: URL, resolved branch, path, commit id) and start a normal graph import job with the files (`ImportJobUseCase.startImport`). If the job cannot start, the workspace is deleted again.
7. The frontend follows the job like an RDFS import (`GET /imports/{jobId}`). It deletes the workspace if the job is cancelled, fails or imports no schema, after the job has stopped (`frontend/src/lib/utils/gitWorkspaceImport.svelte.js`).

Steps 1 to 6 run in the request, so their errors reach the dialog before a workspace exists.

## Errors

`GitImportException` carries a `Reason` with its HTTP status. The controller answers it with `GitImportErrorDTO` (`reason`, `message`). Messages are written for users and never contain the token or the message of the JGit exception.

| Reason | Status |
| --- | --- |
| `INVALID_URL`, `URL_WITH_CREDENTIALS` | 400 |
| `HOST_NOT_ALLOWED` | 403 |
| `REPOSITORY_NOT_ACCESSIBLE`, `BRANCH_NOT_FOUND`, `PATH_NOT_FOUND` | 404 |
| `SIZE_LIMIT_EXCEEDED` | 413 |
| `NO_IMPORTABLE_FILES` | 422 |
| `HOST_NOT_REACHABLE` | 502 |
| `TIME_LIMIT_EXCEEDED` | 504 |

A taken workspace name or a running import of the same session answer `409` as usual.

## Limits

- Time: `git.import.timeout` is the deadline of the whole fetch and the I/O timeout of each read.
- Size: a `ProgressMonitor` cancels the fetch when the temporary repository grows beyond `git.import.max-size`. JGit then ends the fetch without an exception, so the reader checks the limit after the fetch. The files read from the folder count against the same limit.

## Token

- Passed to JGit as `UsernamePasswordCredentialsProvider` with the user name `oauth2`, which GitHub and GitLab accept.
- Not stored, not logged. `GitImportRequestDTO.toString()` masks it.
- The `DatasetFilter` lets `POST .../git-imports` through for a workspace that does not exist yet.

## Git link

- Kept on `Workspace`, so it survives a rename. `DatabasePort.getGitLink` and `setGitLink`.
- Listed in `GET /api/workspaces` as `git` (`GitLinkDTO`).
- Written to and read from the manifest of the workspace file ([Workspace File](/developer-guide/internals/workspace-file)).

## Tests

In `backend/src/test/java/org/rdfarchitect/services/git/`: `GitFolderReaderTest` fetches from a repository on disk, `GitRepositoryUrlsTest`, `ImportWorkspaceFromGitServiceTest`. Frontend: `tests/utils/gitWorkspaceImport.test.js`.
