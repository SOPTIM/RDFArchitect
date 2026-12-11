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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.services.git.GitImportException.Reason;

import java.util.List;

class GitRepositoryUrlsTest {

    @Test
    void check_httpsUrl_returnsUrl() {
        var urls = urlsAllowing(List.of());

        var uri = urls.check("  https://github.com/entsoe/CGMES-AP.git ");

        assertThat(uri).hasToString("https://github.com/entsoe/CGMES-AP.git");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://oauth2:glpat-secret@gitlab.example.com/group/project.git",
                "https://glpat-secret@gitlab.example.com/group/project.git"
            })
    void check_urlWithCredentials_isRejected(String url) {
        var urls = urlsAllowing(List.of());

        assertThatThrownBy(() -> urls.check(url))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> {
                            assertThat(e.getReason()).isEqualTo(Reason.URL_WITH_CREDENTIALS);
                            assertThat(e.getMessage()).doesNotContain("glpat-secret");
                        });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "file:///srv/git/profiles.git",
                "/srv/git/profiles.git",
                "ssh://git@github.com/entsoe/CGMES-AP.git",
                "git@github.com:entsoe/CGMES-AP.git",
                "https://",
                ""
            })
    void check_noHttpUrl_isRejected(String url) {
        var urls = urlsAllowing(List.of());

        assertThatThrownBy(() -> urls.check(url))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.INVALID_URL));
    }

    @Test
    void check_hostNotInAllowList_isRejected() {
        var urls = urlsAllowing(List.of("gitlab.example.com"));

        assertThatThrownBy(() -> urls.check("https://github.com/entsoe/CGMES-AP.git"))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.HOST_NOT_ALLOWED));
    }

    @Test
    void check_hostInAllowList_ignoresCase() {
        var urls = urlsAllowing(List.of("GitLab.Example.com"));

        var uri = urls.check("https://gitlab.example.com/group/project.git");

        assertThat(uri.getHost()).isEqualTo("gitlab.example.com");
    }

    private static GitRepositoryUrls urlsAllowing(List<String> allowedHosts) {
        var properties = new GitImportProperties();
        properties.setAllowedHosts(allowedHosts);
        return new GitRepositoryUrls(properties);
    }
}
