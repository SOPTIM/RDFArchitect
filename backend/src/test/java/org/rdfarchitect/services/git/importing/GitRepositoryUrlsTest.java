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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;

class GitRepositoryUrlsTest {

    @Test
    void check_httpsUrl_returnsUrl() {
        var uri = GitRepositoryUrls.check("  https://github.com/entsoe/CGMES-AP.git ");

        assertThat(uri).hasToString("https://github.com/entsoe/CGMES-AP.git");
    }

    @ParameterizedTest
    @CsvSource({
        "https://oauth2:glpat-secret@gitlab.example.com/group/project.git, URL_WITH_CREDENTIALS",
        "https://glpat-secret@gitlab.example.com/group/project.git, URL_WITH_CREDENTIALS",
        "file:///srv/git/profiles.git, INVALID_URL",
        "/srv/git/profiles.git, INVALID_URL",
        "ssh://git@github.com/entsoe/CGMES-AP.git, INVALID_URL",
        "git@github.com:entsoe/CGMES-AP.git, INVALID_URL",
        "https://, INVALID_URL",
        "'', INVALID_URL"
    })
    void check_invalidUrl_isRejectedWithProblem(String url, Problem problem) {
        assertProblem(() -> GitRepositoryUrls.check(url), problem);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://github.com/entsoe/CGMES-AP.git?private_token=secret",
                "https://github.com/entsoe/CGMES-AP.git#main"
            })
    void check_urlWithQueryOrFragment_isRejected(String url) {
        assertProblem(() -> GitRepositoryUrls.check(url), Problem.INVALID_URL);
    }

    private static void assertProblem(Runnable check, Problem problem) {
        assertThatThrownBy(check::run)
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> assertThat(e.getProblem()).isEqualTo(problem));
    }
}
