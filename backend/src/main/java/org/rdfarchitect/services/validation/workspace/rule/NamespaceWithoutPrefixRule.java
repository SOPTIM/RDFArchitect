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

import org.rdfarchitect.api.dto.validation.ValidationSeverity;
import org.rdfarchitect.api.dto.workspace.AvailableNamespaceDTO;
import org.rdfarchitect.services.rendering.CIMProfileModel;
import org.rdfarchitect.services.select.ListAvailableNamespacesUseCase;
import org.rdfarchitect.services.validation.workspace.IssueCollector;
import org.rdfarchitect.services.validation.workspace.WorkspaceValidationContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Reports namespaces that RDF/XML exports write with a generated prefix such as {@code j.0}. */
@Component
@RequiredArgsConstructor
public class NamespaceWithoutPrefixRule implements WorkspaceValidationRule {

    private static final String ID = "namespace-without-prefix";

    private static final ValidationSeverity SEVERITY = ValidationSeverity.WARNING;

    private final ListAvailableNamespacesUseCase listAvailableNamespacesUseCase;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Namespace prefix";
    }

    @Override
    public void validate(WorkspaceValidationContext context, IssueCollector issues) {
        var profilesByNamespace = new TreeMap<String, List<CIMProfileModel>>();
        for (var profile : context.getProfiles()) {
            listAvailableNamespacesUseCase
                    .listAvailableNamespaces(context.getWorkspaceName(), profile.schemaName())
                    .stream()
                    .filter(AvailableNamespaceDTO::generatesRdfXmlPrefix)
                    .forEach(
                            namespace ->
                                    profilesByNamespace
                                            .computeIfAbsent(
                                                    namespace.iri(), _ -> new ArrayList<>())
                                            .add(profile));
        }

        var occurrences = context.getOccurrences();
        profilesByNamespace.forEach(
                (namespace, profiles) ->
                        issues.report(
                                this,
                                SEVERITY,
                                namespace,
                                "Namespace has no prefix, RDF/XML exports use a generated prefix"
                                        + " such as j.0 for it: "
                                        + namespace,
                                profiles.stream()
                                        .map(profile -> occurrences.of(profile, namespace))
                                        .toList()));
    }
}
