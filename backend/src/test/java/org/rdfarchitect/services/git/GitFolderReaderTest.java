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

import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.services.git.GitImportException.Reason;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Reads from a repository on disk, which JGit fetches from the way it fetches over HTTP. */
class GitFolderReaderTest {

    private static final String SCHEMA =
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"/>";

    @TempDir Path repositoryDirectory;

    private GitImportProperties properties;
    private URI repositoryUrl;
    private String mainCommit;

    @BeforeEach
    void setUp() throws Exception {
        properties = new GitImportProperties();
        repositoryUrl = repositoryDirectory.toUri();
        try (var git =
                Git.init()
                        .setDirectory(repositoryDirectory.toFile())
                        .setInitialBranch("main")
                        .call()) {
            mainCommit =
                    commit(
                            git,
                            Map.of(
                                    "README.md", "profiles",
                                    "rdfs/Equipment.rdf", SCHEMA,
                                    "rdfs/Topology.ttl", "",
                                    "rdfs/notes.txt", "not a schema",
                                    "rdfs/old/Equipment.rdf", SCHEMA,
                                    "docs/index.md", "no schema here"));
            git.branchCreate().setName("draft").call();
            git.checkout().setName("draft").call();
            commit(git, Map.of("rdfs/Draft.rdf", SCHEMA));
            git.checkout().setName("main").call();
        }
    }

    @Test
    void read_folderOfDefaultBranch_returnsImportableFilesDirectlyInIt() {
        var folder = reader().read(repositoryUrl, "", "/rdfs/", null);

        assertThat(folder.branch()).isEqualTo("main");
        assertThat(folder.path()).isEqualTo("rdfs");
        assertThat(folder.commitId()).isEqualTo(mainCommit);
        assertThat(folder.files())
                .extracting(MultipartFile::getOriginalFilename)
                .containsExactly("Equipment.rdf", "Topology.ttl");
    }

    @Test
    void read_otherBranch_readsThatBranch() {
        var folder = reader().read(repositoryUrl, "draft", "rdfs", null);

        assertThat(folder.branch()).isEqualTo("draft");
        assertThat(folder.files())
                .extracting(MultipartFile::getOriginalFilename)
                .contains("Draft.rdf");
    }

    @ParameterizedTest
    @CsvSource({
        "release, rdfs, BRANCH_NOT_FOUND",
        "main, shacl, PATH_NOT_FOUND",
        "main, README.md, PATH_NOT_FOUND",
        "main, rdfs/../.., PATH_NOT_FOUND",
        "main, docs, NO_IMPORTABLE_FILES"
    })
    void read_missingBranchOrNoFolderWithSchemas_failsWithReason(
            String branch, String path, Reason reason) {
        assertReason(() -> reader().read(repositoryUrl, branch, path, null), reason);
    }

    @Test
    void read_missingRepository_failsWithRepositoryNotAccessible() {
        var missing = repositoryDirectory.resolve("missing").toUri();

        assertReason(() -> reader().read(missing, "", "", null), Reason.REPOSITORY_NOT_ACCESSIBLE);
    }

    @Test
    void read_filesLargerThanTheLimit_failsWithSizeLimitExceeded() {
        properties.setMaxSize(DataSize.ofBytes(16));

        assertReason(
                () -> reader().read(repositoryUrl, "main", "rdfs", null),
                Reason.SIZE_LIMIT_EXCEEDED);
    }

    @Test
    void read_anyOutcome_deletesTheTemporaryRepository() throws IOException {
        var temporaryDirectory = Path.of(System.getProperty("java.io.tmpdir"));
        var before = temporaryRepositories(temporaryDirectory);

        reader().read(repositoryUrl, "", "rdfs", null);
        assertReason(
                () -> reader().read(repositoryUrl, "main", "docs", null),
                Reason.NO_IMPORTABLE_FILES);

        assertThat(temporaryRepositories(temporaryDirectory)).isEqualTo(before);
    }

    private GitFolderReader reader() {
        return new GitFolderReader(properties);
    }

    private static long temporaryRepositories(Path temporaryDirectory) throws IOException {
        try (var paths = Files.list(temporaryDirectory)) {
            return paths.filter(
                            path -> path.getFileName().toString().startsWith("rdfa-git-import-"))
                    .count();
        }
    }

    private static void assertReason(Runnable read, Reason reason) {
        assertThatThrownBy(read::run)
                .isInstanceOfSatisfying(
                        GitImportException.class, e -> assertThat(e.getReason()).isEqualTo(reason));
    }

    private String commit(Git git, Map<String, String> files) throws Exception {
        for (var file : files.entrySet()) {
            var path = repositoryDirectory.resolve(file.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getValue(), StandardCharsets.UTF_8);
        }
        git.add().addFilepattern(".").call();
        return git.commit()
                .setMessage("Add files")
                .setAuthor("Test", "test@example.com")
                .setCommitter("Test", "test@example.com")
                .setSign(false)
                .call()
                .name();
    }
}
