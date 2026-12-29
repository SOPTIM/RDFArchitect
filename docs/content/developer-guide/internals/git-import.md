---
title: Git Import
---

# Git Import

How a workspace is imported from a Git repository. User view: [Import a workspace from Git](/user-guide/importing#git-import). Settings: [Git import](/admin-guide/configuration#git-import).

## Entry points

- `api/controller/datasets/GitImportRESTController`: `POST /api/workspaces/{workspaceName}/git-imports` with `GitImportRequestDTO` (`repositoryUrl`, `branch`, `path`, `token`). Registered only with `git.import.enabled`.
- `services/git/importing/ImportWorkspaceFromGitService`: maps the DTO to `GitImportRequest` (`GitImportRequestMapper`), checks, reads the folder and starts the import job.
- `services/git/importing/GitRepositoryUrls`: accepts only `https` and `http` URLs with a host, without user info, query or fragment.
- `git/GitRepositoryPort`: the way to Git repositories, with the domain types `GitSource` (repository, branch, folder), `GitCredentials`, `GitFolder` and `GitFile`.
- `git/jgit/JGitRepositoryAdapter`: implements the port with JGit. JGit is used only in `git/jgit/`:
  - `GitBranchResolver` resolves the branch with `ls-remote` before anything is fetched. `InterruptibleLookup` and `LimitingConnectionFactory` limit its time and size ([Limits](#limits)).
  - `GitTreeReader` reads the files of the folder from the fetched commit.
  - `LimitingProgressMonitor` stops a fetch that exceeds the limits and remembers which one.
  - `GitImportProblems` turns JGit errors into `GitImportException`s with messages for the user.
  - `HostAllowlist` checks the host of the URL against `git.import.allowed-hosts` and sets a connection factory on JGit's HTTP transport that checks every connection, so redirects to other hosts fail too.
- `config/GitImportProperties`: `git.import.*`.

## Browse before importing

`GitImportRESTController` uses `ListGitBranchesUseCase` implemented by `GitBrowseService`. `POST /api/git/branches` with `repositoryUrl` and optional `token` lists remote heads and the symbolic default branch. The client preselects the default without fetching it.

The lookup runs in the request. `GitBrowseService` allows one per session, where a new one ends the one before, and eight on the server.

## Import job

In the request:

1. Check the URL (`GitRepositoryUrls`) and that the workspace name is free.
2. Start an import job (`ImportIntoNewWorkspaceUseCase.startImportIntoNewWorkspace`) with a `FileSource` that reads the folder, and answer `202` with the job id. A running import of the same session answers `409`.

The job fetches the repository in state `READING_SOURCE`:

3. The adapter checks the host against `git.import.allowed-hosts` and starts the time limit. The Git source removes surrounding ASCII spaces from branch names. The adapter lowercases the URL scheme and removes outer whitespace and slashes from the folder path.
4. `ls-remote`: resolves an empty branch to the target of `HEAD` and checks that the branch exists. The wizard prefixes each selected branch name with `refs/heads/`, even if the name itself starts with that prefix.
5. Fetch the branch with depth 1 into a new temporary bare repository.
6. Read the files directly in the folder that the service asks for: schema files (`RDFFileLanguages`) and `.zip`. Subfolders, symlinks and submodules are skipped. No such file is an error.
7. Delete the temporary repository, also on errors.

Then the job imports the files like an RDFS import. It creates the workspace when it stores the first schema, and compares the prefixes of the files against an empty workspace. Once the import stored a schema, the job sets the `GitLink` of the workspace (`models/git/GitLink`: URL, resolved branch, path, commit id). It deletes the workspace on its own thread if the import is cancelled, fails or imports no schema, before it reports its end. A workspace that already existed when the job started is kept.

The frontend (`frontend/src/lib/utils/gitWorkspaceImport.svelte.js`) follows the job like an RDFS import (`GET /imports/{jobId}`). **Cancel** also stops the fetch through `LimitingProgressMonitor`. If the job fails while it reads the repository, the dialog shows the form again with the error.

## Errors

`GitImportException` (`exception/git/`) is a `ResponseStatusException` with a `Problem`. Messages never contain the token or the message of the JGit exception.

- Branch listing returns HTTP 400 for an invalid URL, 403 for a disallowed host, 409 if a newer lookup of the session replaced this one, 429 if too many lookups are running and 422 if the remote cannot be read or exceeds a limit. The result always includes a branch list. A missing default branch is returned as `null`.
- In the import request: `400` with `INVALID_URL` or `URL_WITH_CREDENTIALS`, as a problem detail with the message in `detail` and the problem in `problem`. `409` for a taken workspace name or a running import of the same session.
- In the job: problems reading the repository, e.g. `HOST_NOT_ALLOWED`, `BRANCH_NOT_FOUND`, `SIZE_LIMIT_EXCEEDED`. `ImportJobService` ends the job as `FAILED` with the message as `errorMessage`, as for every `ResponseStatusException` with a 4xx status that a `FileSource` throws.
- The `DatasetFilter` lets `POST .../git-imports` through for a workspace that does not exist yet.

## Limits

The adapter reads `git.import.timeout` and `git.import.max-size` from `GitImportProperties`; the port has no limit parameters.

- `LimitingProgressMonitor` cancels the fetch when the job is cancelled, the read takes too long or the temporary repository grows too large. Its deadline starts before `ls-remote`. JGit asks it only between objects, so one large object can exceed both limits.
- `ls-remote` runs on a virtual thread (`InterruptibleLookup`), for the branch listing and for the import. When the time is up or the caller cancels, the thread is interrupted, which closes its socket. This also stops a host that keeps sending slowly.
- `LimitingConnectionFactory` stops `ls-remote` after 32 MB of unpacked data, or after `git.import.max-size` if that is less, because the refs are held in memory.
- `ls-remote` and the fetch also get the timeout as JGit's I/O timeout, which limits each single read.
- The files read from the folder count against the size limit.

## Token and host

- Passed to the port as `GitCredentials` and to JGit as `HostBoundCredentialsProvider` with the user name `oauth2`, which GitHub and GitLab accept, Bitbucket Cloud not. It answers only for the host of the repository URL: JGit follows redirects, so renamed repositories still work, but sends no token to another host.
- Not stored, not logged. `toString()` of `GitBrowseRequestDTO`, `GitImportRequestDTO` and `GitCredentials` masks it.

## Tests

In `backend/src/test/java/org/rdfarchitect/`: `git/jgit/JGitRepositoryAdapterTest` fetches from a repository on disk, `git/jgit/GitBranchLookupLimitsTest` lists branches of a slow and of an oversized HTTP answer, `services/git/importing/GitBrowseServiceTest`, `services/git/importing/GitRepositoryUrlsTest`, `services/git/importing/ImportWorkspaceFromGitServiceTest` (with the real import job and an in-memory database), `services/update/graph/ImportJobServiceTest` (import into a new workspace). Frontend: `tests/utils/gitWorkspaceImport.test.js`.
