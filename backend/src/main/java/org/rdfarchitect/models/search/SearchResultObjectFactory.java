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

package org.rdfarchitect.models.search;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ResultSet;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.models.cim.CIMQuerySolutionParser;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.CIMQueryVars;
import org.rdfarchitect.models.search.data.ResultType;
import org.rdfarchitect.models.search.data.SearchResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Factory class that provides static methods for creating SearchResults from queries */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class SearchResultObjectFactory {

    /**
     * Creates a List of {@link SearchResult SearchResults} with one result per URI. A resource with
     * several stereotypes, labels or packages spans several rows.
     *
     * @param graphIdentifier {@link GraphIdentifier} with workspaceName and schemaName of the graph
     *     to be searched.
     * @param queryResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return List of {@link SearchResult SearchResults}, in the order of the rows.
     */
    public static List<SearchResult> createSearchResultObjectList(
            GraphIdentifier graphIdentifier, ResultSet queryResultSet) {
        var rowsByUri = new LinkedHashMap<URI, List<QuerySolution>>();
        while (queryResultSet.hasNext()) {
            var row = queryResultSet.next();
            var uri = new CIMQuerySolutionParser(row).getURI(CIMQueryVars.URI);
            rowsByUri.computeIfAbsent(uri, key -> new ArrayList<>()).add(row);
        }
        return rowsByUri.values().stream()
                .map(rows -> createSearchResult(graphIdentifier, rows))
                .toList();
    }

    /**
     * Creates a {@link SearchResult} from the rows of one resource. The values come from the first
     * row; a property is an attribute if any row has an attribute stereotype.
     *
     * @param graphIdentifier {@link GraphIdentifier} with workspaceName and schemaName of the graph
     *     to be searched.
     * @param rows {@link QuerySolution QuerySolutions} of one resource with results bound to
     *     variables from {@link CIMQueryVars CIMQueryVars}.
     * @return {@link SearchResult}
     */
    private static SearchResult createSearchResult(
            GraphIdentifier graphIdentifier, List<QuerySolution> rows) {
        var parser = new CIMQuerySolutionParser(rows.getFirst());

        ResultType type;
        UUID packageUUID = null;
        RDFSLabel packageLabel = null;
        URI parentClassUri = null;
        UUID parentClassUUID = null;

        var typeInfo = parser.getType(CIMQueryVars.TYPE_URI, CIMQueryVars.TYPE_LABEL);
        switch (typeInfo.getUri().getSuffix()) {
            case "Class" -> {
                type = ResultType.CLASS;
                var pack =
                        parser.getBelongsToCategory(
                                CIMQueryVars.PACKAGE_URI,
                                CIMQueryVars.PACKAGE_LABEL,
                                CIMQueryVars.PACKAGE_UUID);
                if (pack != null) {
                    packageUUID = pack.getUuid();
                    packageLabel = pack.getLabel();
                }
            }
            case "Property" -> {
                var domain = parser.getDomain(CIMQueryVars.DOMAIN_URI, CIMQueryVars.DOMAIN_LABEL);
                var domainUUID = parser.getDomainUUID(CIMQueryVars.DOMAIN_UUID);
                var pack =
                        parser.getBelongsToCategory(
                                CIMQueryVars.PACKAGE_URI,
                                CIMQueryVars.PACKAGE_LABEL,
                                CIMQueryVars.PACKAGE_UUID);
                type = hasAttributeStereotype(rows) ? ResultType.ATTRIBUTE : ResultType.ASSOCIATION;
                parentClassUri = domain.getUri();
                parentClassUUID = domainUUID;
                if (pack != null) {
                    packageUUID = pack.getUuid();
                    packageLabel = pack.getLabel();
                }
            }
            case "ClassCategory" -> {
                type = ResultType.PACKAGE;
                packageUUID = parser.getUUID(CIMQueryVars.UUID);
            }
            default -> {
                var pack =
                        parser.getBelongsToCategory(
                                CIMQueryVars.PACKAGE_URI,
                                CIMQueryVars.PACKAGE_LABEL,
                                CIMQueryVars.PACKAGE_UUID);
                type = ResultType.ENUMTYPE;
                parentClassUri = parser.getURI(CIMQueryVars.TYPE_URI);
                parentClassUUID = parser.getUUID(CIMQueryVars.TYPE_UUID);
                if (pack != null) {
                    packageUUID = pack.getUuid();
                    packageLabel = pack.getLabel();
                }
            }
        }

        return SearchResult.builder()
                .workspaceName(graphIdentifier.workspaceName())
                .schemaName(graphIdentifier.schemaName())
                .uri(parser.getURI(CIMQueryVars.URI))
                .uuid(parser.getUUID(CIMQueryVars.UUID))
                .label(parser.getLabel(CIMQueryVars.LABEL))
                .type(type)
                .parentClassUri(parentClassUri)
                .parentClassUUID(parentClassUUID)
                .packageUUID(packageUUID)
                .packageLabel(packageLabel)
                .build();
    }

    private static boolean hasAttributeStereotype(List<QuerySolution> rows) {
        return rows.stream()
                .map(row -> new CIMQuerySolutionParser(row).getStereotype(CIMQueryVars.STEREOTYPE))
                .anyMatch(
                        stereotype ->
                                stereotype != null
                                        && stereotype.getStereotype().contains("attribute"));
    }
}
