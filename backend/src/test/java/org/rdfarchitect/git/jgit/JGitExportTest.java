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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.assertj.core.api.AbstractThrowableAssert;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.TreeFormatter;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.PacketLineOut;
import org.eclipse.jgit.transport.ReceivePack;
import org.eclipse.jgit.transport.RefAdvertiser.PacketLineOutRefAdvertiser;
import org.eclipse.jgit.transport.UploadPack;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitAuthor;
import org.rdfarchitect.git.GitCommit;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitExportPort.GitCheckout;
import org.rdfarchitect.git.GitFile;
import org.rdfarchitect.git.GitSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Pushes to a bare repository on disk. */
class JGitExportTest {

    @TempDir Path remoteDirectory;
    @TempDir Path workDirectory;
    @TempDir Path temporaryDirectory;

    private GitTempDirectories tempDirectories;
    private JGitRepositoryAdapter adapter;

    @BeforeEach
    void setUp() throws Exception {
        tempDirectories = new GitTempDirectories(temporaryDirectory);
        adapter = new JGitRepositoryAdapter(new GitImportProperties(), tempDirectories);
        Git.init()
                .setBare(true)
                .setInitialBranch("main")
                .setDirectory(remoteDirectory.toFile())
                .call()
                .close();
        try (var git =
                Git.init().setInitialBranch("main").setDirectory(workDirectory.toFile()).call()) {
            write(git, "README.md", "first");
            write(git, "rdfs/Equipment.rdf", "schema");
        }
    }

    @AfterEach
    void tearDown() {
        tempDirectories.deleteParent();
    }

    @Test
    void commitAndPush_newAndExistingFiles_addsOneCommitAndKeepsOtherFiles() throws Exception {
        try (var checkout = checkOut("/rdfs/")) {
            assertThat(checkout.folder().files())
                    .singleElement()
                    .satisfies(file -> assertThat(file.content()).asString().isEqualTo("schema"));
            var commitId =
                    checkout.commitAndPush(
                            List.of(
                                    new GitCommit(
                                            "Export Grid",
                                            List.of(
                                                    file("Grid.rdfa", "saved"),
                                                    file("Equipment.rdf", "changed")))),
                            new GitAuthor("Jane Doe", "jane@example.com"));

            assertThat(remoteHead().name()).isEqualTo(commitId);
        }
        assertThat(remoteContent("rdfs/Grid.rdfa")).isEqualTo("saved");
        assertThat(remoteContent("rdfs/Equipment.rdf")).isEqualTo("changed");
        assertThat(remoteContent("README.md")).isEqualTo("first");
        try (var git = Git.open(remoteDirectory.toFile())) {
            assertThat(git.log().call()).hasSize(3);
            var commit = git.getRepository().parseCommit(remoteHead());
            assertThat(List.of(commit.getAuthorIdent(), commit.getCommitterIdent()))
                    .allSatisfy(
                            person -> {
                                assertThat(person.getName()).isEqualTo("Jane Doe");
                                assertThat(person.getEmailAddress()).isEqualTo("jane@example.com");
                            });
        }
    }

    @Test
    void commitAndPush_twoCommits_pushesBothInOrder() throws Exception {
        try (var checkout = checkOut("rdfs")) {
            checkout.commitAndPush(
                    List.of(
                            new GitCommit("Reformat", List.of(file("Equipment.rdf", "sorted"))),
                            new GitCommit("Export", List.of(file("Grid.rdfa", "saved")))),
                    GitAuthor.RDF_ARCHITECT);
        }

        assertThat(remoteContent("rdfs/Equipment.rdf")).isEqualTo("sorted");
        assertThat(remoteContent("rdfs/Grid.rdfa")).isEqualTo("saved");
        try (var git = Git.open(remoteDirectory.toFile())) {
            assertThat(git.log().setMaxCount(2).call())
                    .extracting(RevCommit::getFullMessage)
                    .containsExactly("Export", "Reformat");
        }
    }

    @Test
    void commitAndPush_missingFolder_createsIt() throws Exception {
        try (var checkout = checkOut("new/folder")) {
            assertThat(checkout.folder().files()).isEmpty();
            checkout.commitAndPush(
                    List.of(new GitCommit("Export Grid", List.of(file("Grid.rdfa", "saved")))),
                    GitAuthor.RDF_ARCHITECT);
        }

        assertThat(remoteContent("new/folder/Grid.rdfa")).isEqualTo("saved");
    }

    @Test
    void commitAndPush_branchMovedSinceTheCheckout_isRefused() throws Exception {
        try (var checkout = checkOut("")) {
            try (var git = Git.open(workDirectory.toFile())) {
                write(git, "README.md", "second");
            }

            assertRefused(checkout, "Grid.rdfa", Problem.BRANCH_CHANGED);
        }
        assertThat(remoteContent("README.md")).isEqualTo("second");
    }

    @ParameterizedTest
    @ValueSource(strings = {"README.md", "../outside", ".git", "a:b", "new/aux", "rdfs/end."})
    void commitAndPush_folderNotAllowed_isRefused(String folder) {
        try (var checkout = checkOut(folder)) {
            assertRefused(checkout, "Grid.rdfa", Problem.INVALID_PATH);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"RDFS", "Rdfs/new"})
    void commitAndPush_folderDiffersFromAnotherOnlyInCase_isRefused(String folder) {
        try (var checkout = checkOut(folder)) {
            assertRefused(checkout, "Grid.rdfa", Problem.INVALID_PATH)
                    .hasMessageContaining("\"rdfs\"");
        }
    }

    @Test
    void commitAndPush_folderInPlaceOfTheFile_isRefused() {
        try (var checkout = checkOut("")) {
            assertRefused(checkout, "rdfs", Problem.INVALID_PATH);
        }
    }

    @Test
    void commitAndPush_branchDeletedSinceTheCheckout_doesNotCreateItAgain() throws Exception {
        try (var checkout = checkOut("")) {
            Files.delete(remoteDirectory.resolve("refs/heads/main"));

            assertRefused(checkout, "Grid.rdfa", Problem.BRANCH_CHANGED);
        }
        assertThat(remoteHead()).isNull();
    }

    @Test
    void commitAndPush_hostRefusesTheUpdate_isReported() throws Exception {
        try (var checkout = checkOut("")) {
            Files.createFile(remoteDirectory.resolve("refs/heads/main.lock"));

            assertRefused(checkout, "Grid.rdfa", Problem.PUSH_REJECTED)
                    .hasMessageContaining("lock");
        }
    }

    @Test
    void commitAndPush_timeLimitOfTheFetchIsOver_stillPushes() throws Exception {
        var properties = new GitImportProperties();
        properties.setTimeout(Duration.ofSeconds(3));
        adapter = new JGitRepositoryAdapter(properties, tempDirectories);

        try (var checkout = checkOut("")) {
            Thread.sleep(properties.getTimeout());
            checkout.commitAndPush(
                    List.of(new GitCommit("Export", List.of(file("Grid.rdfa", "saved")))),
                    GitAuthor.RDF_ARCHITECT);
        }

        assertThat(remoteContent("Grid.rdfa")).isEqualTo("saved");
    }

    @Test
    void commitAndPush_answerIsLostButTheCommitArrived_succeeds() throws Exception {
        try (var host = new HttpHost(PushAnswer.LOST);
                var checkout = checkOut(host.url())) {
            var commitId =
                    checkout.commitAndPush(
                            List.of(new GitCommit("Export", List.of(file("Grid.rdfa", "saved")))),
                            GitAuthor.RDF_ARCHITECT);

            assertThat(remoteHead().name()).isEqualTo(commitId);
        }
    }

    @Test
    void commitAndPush_pushIsForbidden_asksForWriteAccess() throws Exception {
        try (var host = new HttpHost(PushAnswer.FORBIDDEN);
                var checkout = checkOut(host.url())) {
            assertRefused(checkout, "Grid.rdfa", Problem.PUSH_REJECTED)
                    .hasMessageContaining("write access");
        }
    }

    @Test
    void commitAndPush_repositoryWithBillionsOfPaths_readsOnlyTheFolder() throws Exception {
        try (var git = Git.open(remoteDirectory.toFile());
                var inserter = git.getRepository().newObjectInserter()) {
            var id = inserter.insert(Constants.OBJ_BLOB, new byte[0]);
            var mode = FileMode.REGULAR_FILE;
            for (var level = 0; level < 10; level++) {
                var tree = new TreeFormatter();
                for (var name = 'a'; name < 'k'; name++) {
                    tree.append(String.valueOf(name), mode, id);
                }
                id = inserter.insert(tree);
                mode = FileMode.TREE;
            }
            pushTree(git, inserter, id);
        }

        assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> {
                    try (var checkout = checkOut("a/b")) {
                        checkout.commitAndPush(
                                List.of(
                                        new GitCommit(
                                                "Export", List.of(file("Grid.rdfa", "saved")))),
                                GitAuthor.RDF_ARCHITECT);
                    }
                });
        assertThat(remoteContent("a/b/Grid.rdfa")).isEqualTo("saved");
    }

    @Test
    void pushRejected_messageOfTheHost_showsItsText() {
        var hostMessages = "\n========\n\nGitLab: You are not allowed\u001b to push.\n\n========\n";

        assertThat(GitImportProblems.pushRejected("main", hostMessages))
                .hasMessageContaining(
                        "The Git host refused the push to the branch \"main\": GitLab: You are not"
                                + " allowed to push. Choose another branch, or use a token that may"
                                + " push to this one.");
    }

    private GitCheckout checkOut(String folder) {
        return adapter.checkOut(
                new GitSource(remoteDirectory.toUri(), "main", folder), new GitCredentials(null));
    }

    private GitCheckout checkOut(URI url) {
        return adapter.checkOut(new GitSource(url, "main", ""), new GitCredentials(null));
    }

    private enum PushAnswer {
        LOST,
        FORBIDDEN
    }

    /** Serves the remote repository over HTTP. No push gets the usual answer. */
    private final class HttpHost implements AutoCloseable {

        private final HttpServer server;
        private final PushAnswer pushAnswer;

        HttpHost(PushAnswer pushAnswer) throws IOException {
            this.pushAnswer = pushAnswer;
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", this::answer);
            server.start();
        }

        URI url() {
            return URI.create(
                    "http://%s:%d/grid.git"
                            .formatted(
                                    server.getAddress().getAddress().getHostAddress(),
                                    server.getAddress().getPort()));
        }

        private void answer(HttpExchange exchange) throws IOException {
            var uri = exchange.getRequestURI().toString();
            var push = uri.endsWith("git-receive-pack");
            var advertises = uri.contains("info/refs");
            var status = 200;
            if (push && pushAnswer == PushAnswer.FORBIDDEN) {
                status = 403;
            } else if (push && !advertises) {
                status = 504;
            }
            var body = new ByteArrayOutputStream();
            try (exchange;
                    var git = Git.open(remoteDirectory.toFile())) {
                var service = push ? "git-receive-pack" : "git-upload-pack";
                if (advertises) {
                    var out = new PacketLineOut(body);
                    out.writeString("# service=" + service + "\n");
                    out.end();
                    var advertiser = new PacketLineOutRefAdvertiser(out);
                    if (push) {
                        new ReceivePack(git.getRepository()).sendAdvertisedRefs(advertiser);
                    } else {
                        new UploadPack(git.getRepository()).sendAdvertisedRefs(advertiser);
                    }
                } else {
                    var gzip =
                            "gzip"
                                    .equals(
                                            exchange.getRequestHeaders()
                                                    .getFirst("Content-Encoding"));
                    var in =
                            gzip
                                    ? new GZIPInputStream(exchange.getRequestBody())
                                    : exchange.getRequestBody();
                    if (push) {
                        var pack = new ReceivePack(git.getRepository());
                        pack.setBiDirectionalPipe(false);
                        pack.receive(in, body, null);
                    } else {
                        var pack = new UploadPack(git.getRepository());
                        pack.setBiDirectionalPipe(false);
                        pack.upload(in, body, null);
                    }
                }
                exchange.getResponseHeaders()
                        .add(
                                "Content-Type",
                                "application/x-%s-%s"
                                        .formatted(
                                                service, advertises ? "advertisement" : "result"));
                exchange.sendResponseHeaders(status, 0);
                exchange.getResponseBody().write(body.toByteArray());
            }
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private static GitFile file(String name, String content) {
        return new GitFile(name, content.getBytes(StandardCharsets.UTF_8));
    }

    private static AbstractThrowableAssert<?, ?> assertRefused(
            GitCheckout checkout, String fileName, Problem problem) {
        return assertThatThrownBy(
                        () ->
                                checkout.commitAndPush(
                                        List.of(
                                                new GitCommit(
                                                        "Export",
                                                        List.of(file(fileName, "saved")))),
                                        GitAuthor.RDF_ARCHITECT))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        error -> assertThat(error.getProblem()).isEqualTo(problem));
    }

    private void write(Git git, String path, String content) throws Exception {
        var file = workDirectory.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        git.add().addFilepattern(".").call();
        git.commit()
                .setMessage("Add " + path)
                .setAuthor("Test", "test@example.com")
                .setCommitter("Test", "test@example.com")
                .setSign(false)
                .call();
        git.push().setRemote(remoteDirectory.toUri().toString()).add("main").call();
    }

    private static void pushTree(Git git, ObjectInserter inserter, ObjectId tree)
            throws IOException {
        var commit = new CommitBuilder();
        commit.setTreeId(tree);
        commit.setAuthor(new PersonIdent("Test", "test@example.com"));
        commit.setCommitter(commit.getAuthor());
        var update = git.getRepository().updateRef("refs/heads/main");
        update.setNewObjectId(inserter.insert(commit));
        inserter.flush();
        update.forceUpdate();
    }

    private ObjectId remoteHead() throws Exception {
        try (var git = Git.open(remoteDirectory.toFile())) {
            return git.getRepository().resolve("refs/heads/main");
        }
    }

    private String remoteContent(String path) throws Exception {
        try (var git = Git.open(remoteDirectory.toFile())) {
            var repository = git.getRepository();
            var tree = repository.parseCommit(remoteHead()).getTree();
            try (var walk = TreeWalk.forPath(repository, path, tree)) {
                return new String(
                        repository.open(walk.getObjectId(0)).getBytes(), StandardCharsets.UTF_8);
            }
        }
    }
}
