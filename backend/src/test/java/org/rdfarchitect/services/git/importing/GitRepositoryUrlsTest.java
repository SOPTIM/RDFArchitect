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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.exception.git.GitImportException;

class GitRepositoryUrlsTest {

    @Test
    void check_httpsUrl_returnsUrl() {
        var uri = GitRepositoryUrls.check("  https://github.com/entsoe/CGMES-AP.git ");

        assertThat(uri).hasToString("https://github.com/entsoe/CGMES-AP.git");
    }

    @Test
    void check_upperCaseScheme_returnsLowerCaseScheme() {
        var uri = GitRepositoryUrls.check("HTTPS://github.com/entsoe/CGMES-AP.git");

        assertThat(uri).hasToString("https://github.com/entsoe/CGMES-AP.git");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "file:///srv/git/profiles.git",
                "/srv/git/profiles.git",
                "ssh://git@github.com/entsoe/CGMES-AP.git",
                "git@github.com:entsoe/CGMES-AP.git",
                "https://",
                "https://user:token@github.com/entsoe/CGMES-AP.git",
                ""
            })
    void check_noHttpUrlOrCredentials_isRejected(String url) {
        assertThatThrownBy(() -> GitRepositoryUrls.check(url))
                .isInstanceOf(GitImportException.class);
    }
}
