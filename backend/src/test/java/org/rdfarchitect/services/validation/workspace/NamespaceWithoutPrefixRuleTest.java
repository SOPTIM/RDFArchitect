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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.validation.IssueOccurrenceDTO;
import org.rdfarchitect.api.dto.validation.ValidationSeverity;
import org.rdfarchitect.api.dto.workspace.AvailableNamespaceDTO;
import org.rdfarchitect.services.select.ListAvailableNamespacesUseCase;
import org.rdfarchitect.services.validation.workspace.rule.NamespaceWithoutPrefixRule;

import java.util.List;

class NamespaceWithoutPrefixRuleTest extends WorkspaceValidationTestBase {

    private static final String EXT = "http://example.org/ext#";

    private ListAvailableNamespacesUseCase listAvailableNamespacesUseCase;
    private NamespaceWithoutPrefixRule rule;

    @BeforeEach
    void setUp() {
        listAvailableNamespacesUseCase = mock(ListAvailableNamespacesUseCase.class);
        rule = new NamespaceWithoutPrefixRule(listAvailableNamespacesUseCase);
    }

    @Test
    void validate_noGeneratedPrefix_reportsNothing() {
        returnNamespaces("EQ", new AvailableNamespaceDTO(EXT, null, true, false, false));

        var report = validate(rule, profile("EQ", model()));

        assertThat(report.getIssues()).isEmpty();
    }

    @Test
    void validate_generatedPrefixInTwoSchemas_reportsOneWarningWithBothSchemas() {
        returnNamespaces("EQ", new AvailableNamespaceDTO(EXT, null, true, false, true));
        returnNamespaces("SSH", new AvailableNamespaceDTO(EXT, null, true, true, true));

        var report = validate(rule, profile("EQ", model()), profile("SSH", model()));

        assertThat(issues(report, ValidationSeverity.WARNING))
                .singleElement()
                .satisfies(
                        issue -> {
                            assertThat(issue.getResourceUri()).isEqualTo(EXT);
                            assertThat(issue.getMessage())
                                    .isEqualTo(
                                            "Namespace has no prefix, RDF/XML exports use a"
                                                    + " generated prefix such as j.0 for it: "
                                                    + EXT);
                            assertThat(issue.getOccurrences())
                                    .extracting(IssueOccurrenceDTO::getSchemaName)
                                    .containsExactly(schemaName("EQ"), schemaName("SSH"));
                        });
    }

    private void returnNamespaces(String keyword, AvailableNamespaceDTO... namespaces) {
        when(listAvailableNamespacesUseCase.listAvailableNamespaces(WORKSPACE, schemaName(keyword)))
                .thenReturn(List.of(namespaces));
    }

    private static String schemaName(String keyword) {
        return "http://example.org/graph/" + keyword;
    }
}
