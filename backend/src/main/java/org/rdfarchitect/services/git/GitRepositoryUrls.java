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

import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.services.git.GitImportException.Reason;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/** Checks the repository URLs an import from Git may fetch from. */
@Component
@RequiredArgsConstructor
public class GitRepositoryUrls {

    private static final Set<String> SCHEMES = Set.of("https", "http");

    private final GitImportProperties properties;

    /**
     * Checks a repository URL against the rules of the import and the hosts the configuration
     * allows.
     *
     * @param repositoryUrl the URL as the user entered it
     * @return the URL, without surrounding white space
     * @throws GitImportException if the URL is not an https or http URL, contains credentials or
     *     names a host that is not allowed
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
                || uri.getRawAuthority() == null) {
            throw invalidUrl();
        }
        if (uri.getRawUserInfo() != null) {
            throw new GitImportException(
                    Reason.URL_WITH_CREDENTIALS,
                    "The URL contains credentials. Remove them from the URL and enter the token in"
                            + " the Token field.");
        }
        if (uri.getHost() == null) {
            throw invalidUrl();
        }
        if (!isAllowed(uri.getHost())) {
            throw new GitImportException(
                    Reason.HOST_NOT_ALLOWED,
                    "The server does not allow imports from " + uri.getHost() + ".");
        }
        return uri;
    }

    private boolean isAllowed(String host) {
        var allowedHosts = properties.getAllowedHosts();
        return allowedHosts.isEmpty()
                || allowedHosts.stream()
                        .anyMatch(allowed -> allowed.strip().equalsIgnoreCase(host));
    }

    private static GitImportException invalidUrl() {
        return new GitImportException(
                Reason.INVALID_URL,
                "Enter the https:// or http:// clone URL of the repository, e.g."
                        + " https://github.com/owner/repository.git.");
    }
}
