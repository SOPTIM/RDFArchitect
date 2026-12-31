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

package org.rdfarchitect.shacl.profile;

import java.util.Map;
import java.util.Set;

/**
 * What a PROF file says about one profile.
 *
 * @param token the short name to show, such as {@code EQ}, {@code null} if the file states none
 * @param versionIris the version IRIs by which a schema belongs to the profile
 * @param rolesByFileName the names of the constraints files of the profile, each with its roles
 */
public record Profile(
        String token, Set<String> versionIris, Map<String, Set<String>> rolesByFileName) {}
