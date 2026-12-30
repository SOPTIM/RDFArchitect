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

package org.rdfarchitect.git;

/**
 * Who a commit names as author and committer.
 *
 * @param name the name
 * @param email the email address
 */
public record GitAuthor(String name, String email) {

    /** For exports without an author of their own. */
    public static final GitAuthor RDF_ARCHITECT =
            new GitAuthor("RDFArchitect", "rdfarchitect@noreply.invalid");
}
