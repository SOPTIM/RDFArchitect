---
title: Git Import
---

# Git Import

How a workspace is imported from a Git repository. User view: [Import a workspace from Git](/user-guide/importing#git-import).

## Entry points

- `api/controller/datasets/GitImportRESTController`: `POST /api/workspaces/{workspaceName}/git-imports` with `GitImportRequestDTO` (`repositoryUrl`, `branch`, `path`).
- `services/git/ImportWorkspaceFromGitService`: checks, fetches, creates the workspace and starts the import job.
- `services/git/GitRepositoryUrls`: accepts only `https` and `http` URLs with a host.
- `services/git/GitFolderReader`: fetches with JGit and reads the files of the folder.

## Flow

1. Check the URL (`GitRepositoryUrls`) and that the workspace name is free.
2. Fetch the branch with depth 1 into a new temporary bare repository.
3. Read the files directly in the folder: schema files (`RDFFileLanguages`) and `.zip`. Subfolders, symlinks and submodules are skipped.
4. Delete the temporary repository, also on errors.
5. Create the workspace and start a normal graph import job with the files (`ImportJobUseCase.startImport`). If the job cannot start, the workspace is deleted again.
6. The frontend follows the job like an RDFS import (`GET /imports/{jobId}`), see `frontend/src/lib/utils/gitWorkspaceImport.svelte.js`.

Steps 1 to 5 run in the request, so their errors reach the dialog before a workspace exists.

## Errors

- Anything that keeps the files from being read throws `GitImportException`, answered with `422` and a general message for the user. The message of the JGit exception is only logged.
- A taken workspace name or a running import of the same session answer `409` as usual.
- The `DatasetFilter` lets `POST .../git-imports` through for a workspace that does not exist yet.

## Tests

In `backend/src/test/java/org/rdfarchitect/services/git/`: `GitFolderReaderTest` fetches from a repository on disk, `GitRepositoryUrlsTest`. Frontend: `tests/utils/gitWorkspaceImport.test.js`.
