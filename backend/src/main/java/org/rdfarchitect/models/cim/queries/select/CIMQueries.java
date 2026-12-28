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

package org.rdfarchitect.models.cim.queries.select;

import static org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder.Mode.OPTIONAL;
import static org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder.Mode.REQUIRED;

import lombok.experimental.UtilityClass;

import org.apache.jena.arq.querybuilder.SelectBuilder;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.queries.CIMQueryVars;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;

import java.util.List;

@UtilityClass
public class CIMQueries {

    /**
     * Get a {@link SelectBuilder} for a query that retrieves a list of specified classes.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param classUUIDs The possible UUIDs of the classes to retrieve, set to null to retrieve all
     *     classes.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public SelectBuilder getSpecifiedClassesQuery(
            PrefixMapping prefixMapping, String schemaName, List<String> classUUIDs) {

        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setOrder()
                        .setType(RDFS.Class)
                        .setGraph(schemaName)
                        .build();

        var builder = new CIMQueryBuilder(baseQuery, classUUIDs);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendPackageQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves a list of classes.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public SelectBuilder getClassesQuery(PrefixMapping prefixMapping, String schemaName) {

        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setOrder()
                        .setType(RDFS.Class)
                        .setGraph(schemaName)
                        .build();

        var builder = new CIMQueryBuilder(baseQuery);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendPackageQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the class with the given UUID.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param classUUID The UUID of the class to retrieve, set to null to retrieve all classes.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public SelectBuilder getClassQuery(
            PrefixMapping prefixMapping, String schemaName, String classUUID) {

        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setOrder()
                        .setType(RDFS.Class)
                        .setGraph(schemaName)
                        .build();

        var builder = new CIMQueryBuilder(baseQuery, classUUID);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendPackageQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the attributes of a class.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param classUUID The UUID of the class to retrieve the attributes of.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public SelectBuilder getAttributesQuery(
            PrefixMapping prefixMapping, String classUUID, String schemaName) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .setOrder()
                        .setType(RDF.Property)
                        .setDomain(classUUID)
                        .filterStereotypes(CIMStereotypes.attribute.getURI())
                        .build();
        var builder = new CIMQueryBuilder(baseQuery);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendMultiplicityQuery(REQUIRED)
                .appendDomainQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendIsFixedQuery(OPTIONAL)
                .appendIsDefaultQuery(OPTIONAL)
                .appendDataTypeQuery(OPTIONAL)
                .appendRangeQuery(OPTIONAL)
                .appendStereotypeQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the associations of a class.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param classUUID The UUID of the class to retrieve the associations of.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public SelectBuilder getAssociationPairsQuery(
            PrefixMapping prefixMapping, String classUUID, String schemaName) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .setGraph(schemaName)
                        .addPrefixes(prefixMapping)
                        .setOrder()
                        .setType(RDF.Property)
                        .setDomain(classUUID)
                        .addWhereThisNotExists(
                                CIMS.stereotype.getURI(), CIMStereotypes.attribute.getURI())
                        .build();

        var builder = new CIMQueryBuilder(baseQuery);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendRangeQuery(REQUIRED)
                .appendAssociationUsedQuery(REQUIRED)
                .appendInverseRoleNameQuery(REQUIRED)
                .appendMultiplicityQuery(REQUIRED)
                .appendDomainQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                // inverse
                .appendInverseUuidQuery(REQUIRED)
                .appendInverseLabelQuery(REQUIRED)
                .appendInverseMultiplicityQuery(REQUIRED)
                .appendInverseAssociationUsedQuery(REQUIRED)
                .appendInverseCommentQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the associations of a class.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param schemaName The URI of the graph to query.
     * @param classUUID The UUID of the class to retrieve the associations of.
     * @return A {@link SelectBuilder} for the query.
     */
    public SelectBuilder getAssociationsQuery(
            PrefixMapping prefixMapping, String schemaName, String classUUID) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .setGraph(schemaName)
                        .addPrefixes(prefixMapping)
                        .setOrder()
                        .setType(RDF.Property)
                        .setDomain(classUUID)
                        .addWhereThisNotExists(
                                CIMS.stereotype.getURI(), CIMStereotypes.attribute.getURI())
                        .build();

        var builder = new CIMQueryBuilder(baseQuery);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendRangeQuery(REQUIRED)
                .appendAssociationUsedQuery(REQUIRED)
                .appendInverseRoleNameQuery(REQUIRED)
                .appendMultiplicityQuery(REQUIRED)
                .appendDomainQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the stereotypes of a class.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param classUUID The UUID of the class to retrieve the stereotypes of.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public static SelectBuilder getStereotypesQuery(
            PrefixMapping prefixMapping, String classUUID, String schemaName) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .setOrder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .buildWithoutUriVar();

        var builder = new CIMQueryBuilder(baseQuery, classUUID);

        return builder.appendStereotypeQuery(REQUIRED).buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the stereotypes of all subjects
     * carrying one of the given UUIDs in a single query. The UUID of the subject a stereotype
     * belongs to is bound to {@link org.rdfarchitect.models.cim.queries.CIMQueryVars#UUID}, so the
     * results can be grouped per subject.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param subjectUUIDs The UUIDs of the subjects to retrieve the stereotypes of. Must not be
     *     empty, as an empty list would match every subject of the graph.
     * @param schemaName The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public static SelectBuilder getStereotypesForUUIDsQuery(
            PrefixMapping prefixMapping, List<String> subjectUUIDs, String schemaName) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .buildWithoutUriVar();

        var builder = new CIMQueryBuilder(baseQuery, subjectUUIDs);

        return builder.appendUUIDQuery(REQUIRED)
                .appendStereotypeQuery(REQUIRED)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the superclasses of all classes
     * carrying one of the given UUIDs in a single query. The UUID of the class a superclass belongs
     * to is bound to {@link org.rdfarchitect.models.cim.queries.CIMQueryVars#UUID}, so the results
     * can be grouped per class. The superclasses are ordered by their URI.
     *
     * <p>Superclasses are read with a query of their own and not with the class, the way
     * stereotypes are: a class may declare several, and bound in the class query they would
     * multiply its rows so that the same class arrived once per superclass.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param classUUIDs The UUIDs of the classes to retrieve the superclasses of. Must not be
     *     empty, as an empty list would match every class of the graph.
     * @param graphURI The URI of the graph to query.
     * @return A {@link SelectBuilder} for the query.
     */
    public static SelectBuilder getSuperClassesForUUIDsQuery(
            PrefixMapping prefixMapping, List<String> classUUIDs, String graphURI) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(graphURI)
                        .buildWithoutUriVar();

        var builder = new CIMQueryBuilder(baseQuery, classUUIDs);

        return builder.appendUUIDQuery(REQUIRED)
                .appendSuperClassQuery(REQUIRED)
                .buildSelectBuilder()
                .addOrderBy(CIMQueryVars.SUPER_CLASS_URI);
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the enum classes of a graph.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param schemaName The URI of the graph to query.
     * @param enumUUID The UUID of the enum class to retrieve
     * @return A {@link SelectBuilder} for the query.
     */
    public static SelectBuilder getEnumClassesQuery(
            PrefixMapping prefixMapping, String schemaName, String enumUUID) {
        var baseQuery = getBaseEnumQuery(prefixMapping, schemaName);
        var builder = new CIMQueryBuilder(baseQuery, enumUUID);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendPackageQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    /**
     * Get a {@link SelectBuilder} for a query that retrieves the specified enum classes of a graph.
     *
     * @param prefixMapping The {@link PrefixMapping} to use for the query.
     * @param schemaName The URI of the graph to query.
     * @param enumUUIDs The UUIDs of the enum classes to retrieve
     * @return A {@link SelectBuilder} for the query.
     */
    public static SelectBuilder getSpecifiedEnumClassesQuery(
            PrefixMapping prefixMapping, String schemaName, List<String> enumUUIDs) {
        var baseQuery = getBaseEnumQuery(prefixMapping, schemaName);
        var builder = new CIMQueryBuilder(baseQuery, enumUUIDs);

        return builder.appendUUIDQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendPackageQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    private static SelectBuilder getBaseEnumQuery(PrefixMapping prefixMapping, String schemaName) {
        return new CIMBaseQueryBuilder()
                .addPrefixes(prefixMapping)
                .setGraph(schemaName)
                .setOrder()
                .setType(RDFS.Class)
                .filterStereotypes(CIMStereotypes.enumeration.getURI())
                .build();
    }

    public static SelectBuilder getEnumEntriesQuery(
            PrefixMapping prefixMapping, String schemaName, String enumUUID) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .setOrder();
        if (enumUUID != null) {
            baseQuery.setEnumType(enumUUID);
        }
        var builder = new CIMQueryBuilder(baseQuery.build());

        return builder.appendUUIDQuery(REQUIRED)
                .appendTypeQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendStereotypeQuery(OPTIONAL)
                .buildSelectBuilder();
    }

    public static SelectBuilder getEnumEntryQuery(
            PrefixMapping prefixMapping, String schemaName, String enumEntryUUID) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .setOrder()
                        .build();
        var builder = new CIMQueryBuilder(baseQuery, enumEntryUUID);
        return builder.appendTypeQuery(REQUIRED)
                .appendLabelQuery(REQUIRED)
                .appendCommentQuery(OPTIONAL)
                .appendStereotypeQuery(OPTIONAL)
                .buildSelectBuilder();
    }
}
