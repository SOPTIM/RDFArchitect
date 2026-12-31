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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.TransportHttp;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort.GitPreview;
import org.rdfarchitect.git.GitBrowsePort.GitSnapshot;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitFolder;
import org.rdfarchitect.git.GitSource;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Reads from a repository on disk, which JGit fetches from the way it fetches over HTTP. */
class JGitRepositoryAdapterTest {

    private static final String SCHEMA =
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"/>";

    @TempDir Path repositoryDirectory;
    @TempDir Path temporaryDirectory;

    private URI repositoryUrl;
    private String mainCommit;
    private GitTempDirectories tempDirectories;

    @BeforeEach
    void setUp() throws Exception {
        tempDirectories = new GitTempDirectories(temporaryDirectory);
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

    @AfterEach
    void tearDown() {
        tempDirectories.deleteParent();
    }

    @Test
    void read_branchEndingInUnicodeSpace_preservesExactRef() throws Exception {
        var name = "main\u2002";
        try (var git = Git.open(repositoryDirectory.toFile())) {
            git.branchCreate().setName(name).setStartPoint("draft").call();
        }

        var folder = read(repositoryUrl, "refs/heads/" + name, "rdfs");
        assertThat(folder.branch()).isEqualTo(name);
        assertThat(folder.files()).extracting(GitFile::name).contains("Draft.rdf");
    }

    @Test
    void listBranches_tagsAndNestedBranch_returnsOnlyBranchesAndDefault() throws Exception {
        try (var git = Git.open(repositoryDirectory.toFile())) {
            git.tag().setName("v1").setAnnotated(false).call();
            git.branchCreate().setName("release/3.0").call();
        }
        var adapter = adapter(new GitImportProperties());
        var result = adapter.listBranches(repositoryUrl, new GitCredentials(null), () -> false);
        assertThat(result.branches()).containsExactly("draft", "main", "release/3.0");
        assertThat(result.defaultBranch()).isEqualTo("main");
    }

    @Test
    void preview_branchAdvances_readsIndexedRevisionAndReleasesRepository() throws Exception {
        var adapter = adapter(new GitImportProperties());
        try (var git = Git.open(repositoryDirectory.toFile())) {
            var revision =
                    commit(
                            git,
                            Map.of(
                                    "Profiles.ZIP", "not a valid archive",
                                    "rdfs/z.zip", "",
                                    "workspace/Saved.RDFA", "original"));
            try (var snapshot = preview(adapter)) {
                assertThat(snapshot.index().folders())
                        .containsExactly(
                                new GitPreview.Folder("", List.of("Profiles.ZIP"), 1),
                                new GitPreview.Folder("docs", List.of(), 0),
                                new GitPreview.Folder(
                                        "rdfs",
                                        List.of("Equipment.rdf", "Topology.ttl", "z.zip"),
                                        1),
                                new GitPreview.Folder("rdfs/old", List.of("Equipment.rdf"), 0),
                                new GitPreview.Folder("workspace", List.of("Saved.RDFA"), 0));
                commit(git, Map.of("rdfs/Later.rdf", SCHEMA, "workspace/Saved.RDFA", "newer"));
                var folder = snapshot.readFolder("rdfs");
                assertThat(folder.commitId()).isEqualTo(revision);
                assertThat(folder.files())
                        .extracting(GitFile::name)
                        .containsExactly("Equipment.rdf", "Topology.ttl", "z.zip");
                var archive = snapshot.readFolder("workspace").files().getFirst();
                assertThat(archive.content())
                        .isEqualTo("original".getBytes(StandardCharsets.UTF_8));
            }
        }
        assertNoRepositoryLeft();
    }

    @Test
    void preview_folderWithLeadingSpace_readsExactPath() throws Exception {
        try (var git = Git.open(repositoryDirectory.toFile())) {
            commit(git, Map.of(" rdfs/Other.ttl", SCHEMA));
        }
        try (var snapshot = preview(adapter(new GitImportProperties()))) {
            snapshot.index();
            assertThat(snapshot.readFolder(" rdfs").files())
                    .extracting(GitFile::name)
                    .containsExactly("Other.ttl");
        }
    }

    @Test
    void preview_folderWithOuterSlashes_readsTheFolder() throws Exception {
        try (var snapshot = preview(adapter(new GitImportProperties()))) {
            snapshot.index();
            assertThat(snapshot.readFolder("/rdfs/").files())
                    .extracting(GitFile::name)
                    .containsExactly("Equipment.rdf", "Topology.ttl");
        }
    }

    @Test
    void preview_mixedFileNameEncodings_readsTheIndexedTree() throws Exception {
        commitPaths(
                "ä/ä.ttl".getBytes(StandardCharsets.ISO_8859_1),
                "ä/sub/file.ttl".getBytes(StandardCharsets.ISO_8859_1),
                new byte[] {(byte) 0xc3, (byte) 0xb6, '/', (byte) 0xe4, '.', 't', 't', 'l'});
        try (var snapshot = preview(adapter(new GitImportProperties()))) {
            assertThat(snapshot.index().folders())
                    .contains(
                            new GitPreview.Folder("ä", List.of("ä.ttl"), 0),
                            new GitPreview.Folder("ö", List.of("ä.ttl"), 0));
            assertThat(snapshot.readFolder("ä").files())
                    .extracting(GitFile::name)
                    .containsExactly("ä.ttl");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ä/file.ttl", "ä.ttl"})
    void preview_ambiguousNames_rejectsIndex(String path) throws Exception {
        commitPaths(
                path.getBytes(StandardCharsets.UTF_8), path.getBytes(StandardCharsets.ISO_8859_1));
        try (var snapshot = preview(adapter(new GitImportProperties()))) {
            assertProblem(snapshot::index, Problem.AMBIGUOUS_NAME);
        }
    }

    private void commitPaths(byte[]... paths) throws Exception {
        try (var git = Git.open(repositoryDirectory.toFile());
                var inserter = git.getRepository().newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, SCHEMA.getBytes(StandardCharsets.UTF_8));
            inserter.flush();
            var builder = git.getRepository().lockDirCache().builder();
            for (var path : paths) {
                var entry = new DirCacheEntry(path);
                entry.setFileMode(FileMode.REGULAR_FILE);
                entry.setObjectId(blob);
                builder.add(entry);
            }
            builder.commit();
            git.commit()
                    .setMessage("Mixed encodings")
                    .setAuthor("Test", "test@example.com")
                    .setCommitter("Test", "test@example.com")
                    .setSign(false)
                    .call();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"rdfs", " /rdfs/ "})
    void read_folderOfDefaultBranch_returnsImportableFilesDirectlyInIt(String path) {
        var folder = read(repositoryUrl, "", path);

        assertThat(folder.branch()).isEqualTo("main");
        assertThat(folder.path()).isEqualTo("rdfs");
        assertThat(folder.commitId()).isEqualTo(mainCommit);
        assertThat(folder.files())
                .extracting(GitFile::name)
                .containsExactly("Equipment.rdf", "Topology.ttl");
    }

    @ParameterizedTest
    @ValueSource(strings = {"draft", " refs/heads/draft "})
    void read_otherBranch_readsThatBranch(String branch) {
        var folder = read(repositoryUrl, branch, "rdfs");

        assertThat(folder.branch()).isEqualTo("draft");
        assertThat(folder.files()).extracting(GitFile::name).contains("Draft.rdf");
    }

    @ParameterizedTest
    @CsvSource({
        "release, rdfs, BRANCH_NOT_FOUND",
        "'main:x', rdfs, BRANCH_NOT_FOUND",
        "'*', rdfs, BRANCH_NOT_FOUND",
        "main, shacl, PATH_NOT_FOUND",
        "main, README.md, PATH_NOT_FOUND",
        "main, rdfs/../.., PATH_NOT_FOUND"
    })
    void read_missingOrInvalidBranchOrMissingFolder_failsWithProblem(
            String branch, String path, Problem problem) {
        assertProblem(() -> read(repositoryUrl, branch, path), problem);
    }

    @Test
    void read_upperCaseScheme_readsTheRepository() {
        var upperCaseUrl = URI.create("FILE" + repositoryUrl.toString().substring("file".length()));

        assertThat(read(upperCaseUrl, "main", "rdfs").commitId()).isEqualTo(mainCommit);
    }

    @Test
    void read_folderWithoutMatchingFiles_returnsNoFiles() {
        assertThat(read(repositoryUrl, "main", "docs").files()).isEmpty();
    }

    @Test
    void read_missingRepository_failsWithRepositoryNotAccessible() {
        var missing = repositoryDirectory.resolve("missing").toUri();

        assertProblem(() -> read(missing, "", ""), Problem.REPOSITORY_NOT_ACCESSIBLE);
    }

    @Test
    void readFiles_filesLargerThanTheLimit_failsWithSizeLimitExceeded() throws Exception {
        var properties = new GitImportProperties();
        properties.setMaxSize(DataSize.ofBytes(SCHEMA.length() - 1L));

        try (var git = Git.open(repositoryDirectory.toFile())) {
            var repository = git.getRepository();
            assertProblem(
                    () -> {
                        try {
                            new GitTreeReader()
                                    .readFiles(
                                            repository,
                                            repository.resolve(mainCommit),
                                            "rdfs",
                                            name -> name.endsWith(".rdf"),
                                            properties);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    },
                    Problem.SIZE_LIMIT_EXCEEDED);
        }
    }

    @ParameterizedTest
    @CsvSource({"100000, 1", "4096, 1024"})
    void checkPreviewEntry_exceedsEntryOrPathLimit_rejectsPreview(
            int entries, int pathBytes, @TempDir Path temp) {
        var monitor = new LimitingProgressMonitor(new GitImportProperties(), temp, () -> false);
        for (int i = 0; i < entries; i++) {
            monitor.checkPreviewEntry(pathBytes);
        }
        assertProblem(() -> monitor.checkPreviewEntry(1), Problem.PREVIEW_TOO_LARGE);
    }

    @Test
    void isCancelled_repositoryLargerThanTheLimit_reportsSizeLimitExceeded(@TempDir Path fetched)
            throws IOException {
        Files.writeString(fetched.resolve("pack"), "x".repeat(32));
        var properties = new GitImportProperties();
        properties.setMaxSize(DataSize.ofBytes(16));
        var monitor = new LimitingProgressMonitor(properties, fetched, () -> false);

        assertThat(monitor.isCancelled()).isTrue();
        assertThat(monitor.exceededLimit().getProblem()).isEqualTo(Problem.SIZE_LIMIT_EXCEEDED);
    }

    @Test
    void update_cancelled_stopsJGit(@TempDir Path fetched) {
        var monitor = new LimitingProgressMonitor(new GitImportProperties(), fetched, () -> true);

        assertThatThrownBy(() -> monitor.update(1)).isInstanceOf(CancellationException.class);
    }

    @Test
    void read_slowerThanTheTimeLimit_failsWithTimeLimitExceeded() {
        assertProblem(
                () ->
                        read(
                                repositoryUrl,
                                "main",
                                "rdfs",
                                properties -> properties.setTimeout(Duration.ofNanos(1))),
                Problem.TIME_LIMIT_EXCEEDED);
    }

    @Test
    void read_cancelled_stopsWithCancellation() {
        assertThatThrownBy(() -> read(repositoryUrl, "main", "rdfs", properties -> {}, () -> true))
                .isInstanceOf(CancellationException.class);
    }

    @Test
    void read_cancelledWhileDeltasAreResolved_endsTheFetchBeforeDeletingTheRepository()
            throws Exception {
        commitSimilarFiles();
        var cancelled = new AtomicBoolean();
        var repositoryKept = new AtomicBoolean();
        BooleanSupplier cancelInDeltaLoop =
                () -> {
                    if (!cancelled.get() && isResolvingDeltas()) {
                        cancelled.set(true);
                        repositoryKept.set(isRepositoryKeptFor(Duration.ofMillis(300)));
                    }
                    return cancelled.get();
                };

        assertThatThrownBy(() -> read(repositoryUrl, "main", "rdfs", _ -> {}, cancelInDeltaLoop))
                .isInstanceOf(CancellationException.class);

        assertThat(repositoryKept).isTrue();
        assertNoRepositoryLeft();
    }

    @Test
    void read_hostNotAllowed_failsBeforeConnecting() {
        assertProblem(
                () ->
                        read(
                                URI.create("https://other.example.com/profiles.git"),
                                "main",
                                "rdfs",
                                properties ->
                                        properties.setAllowedHosts(List.of("git.example.com"))),
                Problem.HOST_NOT_ALLOWED);
    }

    @Test
    void transportConfig_connectionToHostNotAllowed_isRefused() throws Exception {
        var properties = new GitImportProperties();
        properties.setAllowedHosts(List.of(" Git.Example.com "));
        var transportConfig = new HostAllowlist(properties).transportConfig(() -> false);

        try (var git = Git.open(repositoryDirectory.toFile());
                var transport =
                        Transport.open(
                                git.getRepository(),
                                new URIish("https://git.example.com/profiles.git"))) {
            transportConfig.configure(transport);
            var connections = ((TransportHttp) transport).getHttpConnectionFactory();

            assertThat(connections.create(URI.create("https://git.example.com/x").toURL()))
                    .isNotNull();
            assertThatThrownBy(
                            () ->
                                    connections.create(
                                            URI.create("https://other.example.com/x").toURL()))
                    .isInstanceOf(HostAllowlist.HostNotAllowedException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"rdfs", "shacl"})
    void read_anyOutcome_deletesTheTemporaryRepository(String path) throws Exception {
        var adapter = adapter(new GitImportProperties());
        Runnable read =
                () ->
                        adapter.readFolder(
                                new GitSource(repositoryUrl, "main", path),
                                new GitCredentials(null),
                                GitFile::isImportable,
                                () -> false);
        if (path.equals("rdfs")) {
            read.run();
        } else {
            assertProblem(read, Problem.PATH_NOT_FOUND);
        }
        assertNoRepositoryLeft();
    }

    /** JGit sends similar files as deltas. */
    private void commitSimilarFiles() throws Exception {
        var text =
                new Random(1)
                        .ints(500)
                        .mapToObj(Integer::toHexString)
                        .collect(Collectors.joining("\n# ", "# ", "\n"));
        try (var git = Git.open(repositoryDirectory.toFile())) {
            commit(
                    git,
                    Map.of(
                            "rdfs/Version1.ttl", text + "# 1",
                            "rdfs/Version2.ttl", text + "# 2",
                            "rdfs/Version3.ttl", text + "# 3"));
        }
    }

    /** Returns whether JGit reports the progress of a delta to the monitor that asks. */
    private static boolean isResolvingDeltas() {
        return StackWalker.getInstance()
                .walk(
                        frames ->
                                frames.map(StackWalker.StackFrame::getMethodName)
                                        .dropWhile(method -> !method.equals("update"))
                                        .skip(1)
                                        .findFirst())
                .filter("resolveDeltas"::equals)
                .isPresent();
    }

    /** Keeps the fetch busy, so that a caller that does not wait for its end deletes too early. */
    private boolean isRepositoryKeptFor(Duration duration) {
        var end = System.nanoTime() + duration.toNanos();
        while (System.nanoTime() < end) {
            LockSupport.parkNanos(1_000_000);
        }
        try (var paths = Files.walk(temporaryDirectory)) {
            return paths.anyMatch(path -> path.getFileName().toString().startsWith("repo"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private GitSnapshot preview(JGitRepositoryAdapter adapter) {
        return adapter.preview(
                new GitSource(repositoryUrl, "main", ""), new GitCredentials(null), () -> false);
    }

    private JGitRepositoryAdapter adapter(GitImportProperties properties) {
        return new JGitRepositoryAdapter(properties, tempDirectories);
    }

    private void assertNoRepositoryLeft() throws IOException {
        try (var paths = Files.walk(temporaryDirectory)) {
            assertThat(paths).noneMatch(path -> path.getFileName().toString().startsWith("repo"));
        }
    }

    private GitFolder read(URI repositoryUrl, String branch, String path) {
        return read(repositoryUrl, branch, path, properties -> {});
    }

    private GitFolder read(
            URI repositoryUrl,
            String branch,
            String path,
            Consumer<GitImportProperties> configuration) {
        return read(repositoryUrl, branch, path, configuration, () -> false);
    }

    /** Reads the files the schema import would take: those with a known RDF extension. */
    private GitFolder read(
            URI repositoryUrl,
            String branch,
            String path,
            Consumer<GitImportProperties> configuration,
            BooleanSupplier cancelled) {
        var properties = new GitImportProperties();
        properties.setMaxSize(DataSize.ofMegabytes(1));
        configuration.accept(properties);
        return adapter(properties)
                .readFolder(
                        new GitSource(repositoryUrl, branch, path),
                        new GitCredentials(null),
                        name -> name.endsWith(".rdf") || name.endsWith(".ttl"),
                        cancelled);
    }

    private static void assertProblem(Runnable read, Problem problem) {
        assertThatThrownBy(read::run)
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> assertThat(e.getProblem()).isEqualTo(problem));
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
