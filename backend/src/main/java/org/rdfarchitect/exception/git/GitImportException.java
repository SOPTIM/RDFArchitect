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

package org.rdfarchitect.exception.git;

import lombok.Getter;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Thrown when a workspace cannot be read from Git or written to it. The message is meant for the
 * user and never contains the token. The answer carries the problem as property {@code problem}
 * next to the message in {@code detail}.
 */
@Getter
public class GitImportException extends ResponseStatusException {

    /**
     * The kinds of problems, each with the HTTP status it is answered with: 400 for an invalid
     * request, 403 for a host the server does not allow, 409 for a request that conflicts with
     * another one of the same session or with the state of the branch, 429 for too many lookups,
     * previews or exports at once, 422 for everything the Git host or the repository causes.
     */
    @Getter
    public enum Problem {
        INVALID_URL(HttpStatus.BAD_REQUEST),
        URL_WITH_CREDENTIALS(HttpStatus.BAD_REQUEST),
        INVALID_PATH(HttpStatus.BAD_REQUEST),
        INVALID_AUTHOR(HttpStatus.BAD_REQUEST),
        HOST_NOT_ALLOWED(HttpStatus.FORBIDDEN),
        LOOKUP_REPLACED(HttpStatus.CONFLICT),
        TOO_MANY_LOOKUPS(HttpStatus.TOO_MANY_REQUESTS),
        PREVIEW_STILL_RUNNING(HttpStatus.CONFLICT),
        TOO_MANY_PREVIEWS(HttpStatus.TOO_MANY_REQUESTS),
        FILE_EXISTS(HttpStatus.CONFLICT),
        OTHER_WORKSPACE_FILE(HttpStatus.CONFLICT),
        CONFIRMATION_REQUIRED(HttpStatus.CONFLICT),
        AMBIGUOUS_SCHEMA_FILE(HttpStatus.CONFLICT),
        TOO_MANY_EXPORTS(HttpStatus.TOO_MANY_REQUESTS),
        BRANCH_CHANGED(HttpStatus.CONFLICT),
        SCHEMA_NOT_WRITABLE(HttpStatus.UNPROCESSABLE_CONTENT),
        PUSH_REJECTED(HttpStatus.UNPROCESSABLE_CONTENT),
        REPOSITORY_NOT_ACCESSIBLE(HttpStatus.UNPROCESSABLE_CONTENT),
        BRANCH_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT),
        AMBIGUOUS_NAME(HttpStatus.UNPROCESSABLE_CONTENT),
        PREVIEW_EXPIRED(HttpStatus.UNPROCESSABLE_CONTENT),
        PREVIEW_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT),
        PATH_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT),
        MULTIPLE_WORKSPACE_FILES(HttpStatus.UNPROCESSABLE_CONTENT),
        NO_IMPORTABLE_FILES(HttpStatus.UNPROCESSABLE_CONTENT),
        HOST_NOT_REACHABLE(HttpStatus.UNPROCESSABLE_CONTENT),
        TIME_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_CONTENT),
        SIZE_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_CONTENT);

        private final HttpStatus status;

        Problem(HttpStatus status) {
            this.status = status;
        }
    }

    private final Problem problem;

    public GitImportException(Problem problem, String message) {
        this(problem, message, null);
    }

    public GitImportException(Problem problem, String message, Throwable cause) {
        super(problem.getStatus(), message, cause);
        this.problem = problem;
        getBody().setProperty("problem", problem.name());
    }
}
