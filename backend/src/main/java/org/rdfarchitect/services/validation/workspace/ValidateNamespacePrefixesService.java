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

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.validation.ValidationReportDTO;
import org.rdfarchitect.api.dto.validation.ValidationSeverity;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.services.validation.workspace.rule.NamespaceWithoutPrefixRule;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ValidateNamespacePrefixesService implements ValidateNamespacePrefixesUseCase {

    private final NamespaceWithoutPrefixRule namespaceWithoutPrefixRule;

    @Override
    public ValidationReportDTO validateNamespacePrefixes(GraphIdentifier graphIdentifier) {
        var issues = namespaceWithoutPrefixRule.findingsForSchema(graphIdentifier);
        var hasErrors =
                issues.stream().anyMatch(issue -> issue.getSeverity() == ValidationSeverity.ERROR);
        return ValidationReportDTO.builder().valid(!hasErrors).issues(issues).build();
    }
}
