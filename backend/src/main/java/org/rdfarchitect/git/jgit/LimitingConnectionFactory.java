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

import org.eclipse.jgit.transport.http.HttpConnection;
import org.eclipse.jgit.transport.http.JDKHttpConnection;
import org.eclipse.jgit.transport.http.JDKHttpConnectionFactory;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.Proxy;
import java.net.URL;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPInputStream;

/**
 * Creates HTTP connections that together read at most a number of bytes, and nothing more once they
 * are stopped. Compressed answers count with their unpacked size.
 */
final class LimitingConnectionFactory extends JDKHttpConnectionFactory {

    private static final String CONTENT_ENCODING = "Content-Encoding";
    private static final Set<String> GZIP = Set.of("gzip", "x-gzip");

    private final BooleanSupplier stopped;
    private long remaining;

    LimitingConnectionFactory(long maxBytes, BooleanSupplier stopped) {
        this.remaining = maxBytes;
        this.stopped = stopped;
    }

    @Override
    public HttpConnection create(URL url) throws IOException {
        failIfStopped();
        return new LimitedConnection(url);
    }

    @Override
    public HttpConnection create(URL url, Proxy proxy) throws IOException {
        failIfStopped();
        return new LimitedConnection(url, proxy);
    }

    private void failIfStopped() throws InterruptedIOException {
        if (stopped.getAsBoolean()) {
            throw new InterruptedIOException("The request to the Git host was stopped.");
        }
    }

    /** Thrown by a read once the connections have read more than allowed. */
    static final class AnswerTooLargeException extends IOException {

        AnswerTooLargeException() {
            super("The answer of the Git host is too large.");
        }
    }

    private final class LimitedConnection extends JDKHttpConnection {

        private InputStream content;

        private LimitedConnection(URL url) throws IOException {
            super(url);
        }

        private LimitedConnection(URL url, Proxy proxy) throws IOException {
            super(url, proxy);
        }

        @Override
        public InputStream getInputStream() throws IOException {
            if (content == null) {
                var received = super.getInputStream();
                content = new LimitedStream(isGzip() ? unpack(received) : received);
            }
            return content;
        }

        /** Closes the received stream if it cannot be unpacked. */
        private static InputStream unpack(InputStream received) throws IOException {
            try {
                return new GZIPInputStream(received);
            } catch (IOException e) {
                try {
                    received.close();
                } catch (IOException closeFailure) {
                    e.addSuppressed(closeFailure);
                }
                throw e;
            }
        }

        /** Hides the gzip encoding from JGit, since {@link #getInputStream()} unpacks it. */
        @Override
        public String getHeaderField(String name) {
            return CONTENT_ENCODING.equalsIgnoreCase(name) && isGzip()
                    ? null
                    : super.getHeaderField(name);
        }

        /** Hides the length of a compressed answer, because more is read after unpacking it. */
        @Override
        public int getContentLength() {
            return isGzip() ? -1 : super.getContentLength();
        }

        private boolean isGzip() {
            var encoding = super.getHeaderField(CONTENT_ENCODING);
            return encoding != null && GZIP.contains(encoding);
        }
    }

    private final class LimitedStream extends FilterInputStream {

        private LimitedStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            failIfStopped();
            var next = super.read();
            if (next >= 0) {
                count(1);
            }
            return next;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            failIfStopped();
            var read = super.read(buffer, offset, length);
            count(Math.max(read, 0));
            return read;
        }

        @Override
        public long skip(long n) throws IOException {
            failIfStopped();
            var skipped = super.skip(n);
            count(skipped);
            return skipped;
        }

        private void count(long bytes) throws AnswerTooLargeException {
            remaining -= bytes;
            if (remaining < 0) {
                throw new AnswerTooLargeException();
            }
        }
    }
}
