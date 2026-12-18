---
title: Git Import
---

# Git Import

How a workspace is imported from a Git repository. User view: [Import a workspace from Git](/user-guide/importing#git-import). Settings: [Git import](/admin-guide/configuration#git-import).

## Entry points

- `api/controller/datasets/GitImportRESTController`: `POST /api/workspaces/{workspaceName}/git-imports` with `GitImportRequestDTO` (`repositoryUrl`, `branch`, `path`, `token`). Registered only with `git.import.enabled`.
- `services/git/importing/ImportWorkspaceFromGitService`: maps the DTO to `GitImportRequest` (`GitImportRequestMapper`), checks, reads the folder and starts the import job.
- `services/git/importing/GitRepositoryUrls`: accepts only `https` and `http` URLs with a host, without user info.
- `git/GitRepositoryPort`: the way to Git repositories, with the domain types `GitSource` (repository, branch, folder), `GitCredentials`, `GitFolder` and `GitFile`.
- `git/jgit/JGitRepositoryAdapter`: implements the port with JGit. JGit is used only in `git/jgit/`:
  - `GitBranchResolver` resolves the branch with `ls-remote` before anything is fetched.
  - `GitTreeReader` reads the files of the folder from the fetched commit.
  - `LimitingProgressMonitor` stops a fetch that exceeds the limits and remembers which one.
  - `GitImportProblems` turns JGit errors into `GitImportException`s with messages for the user.
  - `HostAllowlist` checks the host of the URL against `git.import.allowed-hosts` and sets a connection factory on JGit's HTTP transport that checks every connection, so redirects to other hosts fail too.
- `config/GitImportProperties`: `git.import.*`.

## Flow

1. Check the URL (`GitRepositoryUrls`) and that the workspace name is free. Branch, path and token go to the port as entered; the adapter removes surrounding white space, lowercases the scheme of the URL for JGit and removes the outer slashes of the path.
2. The adapter checks the host against `git.import.allowed-hosts` and starts the time limit. `ls-remote`: resolves an empty branch to the target of `HEAD` and checks that the branch exists. A branch given as `refs/heads/...` is accepted.
3. Fetch the branch with depth 1 into a new temporary bare repository.
4. Read the files directly in the folder that the service asks for: schema files (`RDFFileLanguages`) and `.zip`. Subfolders, symlinks and submodules are skipped. No such file is an error.
5. Delete the temporary repository, also on errors.
6. Start a graph import job with the files (`ImportIntoNewWorkspaceUseCase.startImportIntoNewWorkspace`). As in the RDFS import, the job creates the workspace when it stores the first schema, and compares the prefixes of the files against an empty workspace.
7. The job deletes the workspace on its own thread if the import is cancelled, fails or imports no schema, before it reports its end. A workspace that already existed when the job started is kept. The frontend follows the job like an RDFS import (`GET /imports/{jobId}`) and cancels it if the dialog was closed before the job started (`frontend/src/lib/utils/gitWorkspaceImport.svelte.js`).

Steps 1 to 6 run in the request, so their errors reach the dialog before a workspace exists.

## Errors

`GitImportException` (`exception/git/`) is a `ResponseStatusException` with a `Problem`. The answer is a problem detail: the message for the user in `detail`, the problem in `problem`. Messages never contain the token or the message of the JGit exception.

- `400`: `INVALID_URL`, `URL_WITH_CREDENTIALS`.
- `403`: `HOST_NOT_ALLOWED`.
- `422`: all other problems, e.g. `BRANCH_NOT_FOUND`, `HOST_NOT_REACHABLE`, `SIZE_LIMIT_EXCEEDED`.
- `409`: a taken workspace name or a running import of the same session, as usual.
- The `DatasetFilter` lets `POST .../git-imports` through for a workspace that does not exist yet.

## Limits

The adapter reads `git.import.timeout` and `git.import.max-size` from `GitImportProperties`; the port has no limit parameters.

- `LimitingProgressMonitor` cancels the fetch when the read takes too long or the temporary repository grows too large. Its deadline starts before `ls-remote`. JGit asks it only between objects, so one large object can exceed both limits.
- `ls-remote` and the fetch also get the timeout as JGit's I/O timeout.
- The files read from the folder count against the size limit.

## Token and host

- Passed to the port as `GitCredentials` and to JGit as `HostBoundCredentialsProvider` with the user name `oauth2`, which GitHub and GitLab accept, Bitbucket Cloud not. It answers only for the host of the repository URL: JGit follows redirects, so renamed repositories still work, but sends no token to another host.
- Not stored, not logged. `toString()` of `GitImportRequestDTO` and `GitCredentials` masks it.

## Tests

In `backend/src/test/java/org/rdfarchitect/`: `git/jgit/JGitRepositoryAdapterTest` fetches from a repository on disk, `services/git/importing/GitRepositoryUrlsTest`, `services/git/importing/ImportWorkspaceFromGitServiceTest` (with the real import job and an in-memory database), `services/update/graph/ImportJobServiceTest` (import into a new workspace). Frontend: `tests/utils/gitWorkspaceImport.test.js`.
