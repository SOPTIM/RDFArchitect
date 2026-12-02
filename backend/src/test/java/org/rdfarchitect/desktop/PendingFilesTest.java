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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

class PendingFilesTest {

    @TempDir Path directory;

    private final PendingFiles pendingFiles = new PendingFiles();

    @Test
    void add_workspaceFile_isRegisteredUntilRemoved() throws Exception {
        var file = Files.writeString(directory.resolve("Draft.RDFA"), "zip");

        var pendingFile = pendingFiles.add(file);

        assertThat(pendingFile.fileName()).isEqualTo("Draft.RDFA");
        assertThat(pendingFiles.get(pendingFile.id())).contains(pendingFile);
        assertThat(pendingFiles.remove(pendingFile.id())).contains(pendingFile);
        assertThat(pendingFiles.get(pendingFile.id())).isEmpty();
    }

    @Test
    void add_noReadableWorkspaceFile_isRefused() throws Exception {
        var text = Files.writeString(directory.resolve("notes.txt"), "text");

        assertThatThrownBy(() -> pendingFiles.add(text))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pendingFiles.add(directory.resolve("missing.rdfa")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () -> pendingFiles.add(Files.createDirectory(directory.resolve("x.rdfa"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void add_linkNamedLikeAWorkspaceFileToAnotherFile_isRefused() throws Exception {
        var secret = Files.writeString(directory.resolve("id_rsa"), "secret");
        var link = createLinkOrSkip(directory.resolve("Draft.rdfa"), secret);

        assertThatThrownBy(() -> pendingFiles.add(link))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void add_linkToAWorkspaceFile_keepsThePathItLeadsTo() throws Exception {
        var file = Files.writeString(directory.resolve("Real.rdfa"), "zip");
        var link = createLinkOrSkip(directory.resolve("Link.rdfa"), file);

        var pendingFile = pendingFiles.add(link);

        assertThat(pendingFile.path()).isEqualTo(file.toRealPath());
        assertThat(pendingFile.fileName()).isEqualTo("Real.rdfa");
    }

    private static Path createLinkOrSkip(Path link, Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException e) {
            return Assumptions.abort("No symbolic links here: " + e);
        }
    }

    @Test
    void get_noOrUnknownId_isEmpty() {
        assertThat(pendingFiles.get(null)).isEmpty();
        assertThat(pendingFiles.remove("unknown")).isEmpty();
    }
}
