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

import lombok.experimental.UtilityClass;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Runs a request to a Git host with a limit on its total time. The request runs on a virtual thread
 * of its own: interrupting a virtual thread closes the socket it is blocked on, which a platform
 * thread does not do.
 */
@UtilityClass
class InterruptibleLookup {

    private static final long CANCEL_CHECK_NANOS = TimeUnit.MILLISECONDS.toNanos(100);

    /**
     * Runs the request and waits for its result.
     *
     * @param request the request to the Git host
     * @param timeout how long the request may take in total
     * @param cancelled tells whether the caller no longer needs the result
     * @param stopped set before the thread is interrupted. The request has to check it before it
     *     waits for the Git host, because JGit clears interrupts between two reads
     * @return the result of the request
     * @throws TimeoutException if the request took too long; its connection is closed
     * @throws CancellationException if the caller cancelled; the connection is closed
     * @throws ExecutionException if the request failed
     */
    <T> T run(
            Callable<T> request, Duration timeout, BooleanSupplier cancelled, AtomicBoolean stopped)
            throws TimeoutException, ExecutionException {
        var task = new FutureTask<>(request);
        var thread = Thread.ofVirtual().name("git-lookup").unstarted(task);
        return waitForResult(task, thread, timeout, cancelled, stopped);
    }

    /**
     * Runs the request like {@link #run}, but returns or throws only after its thread has ended.
     * The caller can then delete the files that the request writes. The lookup of a host address
     * cannot be interrupted, so the end can be delayed until it returns.
     *
     * @param request the request to the Git host
     * @param timeout how long the request may take in total
     * @param cancelled tells whether the caller no longer needs the result
     * @param stopped set before the thread is interrupted, see {@link #run}
     * @return the result of the request
     * @throws TimeoutException if the request took too long; its connection is closed
     * @throws CancellationException if the caller cancelled; the connection is closed
     * @throws ExecutionException if the request failed
     */
    <T> T runToEnd(
            Callable<T> request, Duration timeout, BooleanSupplier cancelled, AtomicBoolean stopped)
            throws TimeoutException, ExecutionException {
        var task = new FutureTask<>(request);
        var thread = Thread.ofVirtual().name("git-fetch").unstarted(task);
        try {
            return waitForResult(task, thread, timeout, cancelled, stopped);
        } finally {
            waitForEnd(thread);
        }
    }

    /** Interrupts the thread repeatedly, because JGit can clear an interrupt. */
    private void waitForEnd(Thread thread) {
        var interrupted = false;
        while (thread.isAlive()) {
            thread.interrupt();
            try {
                thread.join(Duration.ofNanos(CANCEL_CHECK_NANOS));
            } catch (InterruptedException _) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private <T> T waitForResult(
            FutureTask<T> task,
            Thread thread,
            Duration timeout,
            BooleanSupplier cancelled,
            AtomicBoolean stopped)
            throws TimeoutException, ExecutionException {
        var end = System.nanoTime() + timeout.toNanos();
        try {
            while (true) {
                if (cancelled.getAsBoolean()) {
                    throw new CancellationException("The read from Git was cancelled.");
                }
                var remaining = end - System.nanoTime();
                if (remaining <= 0) {
                    throw new TimeoutException();
                }
                if (thread.getState() == Thread.State.NEW) {
                    thread.start();
                }
                try {
                    return task.get(Math.min(remaining, CANCEL_CHECK_NANOS), TimeUnit.NANOSECONDS);
                } catch (TimeoutException _) {
                    // Checks the limit and the cancellation again.
                }
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            throw new CancellationException("The read from Git was interrupted.");
        } finally {
            stopped.set(true);
            thread.interrupt();
        }
    }
}
