/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

package org.rdfarchitect.git.jgit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.io.file.PathUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.RefLeaseSpec;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.TagOpt;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitAuthor;
import org.rdfarchitect.git.GitBrowsePort;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitExportPort;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitRepositoryPort;
import org.rdfarchitect.git.GitSource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Reads from and writes to Git repositories with JGit. Fetches only the newest commit of one branch
 * into a temporary bare repository, owned by the direct read or the preview. The token is only sent
 * to the host of the repository URL ({@link HostBoundCredentialsProvider}).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JGitRepositoryAdapter implements GitRepositoryPort, GitBrowsePort, GitExportPort {

    // Git hosts take any user name together with a token as password. GitLab needs one that is
    // not empty.
    private static final String TOKEN_USER_NAME = "oauth2";

    private final GitImportProperties properties;
    private final GitTempDirectories tempDirectories;

    @Override
    public GitFolder readFolder(
            GitSource source,
            GitCredentials credentials,
            Predicate<String> fileNameFilter,
            BooleanSupplier cancelled) {
        try (var snapshot = fetch(source, credentials, cancelled)) {
            return snapshot.read(folderPath(source.path()), fileNameFilter);
        }
    }

    @Override
    public GitBranches listBranches(
            URI url, GitCredentials credentials, BooleanSupplier cancelled) {
        var allowlist = new HostAllowlist(properties);
        allowlist.check(url);
        return GitBranchResolver.list(
                url, remoteOf(url), provider(url, credentials), allowlist, properties, cancelled);
    }

    private CredentialsProvider provider(URI url, GitCredentials credentials) {
        return credentials.hasToken()
                ? new HostBoundCredentialsProvider(
                        url.getHost(), TOKEN_USER_NAME, credentials.token())
                : null;
    }

    @Override
    public GitSnapshot preview(
            GitSource source, GitCredentials credentials, BooleanSupplier cancelled) {
        return fetch(source, credentials, cancelled);
    }

    @Override
    public GitCheckout checkOut(GitSource target, GitCredentials credentials) {
        return new Checkout(
                fetch(target, credentials, () -> false), folderPath(target.path()), credentials);
    }

    @RequiredArgsConstructor
    private final class Checkout implements GitCheckout {

        private final Snapshot snapshot;
        private final String folder;
        private final GitCredentials credentials;

        @Override
        public GitFolder folder() {
            try {
                return snapshot.read(folder, GitFile::isImportable);
            } catch (GitImportException e) {
                if (e.getProblem() != Problem.PATH_NOT_FOUND) {
                    throw e;
                }
                return new GitFolder(
                        snapshot.branch(), folder, snapshot.commitId().name(), List.of());
            }
        }

        @Override
        public String commitAndPush(List<GitFile> files, String message, GitAuthor author) {
            try (var git = Git.open(snapshot.directory().toFile())) {
                var commitId =
                        GitFileCommitter.commit(
                                git.getRepository(),
                                snapshot.commitId(),
                                folder,
                                files,
                                message,
                                author);
                push(git, snapshot, commitId, credentials);
                log.info(
                        "Wrote {} file(s) to {}, branch {}, folder {}, commit {}.",
                        files.size(),
                        snapshot.url(),
                        snapshot.branch(),
                        folder,
                        commitId.name());
                return commitId.name();
            } catch (IOException | JGitInternalException e) {
                throw GitImportProblems.translate(e, snapshot.url(), properties);
            }
        }

        @Override
        public void close() {
            snapshot.close();
        }
    }

    private void push(Git git, Snapshot snapshot, ObjectId commitId, GitCredentials credentials) {
        var url = snapshot.url();
        var ref = Constants.R_HEADS + snapshot.branch();
        var monitor = new LimitingProgressMonitor(properties, snapshot.directory(), () -> false);
        var stopped = new AtomicBoolean();
        var push =
                git.push()
                        .setRemote(remoteOf(url))
                        .setRefSpecs(new RefSpec(commitId.name() + ":" + ref))
                        // Without the lease, a branch deleted meanwhile would be created again.
                        .setRefLeaseSpecs(new RefLeaseSpec(ref, snapshot.commitId().name()))
                        .setCredentialsProvider(provider(url, credentials))
                        .setTransportConfigCallback(
                                new HostAllowlist(properties)
                                        .transportConfig(
                                                properties.getMaxSize().toBytes(), stopped::get))
                        .setTimeout(timeoutSeconds(properties))
                        .setProgressMonitor(monitor);
        GitImportException problem;
        try {
            for (var result :
                    InterruptibleLookup.run(
                            push::call, properties.getTimeout(), () -> false, stopped)) {
                checkAccepted(result.getRemoteUpdate(ref), snapshot, result.getMessages());
            }
            return;
        } catch (TimeoutException _) {
            problem = GitImportProblems.pushUnanswered(snapshot.branch());
        } catch (ExecutionException e) {
            problem =
                    monitor.exceededLimit() != null
                            ? monitor.exceededLimit()
                            : GitImportProblems.translate(e, url, properties);
            if (problem.getProblem() == Problem.TIME_LIMIT_EXCEEDED) {
                problem = GitImportProblems.pushUnanswered(snapshot.branch());
            } else if (problem.getProblem() == Problem.REPOSITORY_NOT_ACCESSIBLE) {
                problem = GitImportProblems.pushRejected(snapshot.branch(), "");
            }
        }
        // The answer can get lost although the host accepted the commit.
        if (!isBranchAt(commitId, snapshot, credentials)) {
            throw problem;
        }
    }

    private boolean isBranchAt(ObjectId commitId, Snapshot snapshot, GitCredentials credentials) {
        var url = snapshot.url();
        try {
            var branch =
                    GitBranchResolver.refs(
                                    url,
                                    remoteOf(url),
                                    provider(url, credentials),
                                    new HostAllowlist(properties),
                                    properties,
                                    () -> false)
                            .get(Constants.R_HEADS + snapshot.branch());
            return branch != null && commitId.equals(branch.getObjectId());
        } catch (GitImportException e) {
            log.info("Could not check the push to {}: {}", url, e.getMessage());
            return false;
        }
    }

    private static void checkAccepted(
            RemoteRefUpdate update, Snapshot snapshot, String hostMessages) {
        switch (update.getStatus()) {
            case OK, UP_TO_DATE -> {}
            case REJECTED_NONFASTFORWARD, REJECTED_REMOTE_CHANGED ->
                    throw GitImportProblems.branchChanged(snapshot.branch());
            default -> {
                log.info(
                        "Push to {}, branch {} refused: {} {}",
                        snapshot.url(),
                        snapshot.branch(),
                        update.getStatus(),
                        update.getMessage());
                throw GitImportProblems.pushRejected(
                        snapshot.branch(),
                        hostMessages.isBlank()
                                ? Objects.toString(update.getMessage(), "")
                                : hostMessages);
            }
        }
    }

    private record Snapshot(
            Path directory,
            URI url,
            String branch,
            ObjectId commitId,
            GitTreeReader reader,
            LimitingProgressMonitor monitor,
            GitImportProperties properties)
            implements GitSnapshot {
        @Override
        public GitPreview index() {
            try (var git = Git.open(directory.toFile())) {
                return reader.index(git.getRepository(), commitId, monitor);
            } catch (IOException | JGitInternalException e) {
                throw GitImportProblems.translate(e, url, properties);
            }
        }

        @Override
        public GitFolder readFolder(String path) {
            var exact = path == null ? "" : path;
            return read(reader.hasFolder(exact) ? exact : folderPath(exact), GitFile::isImportable);
        }

        GitFolder read(String path, Predicate<String> filter) {
            try (var git = Git.open(directory.toFile())) {
                var files =
                        reader.readFiles(git.getRepository(), commitId, path, filter, properties);
                log.info(
                        "Read {} file(s) from {}, branch {}, folder {}, commit {}.",
                        files.size(),
                        url,
                        branch,
                        path,
                        commitId.name());
                return new GitFolder(branch, path, commitId.name(), files);
            } catch (IOException | JGitInternalException e) {
                throw GitImportProblems.translate(e, url, properties);
            }
        }

        @Override
        public long size() {
            try {
                return PathUtils.sizeOfDirectory(directory);
            } catch (IOException | UncheckedIOException e) {
                log.warn("Could not read the size of {}.", directory, e);
                return properties.getMaxSize().toBytes();
            }
        }

        @Override
        public void close() {
            GitTempDirectories.deleteQuietly(directory);
        }
    }

    private Snapshot fetch(
            GitSource source, GitCredentials credentials, BooleanSupplier cancelled) {
        var repositoryUrl = source.repositoryUrl();
        var remote = remoteOf(repositoryUrl);
        var credentialsProvider = provider(repositoryUrl, credentials);
        Snapshot snapshot = null;
        var allowlist = new HostAllowlist(properties);
        allowlist.check(repositoryUrl);

        var directory = tempDirectories.create();
        // Created before ls-remote, so that the time limit covers the whole read.
        var monitor = new LimitingProgressMonitor(properties, directory, cancelled);
        try (var git = Git.init().setBare(true).setDirectory(directory.toFile()).call()) {
            var repository = git.getRepository();
            // Background GC can still hold gc.log.lock when the import deletes the repository.
            repository.getConfig().setBoolean("gc", null, "autoDetach", false);
            var refs =
                    GitBranchResolver.list(
                            repositoryUrl,
                            remote,
                            credentialsProvider,
                            allowlist,
                            properties,
                            cancelled);
            var branch = GitBranchResolver.resolve(refs, source.branch());
            monitor.stopIfCancelled();
            var ref = Constants.R_HEADS + branch;
            git.fetch()
                    .setRemote(remote)
                    .setRefSpecs(new RefSpec("+" + ref + ":" + ref))
                    .setDepth(1)
                    .setTagOpt(TagOpt.NO_TAGS)
                    .setCredentialsProvider(credentialsProvider)
                    .setTransportConfigCallback(allowlist.transportConfig())
                    .setTimeout(timeoutSeconds(properties))
                    .setProgressMonitor(monitor)
                    .call();
            monitor.checkAfterFetch();
            var commitId = repository.resolve(ref);
            if (commitId == null) {
                throw GitImportProblems.branchNotFound(branch);
            }
            snapshot =
                    new Snapshot(
                            directory,
                            repositoryUrl,
                            branch,
                            commitId,
                            new GitTreeReader(),
                            monitor,
                            properties);
            return snapshot;
        } catch (GitAPIException | JGitInternalException | IOException e) {
            monitor.stopIfCancelled();
            throw monitor.exceededLimit() != null
                    ? monitor.exceededLimit()
                    : GitImportProblems.translate(e, repositoryUrl, properties);
        } finally {
            if (snapshot == null) {
                GitTempDirectories.deleteQuietly(directory);
            }
        }
    }

    /** Returns the timeout as JGit takes it for a single read from the Git host: whole seconds. */
    static int timeoutSeconds(GitImportProperties properties) {
        return (int) Math.clamp(properties.getTimeout().toSeconds(), 1, Integer.MAX_VALUE);
    }

    /** Returns the URL with a lower case scheme, which JGit needs to pick its transport. */
    private static String remoteOf(URI repositoryUrl) {
        var url = repositoryUrl.toString();
        var scheme = repositoryUrl.getScheme();
        return scheme == null
                ? url
                : scheme.toLowerCase(Locale.ROOT) + url.substring(scheme.length());
    }

    /** Returns the folder as JGit expects it: without surrounding white space and slashes. */
    private static String folderPath(String path) {
        return path == null ? "" : path.strip().replaceAll("^/+|/+$", "");
    }
}
