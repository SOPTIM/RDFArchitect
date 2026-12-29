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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

class GitTempDirectoriesTest {

    @TempDir Path base;

    @Test
    void deleteAbandoned_directoriesOfOtherServers_deletesOnlyThoseWithoutARunningServer()
            throws Exception {
        var running = new GitTempDirectories(base);
        try {
            var inUse = running.create();
            var abandoned = Files.createDirectory(base.resolve("rdfa-git-import-1"));
            Files.createFile(abandoned.resolve(".lock"));
            Files.writeString(
                    Files.createDirectory(abandoned.resolve("repository-1")).resolve("pack"), "x");
            var starting = Files.createDirectory(base.resolve("rdfa-git-import-2"));
            var unrelated = Files.createDirectory(base.resolve("other"));

            new GitTempDirectories(base).deleteAbandoned();

            assertThat(abandoned).doesNotExist();
            assertThat(inUse).exists();
            assertThat(starting).exists();
            assertThat(unrelated).exists();
        } finally {
            running.deleteParent();
        }
        assertThat(base.resolve("rdfa-git-import-2")).exists();
        assertThat(base).isDirectoryNotContaining("glob:**/rdfa-git-import-*[!2]");
    }
}
