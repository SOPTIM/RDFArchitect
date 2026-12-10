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

package org.rdfarchitect.api.dto.workspace;

/**
 * A namespace that exists in a workspace, either because its schemas use it or because the
 * application configures it.
 *
 * @param iri the namespace IRI, ending with {@code #} or {@code /}
 * @param configuredPrefix the prefix the application configures for the namespace, without a
 *     trailing colon, or {@code null} if it is not configured
 * @param usedAsPredicate whether a schema uses the namespace for a predicate. RDF/XML exports
 *     generate a prefix such as {@code j.0} for such a namespace if the workspace defines none.
 * @param usedAsResource whether a schema uses the namespace for a subject or object
 * @param generatesRdfXmlPrefix whether RDF/XML exports write the namespace with a generated prefix
 *     such as {@code j.0}: it is used as a predicate, has no workspace prefix and is not declared
 *     by the RDF/XML writer itself
 */
public record AvailableNamespaceDTO(
        String iri,
        String configuredPrefix,
        boolean usedAsPredicate,
        boolean usedAsResource,
        boolean generatesRdfXmlPrefix) {}
