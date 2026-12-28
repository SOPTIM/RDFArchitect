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

package org.rdfarchitect.services.archive;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;

import org.rdfarchitect.models.git.GitLink;

/**
 * The Git link of a workspace as it is stored in the manifest. Every field may be missing, so that
 * an incomplete link does not reject the whole file.
 */
public record ArchivedGitLink(
        @JsonSetter(nulls = Nulls.SET) String repositoryUrl,
        @JsonSetter(nulls = Nulls.SET) String branch,
        @JsonSetter(nulls = Nulls.SET) String path,
        @JsonSetter(nulls = Nulls.SET) String commitId) {

    /** Returns the stored form of a Git link, or {@code null} if there is none. */
    public static ArchivedGitLink of(GitLink gitLink) {
        if (gitLink == null) {
            return null;
        }
        return new ArchivedGitLink(
                gitLink.repositoryUrl(), gitLink.branch(), gitLink.path(), gitLink.commitId());
    }

    /** Returns whether no field is missing. */
    @JsonIgnore
    public boolean isComplete() {
        return repositoryUrl != null && branch != null && path != null && commitId != null;
    }

    public GitLink toGitLink() {
        return new GitLink(repositoryUrl, branch, path, commitId);
    }
}
