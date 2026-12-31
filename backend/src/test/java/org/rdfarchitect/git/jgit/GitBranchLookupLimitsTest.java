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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.rdfarchitect.config.GitImportProperties;
import org.rdfarchitect.exception.git.GitImportException;
import org.rdfarchitect.exception.git.GitImportException.Problem;
import org.rdfarchitect.git.GitBrowsePort.GitBranches;
import org.rdfarchitect.git.GitCredentials;
import org.rdfarchitect.git.GitSource;
import org.springframework.util.unit.DataSize;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPOutputStream;

/** Reads from a Git host that answers slowly or with too much. */
@Timeout(20)
class GitBranchLookupLimitsTest {

    private static final String OK = ok("advertisement");
    private static final String CAPABILITIES = "\0multi_ack_detailed shallow side-band-64k";
    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";

    private final GitImportProperties properties = new GitImportProperties();
    private final CountDownLatch connected = new CountDownLatch(1);
    private final CountDownLatch slowPartStarted = new CountDownLatch(1);
    private final CountDownLatch connectionClosed = new CountDownLatch(1);

    /** Ends the slow answers, so that a read that does not stop fails the test, not the build. */
    private final Instant lastAnswer = Instant.now().plusSeconds(30);

    @TempDir private Path temporaryDirectory;
    private GitTempDirectories tempDirectories;
    private ServerSocket server;

    @BeforeEach
    void setUp() throws IOException {
        server = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
        tempDirectories = new GitTempDirectories(temporaryDirectory);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.close();
        tempDirectories.deleteParent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"headers", "refs"})
    void listBranches_hostKeepsSendingSlowly_stopsAtTheTimeLimitAndDisconnects(String part)
            throws Exception {
        properties.setTimeout(Duration.ofSeconds(3));
        answer(out -> drip(out, part.equals("headers")));

        assertProblem(() -> false, Problem.TIME_LIMIT_EXCEEDED);

        assertThat(connectionClosed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void listBranches_cancelledWhileTheHostSends_disconnects() throws Exception {
        var cancelled = new AtomicBoolean();
        answer(out -> drip(out, false));
        Thread.ofVirtual()
                .start(
                        () -> {
                            try {
                                connected.await();
                                cancelled.set(true);
                            } catch (InterruptedException _) {
                                Thread.currentThread().interrupt();
                            }
                        });

        assertThatThrownBy(() -> listBranches(cancelled::get))
                .isInstanceOf(CancellationException.class);

        assertThat(connectionClosed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void listBranches_cancelledWhileDataIsWaiting_disconnects() throws Exception {
        var refs = advertisement(60_000);
        var half = refs.length() / 2;
        var dataIsWaiting = new AtomicBoolean();
        answer(
                out -> {
                    write(out, OK + "\r\n" + refs.substring(0, half));
                    dataIsWaiting.set(true);
                    write(out, refs.substring(half));
                    dripRefs(out, 60_000);
                });

        assertThatThrownBy(() -> listBranches(dataIsWaiting::get))
                .isInstanceOf(CancellationException.class);

        assertThat(connectionClosed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void listBranches_answerIsNotInTheAnnouncedGzipFormat_disconnects() throws Exception {
        answer(
                out -> {
                    write(out, OK + "Content-Encoding: gzip\r\n\r\n");
                    dripRefs(out, 0);
                });

        assertProblem(() -> false, Problem.REPOSITORY_NOT_ACCESSIBLE);

        assertThat(connectionClosed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void listBranches_answerLargerThanTheLimit_failsWithSizeLimitExceeded(boolean compressed)
            throws Exception {
        properties.setMaxSize(DataSize.ofKilobytes(64));
        answer(out -> send(out, advertisement(5_000) + "0000", compressed));

        assertProblem(() -> false, Problem.SIZE_LIMIT_EXCEEDED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void listBranches_answerWithinTheLimits_returnsTheBranches(boolean compressed)
            throws Exception {
        answer(out -> send(out, advertisement(3) + "0000", compressed));

        assertThat(listBranches(() -> false).branches())
                .containsExactly("branch-0", "branch-1", "branch-2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"refs", "pack headers", "pack"})
    void readFolder_hostSendsSlowlyDuringTheFetch_stopsAtTheTimeLimitAndCleansUp(String part)
            throws Exception {
        properties.setTimeout(Duration.ofSeconds(3));
        answerFetchSlowly(part);

        assertThatThrownBy(() -> readFolder(() -> false))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> assertThat(e.getProblem()).isEqualTo(Problem.TIME_LIMIT_EXCEEDED));

        assertNoRepositoryLeft();
        assertThat(connectionClosed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"refs", "pack headers", "pack"})
    void readFolder_cancelledDuringTheFetch_stopsAndCleansUp(String part) throws Exception {
        answerFetchSlowly(part);

        assertThatThrownBy(() -> readFolder(() -> slowPartStarted.getCount() == 0))
                .isInstanceOf(CancellationException.class);

        assertNoRepositoryLeft();
        assertThat(connectionClosed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void getContentLength_compressedAnswer_isUnknown() throws Exception {
        answer(out -> write(out, OK + "Content-Encoding: gzip\r\nContent-Length: 5\r\n\r\n12345"));

        var connection =
                new LimitingConnectionFactory(Long.MAX_VALUE, () -> false).create(url().toURL());

        assertThat(connection.getContentLength()).isEqualTo(-1);
    }

    private GitBranches listBranches(BooleanSupplier cancelled) {
        return adapter().listBranches(url(), new GitCredentials(null), cancelled);
    }

    private void readFolder(BooleanSupplier cancelled) {
        adapter()
                .readFolder(
                        new GitSource(url(), "branch-0", ""),
                        new GitCredentials(null),
                        _ -> true,
                        cancelled);
    }

    private JGitRepositoryAdapter adapter() {
        return new JGitRepositoryAdapter(properties, tempDirectories);
    }

    private URI url() {
        return URI.create("http://127.0.0.1:" + server.getLocalPort() + "/profiles.git");
    }

    private void assertNoRepositoryLeft() throws IOException {
        try (var paths = Files.walk(temporaryDirectory)) {
            assertThat(paths.map(path -> path.getFileName().toString()))
                    .noneMatch(name -> name.startsWith("repository-"));
        }
    }

    /** Answers ls-remote at once. Then sends one part of the answers to the fetch slowly. */
    private void answerFetchSlowly(String part) {
        Answer refs = out -> send(out, advertisement(1) + "0000", false);
        Answer slowRefs =
                out -> {
                    write(out, OK + "\r\n" + advertisement(1));
                    slowPartStarted.countDown();
                    dripRefs(out, 1);
                };
        Answer slowPack =
                out -> {
                    write(out, ok("result") + "\r\n" + pktLine("shallow " + COMMIT) + "0000");
                    write(out, pktLine("NAK\n") + pktLine("\1PACK\0\0\0\2\0\0\0\1"));
                    slowPartStarted.countDown();
                    // JGit waits for 8 KB before it looks at the data, so any data will do.
                    while (keepsSending()) {
                        write(out, pktLine("\1x"));
                    }
                };
        Answer slowPackHeaders =
                out -> {
                    slowPartStarted.countDown();
                    drip(out, true);
                };
        switch (part) {
            case "refs" -> answer(refs, slowRefs);
            case "pack headers" -> answer(refs, refs, slowPackHeaders);
            default -> answer(refs, refs, slowPack);
        }
    }

    private void assertProblem(BooleanSupplier cancelled, Problem problem) {
        assertThatThrownBy(() -> listBranches(cancelled))
                .isInstanceOfSatisfying(
                        GitImportException.class,
                        e -> assertThat(e.getProblem()).isEqualTo(problem));
    }

    private interface Answer {
        void writeTo(OutputStream out) throws IOException, InterruptedException;
    }

    /** Gives each connection the next answer. */
    private void answer(Answer... answers) {
        Thread.ofVirtual()
                .start(
                        () -> {
                            try {
                                for (var answer : answers) {
                                    try (Socket socket = server.accept()) {
                                        readRequest(socket);
                                        connected.countDown();
                                        answer.writeTo(socket.getOutputStream());
                                    }
                                }
                            } catch (IOException _) {
                                connectionClosed.countDown();
                            } catch (InterruptedException _) {
                                Thread.currentThread().interrupt();
                            }
                        });
    }

    private static void readRequest(Socket socket) throws IOException {
        var in = socket.getInputStream();
        var request = new StringBuilder();
        while (request.indexOf("\r\n\r\n") < 0) {
            var next = in.read();
            if (next < 0) {
                throw new EOFException("The client disconnected before it sent the request.");
            }
            request.append((char) next);
        }
    }

    /** Sends a little every few milliseconds until the client disconnects. */
    private void drip(OutputStream out, boolean inHeaders)
            throws IOException, InterruptedException {
        if (!inHeaders) {
            write(out, OK + "\r\n" + advertisement(0));
            dripRefs(out, 0);
            return;
        }
        write(out, OK);
        for (var index = 0; keepsSending(); index++) {
            write(out, "X-Header-" + index + ": x\r\n");
        }
    }

    private void dripRefs(OutputStream out, int firstIndex)
            throws IOException, InterruptedException {
        for (var index = firstIndex; keepsSending(); index++) {
            write(out, ref(index));
        }
    }

    private boolean keepsSending() throws InterruptedException {
        Thread.sleep(50);
        return Instant.now().isBefore(lastAnswer);
    }

    private static void send(OutputStream out, String body, boolean compressed) throws IOException {
        write(out, OK + (compressed ? "Content-Encoding: gzip\r\n" : "") + "\r\n");
        var content = new ByteArrayOutputStream();
        try (var target = compressed ? new GZIPOutputStream(content) : content) {
            write(target, body);
        }
        out.write(content.toByteArray());
        out.flush();
    }

    /** Returns the start of an answer, without the flush packet that ends the refs. */
    private static String advertisement(int branches) {
        var body = new StringBuilder(pktLine("# service=git-upload-pack\n") + "0000");
        for (var index = 0; index < branches; index++) {
            body.append(ref(index));
        }
        return body.toString();
    }

    private static String ok(String kind) {
        return "HTTP/1.1 200 OK\r\n"
                + "Content-Type: application/x-git-upload-pack-"
                + kind
                + "\r\n"
                + "Connection: close\r\n";
    }

    private static String ref(int index) {
        return pktLine(
                COMMIT + " refs/heads/branch-" + index + (index == 0 ? CAPABILITIES : "") + "\n");
    }

    private static String pktLine(String content) {
        return "%04x%s".formatted(content.length() + 4, content);
    }

    private static void write(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
