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

package org.rdfarchitect.desktop;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps other web pages the user opens out of the desktop backend.
 *
 * <ul>
 *   <li>The {@code Host} header has to name the loopback address and port of the backend, against
 *       DNS rebinding: a page pointing a host name of its own at {@code 127.0.0.1} could otherwise
 *       read every answer.
 *   <li>A request that can change something must come from the backend's own origin, port included.
 *       SameSite treats {@code 127.0.0.1} on another port as the same site, so a page of another
 *       local server, possibly another user's, would otherwise send the access cookie along. The
 *       access token alone does not stop it.
 * </ul>
 */
public class LocalRequestFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(LocalRequestFilter.class);

    private static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]");
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        var port = request.getLocalPort();
        var host = request.getHeader(HttpHeaders.HOST);
        if (!isLoopbackAuthority(host, port)) {
            logger.warn("Refused a request for host \"{}\".", host);
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Unknown host");
            return;
        }
        var origin = request.getHeader(HttpHeaders.ORIGIN);
        if (!SAFE_METHODS.contains(request.getMethod().toUpperCase(Locale.ROOT))
                && origin != null
                && !isLoopbackOrigin(origin, port)) {
            logger.warn("Refused a {} request from origin \"{}\".", request.getMethod(), origin);
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Foreign origin");
            return;
        }
        filterChain.doFilter(request, response);
    }

    static boolean isLoopbackAuthority(String authority, int port) {
        if (authority == null) {
            return false;
        }
        var lowered = authority.toLowerCase(Locale.ROOT);
        var suffix = ":" + port;
        if (!lowered.endsWith(suffix)) {
            return false;
        }
        return LOOPBACK_HOSTS.contains(lowered.substring(0, lowered.length() - suffix.length()));
    }

    static boolean isLoopbackOrigin(String origin, int port) {
        var prefix = "http://";
        return origin.regionMatches(true, 0, prefix, 0, prefix.length())
                && isLoopbackAuthority(origin.substring(prefix.length()), port);
    }
}
