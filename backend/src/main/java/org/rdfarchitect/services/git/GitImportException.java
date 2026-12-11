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

import lombok.Getter;

import org.springframework.http.HttpStatus;

/**
 * Thrown when the files of a workspace cannot be read from Git. The message is meant for the user
 * and never contains the token.
 */
@Getter
public class GitImportException extends RuntimeException {

    /** The kinds of problems, each with the HTTP status it is answered with. */
    @Getter
    public enum Reason {
        INVALID_URL(HttpStatus.BAD_REQUEST),
        URL_WITH_CREDENTIALS(HttpStatus.BAD_REQUEST),
        HOST_NOT_ALLOWED(HttpStatus.FORBIDDEN),
        REPOSITORY_NOT_ACCESSIBLE(HttpStatus.NOT_FOUND),
        BRANCH_NOT_FOUND(HttpStatus.NOT_FOUND),
        PATH_NOT_FOUND(HttpStatus.NOT_FOUND),
        NO_IMPORTABLE_FILES(HttpStatus.UNPROCESSABLE_CONTENT),
        HOST_NOT_REACHABLE(HttpStatus.BAD_GATEWAY),
        TIME_LIMIT_EXCEEDED(HttpStatus.GATEWAY_TIMEOUT),
        SIZE_LIMIT_EXCEEDED(HttpStatus.CONTENT_TOO_LARGE);

        private final HttpStatus status;

        Reason(HttpStatus status) {
            this.status = status;
        }
    }

    private final Reason reason;

    public GitImportException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public GitImportException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }
}
