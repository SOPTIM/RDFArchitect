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

package org.rdfarchitect.services.validation.workspace;

import org.rdfarchitect.api.dto.validation.ValidationReportDTO;
import org.rdfarchitect.database.GraphIdentifier;

public interface ValidateNamespacePrefixesUseCase {

    /**
     * Checks which namespaces an RDF/XML export of a schema would write with a generated prefix
     * such as {@code j.0}.
     *
     * <p>This is the namespace prefix rule of the workspace validation on its own, for a caller
     * that is about to export one schema. The other workspace rules are not run.
     *
     * @param graphIdentifier the workspace and schema to inspect
     * @return the report with one finding per namespace that has no prefix
     * @throws org.rdfarchitect.exception.database.ResourceNotFoundException if the schema does not
     *     exist
     */
    ValidationReportDTO validateNamespacePrefixes(GraphIdentifier graphIdentifier);
}
