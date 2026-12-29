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

package org.rdfarchitect.services.update.classes;

import org.rdfarchitect.api.dto.dl.ClassLayoutPositionDTO;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.database.GraphIdentifier;

import java.util.UUID;

public interface AddClassUseCase {

    /**
     * Constructs a new class and adds it to the specified graph, optionally at a given initial
     * diagram layout position.
     *
     * @param graphIdentifier The schema name and database name of the graph to add the class to.
     * @param packageDTO The Package to which the class will be added.
     * @param classURIPrefix The prefix of the class to be added.
     * @param className The name of the class to be added.
     * @param classLayoutPosition The initial diagram position of the class, or {@code null} to
     *     place the class at the origin. Without a position, a package that was never opened gets
     *     no layout data.
     * @return The UUID of the newly created class.
     */
    UUID addClass(
            GraphIdentifier graphIdentifier,
            PackageDTO packageDTO,
            String classURIPrefix,
            String className,
            ClassLayoutPositionDTO classLayoutPosition);
}
