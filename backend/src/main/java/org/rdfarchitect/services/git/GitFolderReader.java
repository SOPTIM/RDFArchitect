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

package org.rdfarchitect.services.git;

import lombok.RequiredArgsConstructor;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.InvalidRemoteException;
import org.eclipse.jgit.errors.NoRemoteRepositoryException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.EmptyProgressMonitor;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.TagOpt;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.FileUtils;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.rdf.RDFFileLanguages;
import org.rdfarchitect.services.git.GitImportException.Reason;
import org.rdfarchitect.services.update.graph.InMemoryMultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import javax.net.ssl.SSLException;

/**
 * Reads the importable files of one folder of a Git repository. Fetches only the newest commit of
 * one branch into a temporary bare repository, which is deleted again before returning.
 */
@Component
@RequiredArgsConstructor
public class GitFolderReader {

    private static final Logger logger = LoggerFactory.getLogger(GitFolderReader.class);

    // Git hosts take any user name together with a token as password. GitLab needs one that is
    // not empty.
    private static final String TOKEN_USER_NAME = "oauth2";

    private static final String ZIP_EXTENSION = ".zip";

    private final GitImportProperties properties;

    /**
     * Reads the files directly in a folder of a branch that the schema import accepts.
     *
     * @param repositoryUrl the checked https or http URL of the repository
     * @param branch the branch, empty or {@code null} for the default branch
     * @param path the folder, empty or {@code null} for the repository root
     * @param token the access token, empty or {@code null} for a public repository
     * @return the files with the branch and commit they were read from
     * @throws GitImportException if the files cannot be read
     */
    public GitFolder read(URI repositoryUrl, String branch, String path, String token) {
        var folderPath = normalizePath(path);
        var credentials =
                token == null || token.isBlank()
                        ? null
                        : new UsernamePasswordCredentialsProvider(TOKEN_USER_NAME, token.strip());
        var limits = new Limits(properties.getTimeout(), properties.getMaxSize().toBytes());
        var branchName = resolveBranch(repositoryUrl, branch, credentials, limits);

        Path directory;
        try {
            directory = Files.createTempDirectory("rdfa-git-import-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (var git = Git.init().setBare(true).setDirectory(directory.toFile()).call()) {
            var repository = git.getRepository();
            var monitor = new LimitingMonitor(limits, directory);
            var ref = Constants.R_HEADS + branchName;
            git.fetch()
                    .setRemote(repositoryUrl.toString())
                    .setRefSpecs(new RefSpec("+" + ref + ":" + ref))
                    .setDepth(1)
                    .setTagOpt(TagOpt.NO_TAGS)
                    .setCredentialsProvider(credentials)
                    .setTimeout(limits.ioTimeoutSeconds())
                    .setProgressMonitor(monitor)
                    .call();
            if (limits.exceeded() != null) {
                throw limitExceeded(limits);
            }
            var commitId = repository.resolve(ref);
            if (commitId == null) {
                throw branchNotFound(branchName);
            }
            var files = readFolder(repository, commitId, folderPath, limits);
            logger.info(
                    "Read {} file(s) from {}, branch {}, folder \"{}\", commit {}.",
                    files.size(),
                    repositoryUrl,
                    branchName,
                    folderPath,
                    commitId.name());
            return new GitFolder(branchName, folderPath, commitId.name(), files);
        } catch (GitAPIException | IOException e) {
            throw translate(e, limits, repositoryUrl);
        } finally {
            deleteQuietly(directory);
        }
    }

    /**
     * Returns the folder path without leading and trailing slashes.
     *
     * @throws GitImportException if a segment of the path is {@code .} or {@code ..}
     */
    static String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        var segments =
                Arrays.stream(path.strip().replace('\\', '/').split("/"))
                        .filter(segment -> !segment.isEmpty())
                        .toList();
        if (segments.stream().anyMatch(segment -> segment.equals(".") || segment.equals(".."))) {
            throw pathNotFound(path.strip());
        }
        return String.join("/", segments);
    }

    private String resolveBranch(
            URI repositoryUrl, String branch, CredentialsProvider credentials, Limits limits) {
        Map<String, Ref> refs;
        try {
            refs =
                    Git.lsRemoteRepository()
                            .setRemote(repositoryUrl.toString())
                            .setCredentialsProvider(credentials)
                            .setTimeout(limits.ioTimeoutSeconds())
                            .callAsMap();
        } catch (GitAPIException e) {
            throw translate(e, limits, repositoryUrl);
        }
        var requested = branch == null ? "" : branch.strip();
        if (requested.startsWith(Constants.R_HEADS)) {
            requested = requested.substring(Constants.R_HEADS.length());
        }
        if (!requested.isEmpty()) {
            if (!refs.containsKey(Constants.R_HEADS + requested)) {
                throw branchNotFound(requested);
            }
            return requested;
        }
        var head = refs.get(Constants.HEAD);
        if (head == null || !head.isSymbolic()) {
            throw new GitImportException(
                    Reason.BRANCH_NOT_FOUND,
                    "The repository does not name a default branch. Enter the branch.");
        }
        return Repository.shortenRefName(head.getTarget().getName());
    }

    private static List<MultipartFile> readFolder(
            Repository repository, ObjectId commitId, String path, Limits limits)
            throws IOException {
        try (var revWalk = new RevWalk(repository)) {
            ObjectId folder = revWalk.parseCommit(commitId).getTree();
            if (!path.isEmpty()) {
                try (var walk = TreeWalk.forPath(repository, path, folder)) {
                    if (walk == null || !FileMode.TREE.equals(walk.getFileMode(0))) {
                        throw pathNotFound(path);
                    }
                    folder = walk.getObjectId(0);
                }
            }
            var files = new ArrayList<MultipartFile>();
            var size = 0L;
            try (var walk = new TreeWalk(repository)) {
                walk.addTree(folder);
                walk.setRecursive(false);
                while (walk.next()) {
                    var name = walk.getNameString();
                    if (!isFile(walk.getFileMode(0)) || !isImportable(name)) {
                        continue;
                    }
                    var loader = repository.open(walk.getObjectId(0), Constants.OBJ_BLOB);
                    size += loader.getSize();
                    if (size > limits.maxBytes()) {
                        throw sizeLimitExceeded(limits);
                    }
                    try (var content = loader.openStream()) {
                        files.add(InMemoryMultipartFile.of(name, content));
                    }
                }
            }
            if (files.isEmpty()) {
                throw new GitImportException(
                        Reason.NO_IMPORTABLE_FILES,
                        "The folder \"%s\" holds no RDFS files or zip archives. Subfolders are not searched."
                                .formatted(path.isEmpty() ? "/" : path));
            }
            return files;
        }
    }

    private static boolean isFile(FileMode mode) {
        return FileMode.REGULAR_FILE.equals(mode) || FileMode.EXECUTABLE_FILE.equals(mode);
    }

    private static boolean isImportable(String fileName) {
        return RDFFileLanguages.of(fileName) != null
                || fileName.toLowerCase(Locale.ROOT).endsWith(ZIP_EXTENSION);
    }

    /**
     * Turns what went wrong while talking to the Git host into a problem the user can act on. The
     * message of the cause is not passed on: it is not meant for the user.
     */
    private static GitImportException translate(Exception e, Limits limits, URI repositoryUrl) {
        if (e instanceof GitImportException gitImportException) {
            return gitImportException;
        }
        if (limits.exceeded() != null) {
            return limitExceeded(limits);
        }
        if (hasCause(e, InterruptedIOException.class)) {
            return timeLimitExceeded(limits);
        }
        if (hasCause(e, UnknownHostException.class)
                || hasCause(e, ConnectException.class)
                || hasCause(e, NoRouteToHostException.class)
                || hasCause(e, SSLException.class)) {
            logger.info("Git host of {} not reachable: {}", repositoryUrl, e.getMessage());
            return new GitImportException(
                    Reason.HOST_NOT_REACHABLE,
                    "The Git host " + repositoryUrl.getHost() + " cannot be reached.",
                    e);
        }
        logger.info("Repository {} not accessible: {}", repositoryUrl, e.getMessage());
        var hint =
                e instanceof InvalidRemoteException
                                || hasCause(e, NoRemoteRepositoryException.class)
                        ? ""
                        : " For a private repository, check the token.";
        return new GitImportException(
                Reason.REPOSITORY_NOT_ACCESSIBLE,
                "The repository was not found or cannot be accessed." + hint,
                e);
    }

    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        for (var cause = throwable; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    private static GitImportException branchNotFound(String branch) {
        return new GitImportException(
                Reason.BRANCH_NOT_FOUND, "The branch \"" + branch + "\" does not exist.");
    }

    private static GitImportException pathNotFound(String path) {
        return new GitImportException(
                Reason.PATH_NOT_FOUND, "The folder \"" + path + "\" does not exist in the branch.");
    }

    /** Returns the problem for the limit the fetch ran out of. */
    private static GitImportException limitExceeded(Limits limits) {
        return limits.exceeded() == Reason.SIZE_LIMIT_EXCEEDED
                ? sizeLimitExceeded(limits)
                : timeLimitExceeded(limits);
    }

    private static GitImportException timeLimitExceeded(Limits limits) {
        return new GitImportException(
                Reason.TIME_LIMIT_EXCEEDED,
                "Fetching the repository took longer than %d seconds."
                        .formatted(limits.timeout().toSeconds()));
    }

    private static GitImportException sizeLimitExceeded(Limits limits) {
        return new GitImportException(
                Reason.SIZE_LIMIT_EXCEEDED,
                "The repository is larger than the %d MB the server allows for an import."
                        .formatted(limits.maxBytes() / (1024 * 1024)));
    }

    private static void deleteQuietly(Path directory) {
        try {
            FileUtils.delete(
                    directory.toFile(),
                    FileUtils.RECURSIVE | FileUtils.RETRY | FileUtils.SKIP_MISSING);
        } catch (IOException e) {
            logger.warn("Could not delete the temporary repository {}.", directory, e);
        }
    }

    /** The time and size an import may take, and which of them it ran out of. */
    private static final class Limits {

        private final Duration timeout;
        private final Instant deadline;
        private final long maxBytes;
        private Reason exceeded;

        Limits(Duration timeout, long maxBytes) {
            this.timeout = timeout;
            this.deadline = Instant.now().plus(timeout);
            this.maxBytes = maxBytes;
        }

        Duration timeout() {
            return timeout;
        }

        long maxBytes() {
            return maxBytes;
        }

        Reason exceeded() {
            return exceeded;
        }

        /** The time left as a timeout for a single read from the Git host, at least a second. */
        int ioTimeoutSeconds() {
            var left = Duration.between(Instant.now(), deadline).toSeconds();
            return (int) Math.clamp(left, 1, Integer.MAX_VALUE);
        }

        boolean isTimeUp() {
            return Instant.now().isAfter(deadline);
        }

        void exceed(Reason reason) {
            exceeded = reason;
        }
    }

    /**
     * Stops a fetch that runs out of time or downloads more than allowed. JGit asks it between the
     * objects it receives; the size of the repository directory is checked at most every few
     * hundred milliseconds.
     */
    private static final class LimitingMonitor extends EmptyProgressMonitor {

        private static final Duration SIZE_CHECK_INTERVAL = Duration.ofMillis(250);

        private final Limits limits;
        private final Path directory;
        private Instant nextSizeCheck = Instant.now();

        LimitingMonitor(Limits limits, Path directory) {
            this.limits = limits;
            this.directory = directory;
        }

        @Override
        public boolean isCancelled() {
            if (limits.isTimeUp()) {
                limits.exceed(Reason.TIME_LIMIT_EXCEEDED);
                return true;
            }
            var now = Instant.now();
            if (now.isAfter(nextSizeCheck)) {
                nextSizeCheck = now.plus(SIZE_CHECK_INTERVAL);
                if (sizeOf(directory) > limits.maxBytes()) {
                    limits.exceed(Reason.SIZE_LIMIT_EXCEEDED);
                    return true;
                }
            }
            return false;
        }

        private static long sizeOf(Path directory) {
            try (Stream<Path> paths = Files.walk(directory)) {
                return paths.filter(Files::isRegularFile)
                        .mapToLong(
                                path -> {
                                    try {
                                        return Files.size(path);
                                    } catch (IOException _) {
                                        return 0;
                                    }
                                })
                        .sum();
            } catch (IOException | UncheckedIOException _) {
                return 0;
            }
        }
    }
}
