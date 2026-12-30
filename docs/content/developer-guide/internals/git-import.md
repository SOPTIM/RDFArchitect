---
title: Git Import
---

# Git Import

How a workspace is imported from and exported to a Git repository. User view: [Import a workspace from Git](/user-guide/importing#git-import), [Export a workspace to Git](/user-guide/exporting#git-export). Settings: [Git import](/admin-guide/configuration#git-import).

## Entry points

- `api/controller/datasets/GitImportRESTController`: `POST /api/workspaces/{workspaceName}/git-imports` with `GitImportRequestDTO` (`repositoryUrl`, `branch`, `path`, optional `previewId` or `token`). Registered only with `git.import.enabled`.
- `services/git/importing/ImportWorkspaceFromGitService`: maps the DTO to `GitImportRequest` (`GitImportRequestMapper`), checks, reads the folder and starts the import job.
- `services/git/importing/GitRepositoryUrls`: accepts only `https` and `http` URLs with a host, without user info, query or fragment.
- `git/GitRepositoryPort` reads a folder for a direct import. `git/GitBrowsePort` lists branches and fetches a temporary `GitSnapshot` for the wizard.
- `git/jgit/JGitRepositoryAdapter` implements both ports and the `GitExportPort`. Only code in `git/jgit/` uses JGit.
  - `GitBranchResolver` resolves the branch with `ls-remote` before anything is fetched. `InterruptibleLookup` and `LimitingConnectionFactory` limit its time and size ([Limits](#limits)).
  - `GitTreeReader` indexes file names for the preview and reads the selected folder for import.
  - `LimitingProgressMonitor` checks cancellation and limits during the fetch and tree walk.
  - `GitTempDirectories` creates the temporary repositories in a parent directory of the server process. The process holds a lock on `.lock` in it. At startup, parent directories without a held lock are deleted.
  - `GitImportProblems` turns JGit errors into `GitImportException`s with messages for the user.
  - `HostAllowlist` checks the host of the URL against `git.import.allowed-hosts` and sets a connection factory on JGit's HTTP transport that checks every connection, so redirects to other hosts fail too.
- `config/GitImportProperties`: `git.import.*`.

## Browse before importing

`GitImportRESTController` uses three browse use cases implemented by `GitBrowseService`. The client sends credentials in request bodies only. `GitPreviewStore` tracks one pending fetch or snapshot per session without retaining credentials.

1. `POST /api/git/branches` with `repositoryUrl` and optional `token` lists remote heads and the symbolic default branch. The client preselects the default without fetching it.
2. `POST /api/git/previews/{previewId}` requires the selected `branch` in addition to the repository URL. The client supplies a fresh UUID so it can cancel an in-flight fetch. The backend checks the branch, fetches it at depth one and indexes tree entries without opening blobs. The response includes the commit ID and folders in parent-first order. Each folder lists direct candidate file names and the ZIP count. Both preview and import use `GitFile.isImportable`.
3. Send `previewId` with the workspace import request, omitting the token. The import job calls `GitPreviewStore.consume` with the preview ID and source. The store checks the session, repository and branch, reads the selected folder once and closes the snapshot. A stale or mismatched preview fails with a reload message.
4. `DELETE /api/git/previews/{previewId}` or a replacement preview cancels a pending fetch or releases the snapshot. Once the job reports files or completes successfully, the wizard drops the consumed preview ID without sending a separate DELETE. The store closes any snapshot that arrives after cancellation. Unused previews expire ten minutes after indexing.

The snapshot retains the Git tree ID of each displayed folder. The server releases the file name lists after sending the preview. If two folder paths or two candidate file names in one folder decode to the same text, the preview fails with HTTP 422 (`AMBIGUOUS_NAME`).

A session runs one fetch at a time. A new preview cancels the old fetch and waits up to five seconds until its directory is deleted, otherwise it fails with HTTP 409 (`PREVIEW_STILL_RUNNING`). `GitPreviewStore` adds up the disk space of all sessions: `git.import.max-size` for a running or stopping fetch, `GitSnapshot.size()` for a finished one. A preview that does not fit into `git.import.max-preview-storage` fails with HTTP 429 (`TOO_MANY_PREVIEWS`).

If the preview fails with `PREVIEW_TOO_LARGE`, the wizard shows a text field for the folder path and imports with the token instead of a `previewId`.

A cancellation can reach the server before its preview request. The store remembers up to 16 such IDs per session so a late request cannot replace a newer preview. A task runs every minute to remove IDs older than one minute.

Branch and preview errors are HTTP problem details. Browser cancellation aborts the request.

The lookup runs in the request. `GitBrowseService` allows one per session, where a new one ends the one before, and eight on the server.

## Import job

In the request:

1. Check the URL (`GitRepositoryUrls`) and that the workspace name is free.
2. Start an import job (`ImportIntoNewWorkspaceUseCase.startImportIntoNewWorkspace`) with a `FileSource` that reads the folder, and answer `202` with the job id. A running import of the same session answers `409`.

For direct API imports without a preview, the job fetches the repository in state `READING_SOURCE`:

3. The adapter checks the host against `git.import.allowed-hosts` and starts the time limit. The Git source removes surrounding ASCII spaces from branch names. The adapter lowercases the URL scheme and removes outer whitespace and slashes from the folder path.
4. `ls-remote`: resolves an empty branch to the target of `HEAD` and checks that the branch exists. The wizard prefixes each selected branch name with `refs/heads/`, even if the name itself starts with that prefix.
5. Fetch the branch with depth 1 into a new temporary bare repository.
6. Read the files directly in the folder that the service asks for: workspace files (`.rdfa`), schema files (`RDFFileLanguages`) and `.zip` archives. Subfolders, symlinks and submodules are skipped. No such file is an error.
7. Delete the temporary repository, also on errors.

### Selecting the import source

The job uses the same rules for a preview and a direct import. It counts regular `.rdfa` files in the selected folder, ignoring extension case. Multiple workspace files fail the job with `MULTIPLE_WORKSPACE_FILES`.

With one workspace file the job runs the [workspace import](/developer-guide/internals/workspace-file#import) and returns `WorkspaceImported`. A rejected archive reports its validation problems without falling back to schema import. The selected repository, branch, path and commit replace the archived Git link. The in-memory link also records the workspace filename. This filename is local to the Git import and is omitted from portable workspace files.

After the workspace import commits, the job enters `CHECKING_SCHEMAS`. The Git callback sets the link and runs `GitSchemaComparison` in a read transaction. It checks each saved schema against exports in the same revision. The workspace name stays reserved until the callback finishes. Cancellation can no longer roll back the workspace.

- `services/git/GitSchemaFiles` matches the schema name exactly against the filename without its final RDF extension. Without an exact match it compares with the schema name the import derives from the filename (`SchemaNames.fromFileName`). Only single-graph syntaxes qualify. Skip unrelated files, dataset formats and ZIP contents.
- Remove internal UUIDs and other internal statements (`CIMModifyingUtils.removeInternalStatements`) from a copy of the saved graph. Compare it directly with the parsed file using `rdf/graph/GraphComparison`. It ignores the ids of blank nodes. With more than a dozen blank nodes it only compares the values, because Jena's `isIsomorphicWith` can then take forever. Such a file gets a warning unless a value differs.
- If the graphs differ, compare `rdf:XMLLiteral` comments as `xsd:string` in both graphs. Keep whitespace, language tags, XML markup and other datatypes intact.
- If the graphs still differ, remove the `Package_` prefix from package IRIs and labels in both graphs and compare again. A match at this step goes into `WorkspaceImported.info`. Both steps require the original triple count to stay the same.
- Report other differences and missing, ambiguous or unreadable files in `WorkspaceImported.notices`. The saved graph and its diagram references stay intact.

With no workspace file the job returns `GraphsImported`. It creates the workspace when it stores the first schema, and compares the prefixes of the files against an empty workspace. Once the import stored a schema, the job replaces the prefixes of the workspace with those of its schemas and sets the `GitLink` of the workspace (`models/git/GitLink`: URL, resolved branch, path, commit id). It deletes the workspace on its own thread if the import is cancelled, fails or imports no schema, before it reports its end. A workspace that already existed when the job started is kept.

The frontend (`frontend/src/lib/utils/gitWorkspaceImport.svelte.js`) follows both kinds of job (`GET /imports/{jobId}`). If the dialog receives a close request before the job ID arrives, it waits for the ID, requests cancellation and keeps polling for the final result. During `CHECKING_SCHEMAS` it shows a spinner and hides **Cancel**. For a direct import, **Cancel** also stops the fetch through `LimitingProgressMonitor`. If the job fails while reading the repository, the dialog shows the form again with the error. Workspace validation problems appear in the import panel.

## Export {#export}

- `api/controller/datasets/GitExportRESTController`: `POST /api/workspaces/{workspaceName}/git-exports` with `GitExportRequestDTO`. The request returns a `GitExportResultDTO` after the push: the new Git link, the written RDFS files and notices about files left as they are. Registered only with `git.import.enabled`.
- `services/git/exporting/ExportWorkspaceToGitService` decides whether the target may be written, creates the `.rdfa` file with `ExportWorkspaceWithoutGitLinkUseCase` and sets the `GitLink` to the new commit. It runs at most four exports at once.
- `git/GitExportPort` fetches a branch as `GitCheckout`. It reads the files of the folder and creates one or more commits and pushes them together with `commitAndPush`.
- `git/jgit/GitFileCommitter` builds the commit in the bare repository without a working tree. It reads only the folders on the way to the target, because a small repository can expand to billions of paths. The push is never forced, so the Git host refuses it if the branch moved. A lease on the fetched commit keeps it from creating a deleted branch again. The push has a time limit of its own, also `git.import.timeout`. If the push fails, `ls-remote` tells whether the commit arrived anyway. The export then succeeds, otherwise it reports the error.
- `services/git/exporting/GitSchemaExport` reads the schemas from the new `.rdfa` file, so that both show the same state. It compares each schema with its file through `GitSchemaFiles`, ignoring language tags and datatypes of comments, and writes the new and changed ones with `SchemaSerializer`. The `Package_` prefix stays as it is in the workspace, so that a later import finds no difference. A changed file keeps the prefixes it declares.
- An RDFS file that differs from its schema in the `.rdfa` file of the same commit was changed by others. The export replaces it only if the request sets `replaceDivergedFiles`.
- An RDFS file with other lines than RDFArchitect writes for the same content is first reformatted in a commit of its own. `SchemaFileLayout` compares the lines without their order and the names of blank nodes, because both can differ between two exports. In a folder without a `.rdfa` file, this needs `reformatFiles`. `keepLicenseText` keeps the comments before the first statement.
- If a confirmation is missing, the export refuses with `CONFIRMATION_REQUIRED` and the properties `divergedFiles`, `reformattedFiles` and `licenseTextFound`. Only one of the two lists has entries.
- An existing file is replaced only if the `GitLink` names the same repository and folder, and its commit is the head of the target branch. The branch name does not matter, because a new branch has the same files. The `.rdfa` file also has to match the file name in the link.
- Problems use the same `GitImportException` as the import. Its `Problem` holds the HTTP status.
- The dialog is `frontend/src/routes/GitExportDialog.svelte`. `frontend/src/lib/utils/gitBrowser.svelte.js` loads its branches and folders with the browse requests of the import and releases the preview at once, because the export fetches the branch itself. Both dialogs show the folders with `GitFolderPicker.svelte`.

## Errors

`GitImportException` (`exception/git/`) is a `ResponseStatusException` with a `Problem`. Messages never contain the token or the message of the JGit exception.

- Branch listing returns HTTP 400 for an invalid URL, 403 for a disallowed host, 409 if a newer lookup of the session replaced this one, 429 if too many lookups are running and 422 if the remote cannot be read or exceeds a limit. The result always includes a branch list. A missing default branch is returned as `null`.
- In the import request: `400` with `INVALID_URL` or `URL_WITH_CREDENTIALS`, as a problem detail with the message in `detail` and the problem in `problem`. `409` for a taken workspace name or a running import of the same session.
- In the job: problems reading the repository, e.g. `HOST_NOT_ALLOWED`, `BRANCH_NOT_FOUND`, `SIZE_LIMIT_EXCEEDED`. `ImportJobService` ends the job as `FAILED` with the message as `errorMessage`, as for every `ResponseStatusException` with a 4xx status that a `FileSource` throws.
- The `DatasetFilter` lets `POST .../git-imports` through for a workspace that does not exist yet.

## Limits

The adapter reads `git.import.timeout` and `git.import.max-size` from `GitImportProperties`; the port has no limit parameters.

- `LimitingProgressMonitor` cancels the fetch when the job is cancelled, the read takes too long or the temporary repository grows too large. Its deadline starts before `ls-remote`. JGit asks it only between objects, so one large object can exceed both limits.
- `ls-remote` runs on a virtual thread (`InterruptibleLookup`), for the branch listing and for the import. When the time is up or the caller cancels, the thread is interrupted, which closes its socket. JGit can lose an interrupt between two reads, so `LimitingConnectionFactory` also refuses every further read. This also stops a host that keeps sending slowly.
- `LimitingConnectionFactory` stops `ls-remote` after 32 MB of unpacked data, or after `git.import.max-size` if that is less, because the refs are held in memory.
- `ls-remote` and the fetch also get the timeout as JGit's I/O timeout, which limits each single read.
- A preview allows up to 100,000 tree entries and 4 MiB of raw path names in total. Both limits include directories and files skipped by the import.
- The files read from the folder count against the size limit.

## Token and host

- Passed to the port as `GitCredentials` and to JGit as `HostBoundCredentialsProvider` with the user name `oauth2`, which GitHub and GitLab accept, Bitbucket Cloud not. It answers only for the host of the repository URL: JGit follows redirects, so renamed repositories still work, but sends no token to another host.
- Not stored, not logged. `toString()` of `GitBrowseRequestDTO`, `GitPreviewRequestDTO`, `GitImportRequestDTO`, `GitExportRequestDTO` and `GitCredentials` masks it.

## Tests

Backend tests under `backend/src/test/java/org/rdfarchitect/` cover the following cases.

- `git/jgit/JGitRepositoryAdapterTest` fetches from a repository on disk and checks the preview index and its limits.
- `git/jgit/GitTempDirectoriesTest` checks which directories are deleted at startup.
- `git/jgit/GitBranchLookupLimitsTest` lists branches of a slow and of an oversized HTTP answer.
- `services/git/importing/GitBrowseServiceTest` checks the limits on parallel lookups.
- `git/jgit/JGitExportTest` pushes to a bare repository on disk.
- `services/git/exporting/ExportWorkspaceToGitServiceTest` checks which files are written and which targets are refused.
- `services/git/importing/GitRepositoryUrlsTest` checks repository URLs.
- `services/git/importing/GitPreviewStoreTest` covers cancellation, replacement, expiry and the storage limit.
- `services/git/importing/ImportWorkspaceFromGitServiceTest` covers import jobs and schema comparisons against an in-memory database.
- `services/update/graph/ImportJobServiceTest` covers imports into a new workspace.

The frontend tests the import flow in `tests/utils/gitWorkspaceImport.test.js` and the export dialog in `tests/routes/gitExportDialog.test.js`.
