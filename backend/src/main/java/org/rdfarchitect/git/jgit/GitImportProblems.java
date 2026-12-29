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

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.URI;
import java.net.UnknownHostException;

import javax.net.ssl.SSLException;

/** Builds the {@link GitImportException}s of the JGit adapter, with messages for the user. */
@UtilityClass
@Slf4j
class GitImportProblems {

    private static final long MEGABYTE = 1024L * 1024L;

    /**
     * Turns what went wrong while talking to the Git host into a problem the user can act on. The
     * message of the cause is not passed on: it is not meant for the user.
     */
    GitImportException translate(Exception e, URI repositoryUrl, GitImportProperties properties) {
        var hostNotAllowed = causeOf(e, HostAllowlist.HostNotAllowedException.class);
        if (hostNotAllowed != null) {
            log.info(
                    "Git host of {} redirected to {}, which is not allowed.",
                    repositoryUrl,
                    hostNotAllowed.host());
            return hostNotAllowed(hostNotAllowed.host());
        }
        if (hasCause(e, LimitingConnectionFactory.AnswerTooLargeException.class)) {
            return tooManyRefs();
        }
        if (hasCause(e, InterruptedIOException.class)) {
            return timeLimitExceeded(properties);
        }
        if (hasCause(e, SSLException.class)) {
            log.info("TLS connection to {} failed: {}", repositoryUrl, e.getMessage());
            return new GitImportException(
                    Problem.HOST_NOT_REACHABLE,
                    "No secure connection to the Git host "
                            + repositoryUrl.getHost()
                            + " could be made, e.g. because the server does not trust its"
                            + " certificate.",
                    e);
        }
        if (hasCause(e, UnknownHostException.class)
                || hasCause(e, ConnectException.class)
                || hasCause(e, NoRouteToHostException.class)) {
            log.info("Git host of {} not reachable: {}", repositoryUrl, e.getMessage());
            return new GitImportException(
                    Problem.HOST_NOT_REACHABLE,
                    "The Git host " + repositoryUrl.getHost() + " cannot be reached.",
                    e);
        }
        log.info("Repository {} not accessible: {}", repositoryUrl, e.getMessage());
        // Git hosts answer "not found" also when a token lacks access, so the hint is always given.
        return new GitImportException(
                Problem.REPOSITORY_NOT_ACCESSIBLE,
                "The repository was not found or cannot be accessed. For a private repository,"
                        + " check the token.",
                e);
    }

    GitImportException hostNotAllowed(String host) {
        return new GitImportException(
                Problem.HOST_NOT_ALLOWED,
                "The server does not allow importing from the Git host " + host + ".");
    }

    GitImportException branchNotFound(String branch) {
        return new GitImportException(
                Problem.BRANCH_NOT_FOUND, "The branch \"" + branch + "\" does not exist.");
    }

    GitImportException noDefaultBranch() {
        return new GitImportException(
                Problem.BRANCH_NOT_FOUND,
                "The repository does not name a default branch. Enter the branch.");
    }

    GitImportException ambiguousName() {
        return new GitImportException(
                Problem.AMBIGUOUS_NAME,
                "Two Git folders or files have the same decoded name. Rename one of them before importing.");
    }

    GitImportException pathNotFound(String path) {
        return new GitImportException(
                Problem.PATH_NOT_FOUND,
                "The folder \"" + path + "\" does not exist in the branch.");
    }

    GitImportException sizeLimitExceeded(GitImportProperties properties) {
        return new GitImportException(
                Problem.SIZE_LIMIT_EXCEEDED,
                "The repository is larger than the %d MB the server allows for an import."
                        .formatted(Math.ceilDiv(properties.getMaxSize().toBytes(), MEGABYTE)));
    }

    private GitImportException tooManyRefs() {
        return new GitImportException(
                Problem.SIZE_LIMIT_EXCEEDED,
                "The repository has more branches and tags than the server allows.");
    }

    GitImportException timeLimitExceeded(GitImportProperties properties) {
        return new GitImportException(
                Problem.TIME_LIMIT_EXCEEDED,
                "Fetching the repository took longer than %d seconds."
                        .formatted(properties.getTimeout().toSeconds()));
    }

    private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        return causeOf(throwable, type) != null;
    }

    private <T extends Throwable> T causeOf(Throwable throwable, Class<T> type) {
        for (var cause = throwable; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return type.cast(cause);
            }
        }
        return null;
    }
}
