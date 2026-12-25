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

package org.rdfarchitect.models.changelog;

import java.util.UUID;

/**
 * Which versions of a file lie before and after a commit. Points at the texts instead of holding
 * them: the history keeps a text as long as it keeps the entry that names its revision.
 *
 * @param id the file's id, which a rename keeps
 * @param nameBefore the name the commit found, or {@code null} if it created the file
 * @param revisionBefore the revision the commit found, or {@code null} if it created the file
 * @param nameAfter the name the commit left, or {@code null} if it deleted the file
 * @param revisionAfter the revision the commit left, or {@code null} if it deleted the file
 */
public record FileChange(
        UUID id,
        String nameBefore,
        String revisionBefore,
        String nameAfter,
        String revisionAfter) {}
