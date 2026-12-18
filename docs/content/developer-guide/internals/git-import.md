---
title: Git Import
---

# Git Import

How a workspace is imported from a Git repository. User view: [Import a workspace from Git](/user-guide/importing#git-import).

## Entry points

- `api/controller/datasets/GitImportRESTController`: `POST /api/workspaces/{workspaceName}/git-imports` with `GitImportRequestDTO` (`repositoryUrl`, `branch`, `path`).
- `services/git/importing/ImportWorkspaceFromGitService`: maps the DTO to `GitImportRequest` (`GitImportRequestMapper`), checks, reads the folder and starts the import job.
- `services/git/importing/GitRepositoryUrls` (utility class): accepts only `https` and `http` URLs with a host and without user info, so that no credentials reach the log. Lowercases the scheme, which JGit needs.
- `git/GitRepositoryPort`: the way to Git repositories, with the domain types `GitSource` (repository, branch, folder), `GitFolder` and `GitFile`.
- `git/jgit/JGitRepositoryAdapter`: implements the port with JGit. JGit is used nowhere else.

## Flow

1. Check the URL (`GitRepositoryUrls`) and that the workspace name is free. Leading and trailing slashes are removed from the path.
2. The adapter rejects invalid branch names and fetches the branch with depth 1 into a new temporary bare repository.
3. Read the files directly in the folder that the service asks for: schema files (`RDFFileLanguages`) and `.zip`. Subfolders, symlinks and submodules are skipped. No such file is an error.
4. Delete the temporary repository, also on errors.
5. Start a normal graph import job with the files (`ImportJobUseCase.startImport`). As in the RDFS import, the job creates the workspace when it stores the first schema, and compares the prefixes of the files against an empty workspace.
6. The frontend follows the job like an RDFS import (`GET /imports/{jobId}`), see `frontend/src/lib/utils/gitWorkspaceImport.svelte.js`.

Steps 1 to 5 run in the request, so their errors reach the dialog. An import that stores nothing leaves no workspace behind.

## Errors

- Anything that keeps the files from being read throws `GitImportException` (`exception/git/`), answered with `422` and a general message for the user. The message of the JGit exception is only logged.
- A taken workspace name or a running import of the same session answer `409` as usual.
- The `DatasetFilter` lets `POST .../git-imports` through for a workspace that does not exist yet.

## Tests

In `backend/src/test/java/org/rdfarchitect/`: `git/jgit/JGitRepositoryAdapterTest` fetches from a repository on disk, `services/git/importing/GitRepositoryUrlsTest`, `services/git/importing/ImportWorkspaceFromGitServiceTest` (with the real import job and an in-memory database). Frontend: `tests/utils/gitWorkspaceImport.test.js`.
