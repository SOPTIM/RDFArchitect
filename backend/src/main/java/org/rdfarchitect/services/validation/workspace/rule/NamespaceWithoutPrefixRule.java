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

package org.rdfarchitect.services.validation.workspace.rule;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.validation.ValidationIssueDTO;
import org.rdfarchitect.api.dto.validation.ValidationSeverity;
import org.rdfarchitect.api.dto.workspace.AvailableNamespaceDTO;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.services.rendering.CIMProfileModel;
import org.rdfarchitect.services.select.ListAvailableNamespacesUseCase;
import org.rdfarchitect.services.validation.workspace.IssueCollector;
import org.rdfarchitect.services.validation.workspace.WorkspaceValidationContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/** Reports namespaces that RDF/XML exports write with a generated prefix such as {@code j.0}. */
@Component
@RequiredArgsConstructor
public class NamespaceWithoutPrefixRule implements WorkspaceValidationRule {

    private static final String ID = "namespace-without-prefix";

    private static final String LABEL = "Namespace prefix";

    private static final ValidationSeverity SEVERITY = ValidationSeverity.WARNING;

    private final ListAvailableNamespacesUseCase listAvailableNamespacesUseCase;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return LABEL;
    }

    @Override
    public void validate(WorkspaceValidationContext context, IssueCollector issues) {
        // Keyed by IRI alone: the same namespace reaches this from every schema that uses it, and
        // all that differs between those is the schema, which becomes an occurrence.
        var profilesByNamespace =
                new TreeMap<AvailableNamespaceDTO, List<CIMProfileModel>>(
                        Comparator.comparing(AvailableNamespaceDTO::iri));
        for (var profile : context.getProfiles()) {
            for (var namespace :
                    withGeneratedPrefix(context.getWorkspaceName(), profile.schemaName())) {
                profilesByNamespace
                        .computeIfAbsent(namespace, _ -> new ArrayList<>())
                        .add(profile);
            }
        }

        var occurrences = context.getOccurrences();
        profilesByNamespace.forEach(
                (namespace, profiles) ->
                        issues.report(
                                this,
                                SEVERITY,
                                namespace.iri(),
                                messageFor(namespace),
                                profiles.stream()
                                        .map(profile -> occurrences.of(profile, namespace.iri()))
                                        .toList()));
    }

    /**
     * What this rule finds in one schema on its own, for a caller that is about that schema rather
     * than about the workspace. The findings carry no occurrences: they are all about the one
     * schema that was asked for.
     *
     * @param graphIdentifier the workspace and schema to inspect
     * @return one finding per namespace an RDF/XML export of the schema writes with a generated
     *     prefix, sorted by IRI
     */
    public List<ValidationIssueDTO> findingsForSchema(GraphIdentifier graphIdentifier) {
        return withGeneratedPrefix(
                        graphIdentifier.workspaceName(), graphIdentifier.schemaName())
                .stream()
                .map(
                        namespace ->
                                ValidationIssueDTO.builder()
                                        .ruleId(ID)
                                        .ruleLabel(LABEL)
                                        .severity(SEVERITY)
                                        .resourceUri(namespace.iri())
                                        .message(messageFor(namespace))
                                        .build())
                .toList();
    }

    private List<AvailableNamespaceDTO> withGeneratedPrefix(
            String workspaceName, String schemaName) {
        return listAvailableNamespacesUseCase.listAvailableNamespaces(workspaceName, schemaName)
                .stream()
                .filter(AvailableNamespaceDTO::generatesRdfXmlPrefix)
                .toList();
    }

    private static String messageFor(AvailableNamespaceDTO namespace) {
        var message =
                "Namespace has no prefix, RDF/XML exports use a generated prefix such as j.0 for"
                        + " it: "
                        + namespace.iri();
        if (namespace.configuredPrefix() == null) {
            return message;
        }
        return message + " (configured as \"" + namespace.configuredPrefix() + "\")";
    }
}
