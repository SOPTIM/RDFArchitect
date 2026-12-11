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

import java.util.List;

/**
 * The files of a folder of a Git repository, as read from one commit.
 *
 * @param branch the name of the branch the commit was read from, also when the default branch was
 *     asked for
 * @param path the folder, empty for the repository root
 * @param commitId the full id of the commit
 * @param files the files directly in the folder that were asked for
 */
public record GitFolder(String branch, String path, String commitId, List<GitFile> files) {}
