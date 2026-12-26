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

package org.rdfarchitect.services.git.importing;

import lombok.experimental.UtilityClass;

import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/** Checks the repository URLs an import from Git may fetch from. */
@UtilityClass
public class GitRepositoryUrls {

    private static final Set<String> SCHEMES = Set.of("https", "http");

    /**
     * Checks that a repository URL is an https or http URL with a host, without credentials, query
     * or fragment.
     *
     * @param repositoryUrl the URL as the user entered it
     * @return the URL without surrounding white space
     * @throws GitImportException if the URL is not an https or http URL with a host, or contains
     *     credentials, a query or a fragment
     */
    public URI check(String repositoryUrl) {
        var trimmed = repositoryUrl == null ? "" : repositoryUrl.strip();
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException _) {
            throw invalidUrl();
        }
        var scheme = uri.getScheme();
        if (scheme == null
                || !SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))
                || uri.getHost() == null) {
            throw invalidUrl();
        }
        // A clone URL needs neither; rejecting them keeps tokens in a query out of the Git link.
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw invalidUrl();
        }
        // Rejected so that credentials can neither reach the log nor be sent to the Git host.
        if (uri.getRawUserInfo() != null) {
            throw new GitImportException(
                    Problem.URL_WITH_CREDENTIALS,
                    "The URL contains credentials. Remove them from the URL and enter the token in"
                            + " the Token field.");
        }
        return uri;
    }

    private GitImportException invalidUrl() {
        return new GitImportException(
                Problem.INVALID_URL,
                "Enter the https:// or http:// clone URL of the repository, e.g."
                        + " https://github.com/owner/repository.git.");
    }
}
