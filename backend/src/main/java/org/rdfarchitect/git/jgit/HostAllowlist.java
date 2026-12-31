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

import org.eclipse.jgit.api.TransportConfigCallback;
import org.eclipse.jgit.transport.TransportHttp;
import org.eclipse.jgit.transport.http.HttpConnection;
import org.eclipse.jgit.transport.http.HttpConnectionFactory;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;

import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * The hosts JGit may connect to, from {@code git.import.allowed-hosts}. An empty list allows every
 * host. Checks the entered URL before anything is sent, and every HTTP connection of a fetch, so
 * that a redirect cannot lead to another host either.
 */
final class HostAllowlist {

    private final List<String> hosts;

    HostAllowlist(GitImportProperties properties) {
        this.hosts =
                properties.getAllowedHosts().stream()
                        .map(host -> host.strip().toLowerCase(Locale.ROOT))
                        .filter(host -> !host.isEmpty())
                        .toList();
    }

    /**
     * Rejects a repository URL whose host is not allowed.
     *
     * @throws GitImportException with the problem {@code HOST_NOT_ALLOWED}
     */
    void check(URI repositoryUrl) {
        if (!isAllowed(repositoryUrl.getHost())) {
            throw GitImportProblems.hostNotAllowed(repositoryUrl.getHost());
        }
    }

    /** Returns the callback that makes JGit's HTTP connections check their host. */
    TransportConfigCallback transportConfig() {
        return transport -> {
            if (transport instanceof TransportHttp http) {
                http.setHttpConnectionFactory(checking(http.getHttpConnectionFactory()));
            }
        };
    }

    /**
     * Returns the callback that also limits how much JGit's HTTP connections read together and ends
     * them once they are stopped.
     */
    TransportConfigCallback transportConfig(long maxBytes, BooleanSupplier stopped) {
        return transport -> {
            if (transport instanceof TransportHttp http) {
                http.setHttpConnectionFactory(
                        checking(new LimitingConnectionFactory(maxBytes, stopped)));
            }
        };
    }

    private HttpConnectionFactory checking(HttpConnectionFactory factory) {
        return hosts.isEmpty() ? factory : new CheckingConnectionFactory(factory);
    }

    private boolean isAllowed(String host) {
        return hosts.isEmpty() || (host != null && hosts.contains(host.toLowerCase(Locale.ROOT)));
    }

    /** Thrown by a connection to a host that is not allowed, before it is opened. */
    static final class HostNotAllowedException extends IOException {

        private final String host;

        HostNotAllowedException(String host) {
            super("Host not allowed: " + host);
            this.host = host;
        }

        String host() {
            return host;
        }
    }

    /** Creates each connection, including those of redirects, only for an allowed host. */
    private final class CheckingConnectionFactory implements HttpConnectionFactory {

        private final HttpConnectionFactory delegate;

        private CheckingConnectionFactory(HttpConnectionFactory delegate) {
            this.delegate = delegate;
        }

        @Override
        public HttpConnection create(URL url) throws IOException {
            requireAllowed(url);
            return delegate.create(url);
        }

        @Override
        public HttpConnection create(URL url, Proxy proxy) throws IOException {
            requireAllowed(url);
            return delegate.create(url, proxy);
        }

        private void requireAllowed(URL url) throws HostNotAllowedException {
            if (!isAllowed(url.getHost())) {
                throw new HostNotAllowedException(url.getHost());
            }
        }
    }
}
