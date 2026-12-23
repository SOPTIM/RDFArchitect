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
import org.eclipse.jgit.api.TransportConfigCallback;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;

import java.net.URI;
import java.util.Map;

/** Finds out which branch of a remote repository to read, before anything is fetched. */
@UtilityClass
class GitBranchResolver {

    GitBranches list(
            URI repositoryUrl,
            String remote,
            CredentialsProvider credentialsProvider,
            TransportConfigCallback transportConfig,
            GitImportProperties properties) {
        Map<String, Ref> refs;
        try {
            refs =
                    Git.lsRemoteRepository()
                            .setRemote(remote)
                            .setCredentialsProvider(credentialsProvider)
                            .setTransportConfigCallback(transportConfig)
                            .setTimeout(JGitRepositoryAdapter.timeoutSeconds(properties))
                            .callAsMap();
        } catch (GitAPIException | JGitInternalException e) {
            throw GitImportProblems.translate(e, repositoryUrl, properties);
        }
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
