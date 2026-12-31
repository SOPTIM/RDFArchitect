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

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;
import org.springframework.util.unit.DataSize;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Finds out which branch of a remote repository to read, before anything is fetched. */
@UtilityClass
class GitBranchResolver {

    /** The refs are held in memory, so far less is allowed than for a fetch to the disk. */
    private static final long MAX_BYTES = DataSize.ofMegabytes(32).toBytes();

    /**
     * Lists the branches within the time limit of an import and a limit on the size of the answer.
     *
     * @throws org.rdfarchitect.exception.git.GitImportException if the repository cannot be read or
     *     a limit is exceeded
     * @throws java.util.concurrent.CancellationException if the caller cancelled
     */
    GitBranches list(
            URI repositoryUrl,
            String remote,
            CredentialsProvider credentialsProvider,
            HostAllowlist allowlist,
            GitImportProperties properties,
            BooleanSupplier cancelled) {
        return branchesOf(
                refs(repositoryUrl, remote, credentialsProvider, allowlist, properties, cancelled));
    }

    /**
     * Reads the refs like {@link #list}.
     *
     * @return the refs by their full name
     */
    Map<String, Ref> refs(
            URI repositoryUrl,
            String remote,
            CredentialsProvider credentialsProvider,
            HostAllowlist allowlist,
            GitImportProperties properties,
            BooleanSupplier cancelled) {
        var maxBytes = Math.min(MAX_BYTES, properties.getMaxSize().toBytes());
        var stopped = new AtomicBoolean();
        var command =
                Git.lsRemoteRepository()
                        .setRemote(remote)
                        .setCredentialsProvider(credentialsProvider)
                        .setTransportConfigCallback(
                                allowlist.transportConfig(maxBytes, stopped::get))
                        .setTimeout(JGitRepositoryAdapter.timeoutSeconds(properties));
        try {
            return InterruptibleLookup.run(
                    command::callAsMap, properties.getTimeout(), cancelled, stopped);
        } catch (TimeoutException _) {
            throw GitImportProblems.timeLimitExceeded(properties);
        } catch (ExecutionException e) {
            throw GitImportProblems.translate(e, repositoryUrl, properties);
        }
    }

    private GitBranches branchesOf(Map<String, Ref> refs) {
        var head = refs.get(Constants.HEAD);
        var branches =
                refs.keySet().stream()
                        .filter(name -> name.startsWith(Constants.R_HEADS))
                        .map(Repository::shortenRefName)
                        .sorted()
                        .toList();
        var defaultBranch =
                head != null && head.isSymbolic()
                        ? Repository.shortenRefName(head.getTarget().getName())
                        : null;
        return new GitBranches(
                branches,
                defaultBranch != null && branches.contains(defaultBranch) ? defaultBranch : null);
    }

    String resolve(GitBranches refs, String branch) {
        if (branch.startsWith(Constants.R_HEADS)) {
            branch = branch.substring(Constants.R_HEADS.length());
        }
        if (!branch.isEmpty()) {
            if (!refs.branches().contains(branch)) {
                throw GitImportProblems.branchNotFound(branch);
            }
            return branch;
        }
        if (refs.defaultBranch() == null) {
            throw GitImportProblems.noDefaultBranch();
        }
        return refs.defaultBranch();
    }
}
