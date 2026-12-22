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

package org.rdfarchitect.services.select;

import static org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder.Mode.OPTIONAL;
import static org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder.Mode.REQUIRED;

import lombok.RequiredArgsConstructor;

import org.apache.jena.arq.querybuilder.SelectBuilder;
import org.apache.jena.graph.Node;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.api.dto.ClassUMLAdaptedDTO;
import org.rdfarchitect.api.dto.ClassUMLAdaptedMapper;
import org.rdfarchitect.api.dto.packages.PackageDTO;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.config.SchemaConfig;
import org.rdfarchitect.context.UserSettingsContext;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemorySparqlExecutor;
import org.rdfarchitect.exception.database.DataAccessException;
import org.rdfarchitect.models.cim.CIMModifyingUtils;
import org.rdfarchitect.models.cim.CIMQuerySolutionParser;
import org.rdfarchitect.models.cim.data.CIMObjectFactory;
import org.rdfarchitect.models.cim.data.CIMObjectFetcher;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.queries.CIMQueryVars;
import org.rdfarchitect.models.cim.queries.select.CIMBaseQueryBuilder;
import org.rdfarchitect.models.cim.queries.select.CIMQueryBuilder;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.models.cim.umladapted.CIMUMLObjectFactory;
import org.rdfarchitect.models.cim.umladapted.data.CIMClassUMLAdapted;
import org.rdfarchitect.rdf.graph.GraphUtils;
import org.rdfarchitect.rdf.model.wrapper.CimSortedModel;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QueryGraphService
        implements GetClassListUseCase,
                ListDatatypesUseCase,
                GetSchemaUseCase,
                ListInternalPackagesUseCase,
                ListExternalPackagesUseCase,
                ListPrimitivesUseCase,
                ListStereotypesUseCase,
                ResolveIdentifierUseCase {

    private static final String BLANK_PACKAGE_NAME = "default";
    private static final String BLANK_PACKAGE_LANG = "en";

    private final DatabasePort databasePort;
    private final ClassUMLAdaptedMapper classMapper;
    private final PackageMapper packageMapper;

    private final SchemaConfig schemaConfig;

    @Override
    public List<ClassUMLAdaptedDTO> getClassList(
            GraphIdentifier graphIdentifier, boolean includeExternalClasses) {
        var classFilter =
                includeExternalClasses
                        ? """
            {
                ?uri rdf:type rdfs:Class .
            }
            UNION
            {
                ?_any rdfs:domain ?uri .
            }
          """
                        : "?uri rdf:type rdfs:Class .";

        var query =
                """
              PREFIX  cims: <http://iec.ch/TC57/1999/rdf-schema-extensions-19990926#>
              PREFIX  rdf:  <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
              PREFIX  owl:  <http://www.w3.org/2002/07/owl#>
              PREFIX  cim:  <http://iec.ch/TC57/CIM100#>
              PREFIX  xsd:  <http://www.w3.org/2001/XMLSchema#>
              PREFIX  rdfs: <http://www.w3.org/2000/01/rdf-schema#>
              PREFIX  dc:   <http://purl.org/dc/elements/1.1/>

              SELECT DISTINCT ?uri ?uuid ?label ?packageURI ?packageLabel ?packageUUID ?comment
              WHERE
                {
              """
                        + classFilter
                        + """
          ?uri  <http://example.org#uuid>  ?uuid
          OPTIONAL
            { ?uri  rdfs:label  ?label}
          OPTIONAL
            { ?uri  cims:belongsToCategory  ?packageURI
              OPTIONAL
                { ?packageURI  rdfs:label  ?packageLabel}
              OPTIONAL
                { ?packageURI  <http://example.org#uuid>  ?packageUUID}
            }
          OPTIONAL
            { ?uri  rdfs:comment  ?comment}
        }
      ORDER BY ?uri
      """;

        // execute query
        var queryResultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, QueryFactory.create(query), null);

        // format results
        var cimClassList =
                withSuperClasses(
                        graphIdentifier,
                        CIMUMLObjectFactory.createCIMClassUMLAdaptedList(queryResultSet));
        var referencedClassList = getReferencedClassList(graphIdentifier);
        var existingUuids =
                cimClassList.stream().map(CIMClassUMLAdapted::getUuid).collect(Collectors.toSet());

        for (var referencedClass : referencedClassList) {
            if (!existingUuids.contains(referencedClass.getUuid())) {
                cimClassList.add(referencedClass);
            }
        }

        cimClassList.forEach(CIMClassUMLAdapted::nullEmptyLists);
        return classMapper.toDTOList(cimClassList);
    }

    /**
     * Resolves the superclasses of classes that were built straight from a result set. The class
     * queries here cannot bind them: a class may declare several, which would multiply its rows and
     * hand the same class back once per superclass.
     */
    private List<CIMClassUMLAdapted> withSuperClasses(
            GraphIdentifier graphIdentifier, List<CIMClassUMLAdapted> classes) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            return new CIMObjectFetcher(
                            transaction.graph(graphIdentifier.schemaName()).getRdfGraph(),
                            graphIdentifier.schemaName(),
                            transaction.prefixes())
                    .resolveSuperClassesForList(classes);
        }
    }

    private List<CIMClassUMLAdapted> getReferencedClassList(GraphIdentifier graphIdentifier) {
        var query =
                new SelectBuilder()
                        .setDistinct(true)
                        .addVar("?uri")
                        .addVar("?uuid")
                        .addUnion(new SelectBuilder().addWhere("?subject", RDFS.domain, "?uri"))
                        .addUnion(new SelectBuilder().addWhere("?subject", CIMS.datatype, "?uri"))
                        .addOptional("?uri", RDFA.uuid, "?uuid")
                        .build();

        // execute query
        var queryResultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, query, graphIdentifier.schemaName());

        // format results
        return withSuperClasses(
                graphIdentifier, CIMUMLObjectFactory.createCIMClassUMLAdaptedList(queryResultSet));
    }

    @Override
    public List<ClassUMLAdaptedDTO> getFullClassList(GraphIdentifier graphIdentifier) {
        var prefixMapping = databasePort.getPrefixMapping(graphIdentifier.workspaceName());
        var baseList = getClassList(graphIdentifier, false);

        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            return baseList.stream()
                    .filter(dto -> dto.getUuid() != null)
                    .map(
                            dto -> {
                                var fullClass =
                                        CIMUMLObjectFactory.createCIMClassUMLAdapted(
                                                ctx.getRdfGraph(),
                                                graphIdentifier.schemaName(),
                                                prefixMapping,
                                                dto.getUuid().toString());
                                fullClass.nullEmptyLists();
                                return classMapper.toDTO(fullClass);
                            })
                    .toList();
        }
    }

    @Override
    public List<ClassUMLAdaptedDTO> listDatatypes(GraphIdentifier graphIdentifier) {
        // build query
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .addPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()))
                        .setGraph(graphIdentifier.schemaName())
                        .setOrder()
                        .setDistinct()
                        .setType(RDFS.Class)
                        .filterStereotypes(CIMStereotypes.enumeration.getURI(), "Entsoe")
                        .build();
        var query =
                new CIMQueryBuilder(baseQuery)
                        .appendLabelQuery(OPTIONAL)
                        .appendUUIDQuery(OPTIONAL)
                        .appendPackageQuery(OPTIONAL)
                        .appendCommentQuery(OPTIONAL)
                        .build();

        // execute query
        var queryResultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, query, graphIdentifier.schemaName());

        // format results
        var cimClassList =
                withSuperClasses(
                        graphIdentifier,
                        CIMUMLObjectFactory.createCIMClassUMLAdaptedList(queryResultSet));
        cimClassList.forEach(CIMClassUMLAdapted::nullEmptyLists);

        return classMapper.toDTOList(cimClassList);
    }

    @Override
    public ByteArrayOutputStream getSchema(GraphIdentifier graphIdentifier, RDFFormat format) {
        try (var transaction =
                        databasePort.beginTransaction(
                                graphIdentifier.workspaceName(), ReadWrite.READ);
                var out = new ByteArrayOutputStream()) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var copiedGraph = GraphUtils.deepCopy(ctx.getRdfGraph());
            copiedGraph
                    .getPrefixMapping()
                    .setNsPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()));
            GraphUtils.removeUUIDs(copiedGraph);
            DerivedDomainUtils.removeDerivedDomains(copiedGraph);
            CIMModifyingUtils.standardizePackagePrefix(
                    copiedGraph, UserSettingsContext.get().usePackagePrefix());
            var sortedModel = new CimSortedModel(ModelFactory.createModelForGraph(copiedGraph));
            sortedModel.write(out, format.getLang().getName());
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public List<PackageDTO> listInternalPackages(GraphIdentifier graphIdentifier) {
        // build package query
        var internalPackageBaseQuery =
                new CIMBaseQueryBuilder()
                        .setDistinct()
                        .addPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()))
                        .setGraph(graphIdentifier.schemaName())
                        .setType(CIMS.classCategory)
                        .build();

        var internalPackageQuery =
                new CIMQueryBuilder(internalPackageBaseQuery)
                        .appendUUIDQuery(REQUIRED)
                        .appendLabelQuery(REQUIRED)
                        .appendPackageQuery(OPTIONAL)
                        .appendCommentQuery(OPTIONAL)
                        .build();

        // execute package query
        var internalPackageQueryResultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort,
                        graphIdentifier,
                        internalPackageQuery,
                        graphIdentifier.schemaName());

        // format results
        var cimPackageList = CIMObjectFactory.createCIMPackageList(internalPackageQueryResultSet);

        // add blank package
        var blankPackage =
                CIMPackage.builder()
                        .uri(null)
                        .label(new RDFSLabel(BLANK_PACKAGE_NAME, BLANK_PACKAGE_LANG))
                        .build();
        cimPackageList.add(blankPackage);

        return packageMapper.toDTOList(cimPackageList);
    }

    @Override
    public List<PackageDTO> listExternalPackages(GraphIdentifier graphIdentifier) {
        // build external package query
        var externalPackageBaseQuery =
                new CIMBaseQueryBuilder()
                        .setDistinct()
                        .addPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()))
                        .setGraph(graphIdentifier.schemaName())
                        .addWhereThisNotExists(RDF.type.getURI(), CIMS.classCategory.getURI())
                        .build()
                        .addWhere(Node.ANY, CIMS.belongsToCategory.asNode(), CIMQueryVars.URI);

        var externalPackageQuery =
                new CIMQueryBuilder(externalPackageBaseQuery).appendUUIDQuery(REQUIRED).build();

        // execute external package query
        var externalPackageQueryResultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort,
                        graphIdentifier,
                        externalPackageQuery,
                        graphIdentifier.schemaName());

        var cimExternalPackageList =
                CIMObjectFactory.createExternalCIMPackageList(externalPackageQueryResultSet);

        return packageMapper.toDTOList(cimExternalPackageList);
    }

    @Override
    public List<ClassUMLAdaptedDTO> listPrimitives(GraphIdentifier graphIdentifier) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .setOrder()
                        .setDistinct()
                        .addPrefixes(databasePort.getPrefixMapping(graphIdentifier.schemaName()))
                        .filterStereotypes(
                                CIMStereotypes.primitiveString, CIMStereotypes.cimDatatypeString)
                        .setGraph(graphIdentifier.schemaName())
                        .setType(RDFS.Class)
                        .build();
        var query =
                new CIMQueryBuilder(baseQuery)
                        .appendLabelQuery(REQUIRED)
                        .appendUUIDQuery(OPTIONAL)
                        .appendPackageQuery(OPTIONAL)
                        .appendCommentQuery(OPTIONAL)
                        .build();

        // execute query
        var queryResultSet =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, query, graphIdentifier.schemaName());

        // format results
        var cimClassList =
                withSuperClasses(
                        graphIdentifier,
                        CIMUMLObjectFactory.createCIMClassUMLAdaptedList(queryResultSet));
        cimClassList.forEach(CIMClassUMLAdapted::nullEmptyLists);

        return classMapper.toDTOList(cimClassList);
    }

    @Override
    public List<CIMSStereotype> listStereotypes(GraphIdentifier graphIdentifier) {
        var baseQuery =
                new CIMBaseQueryBuilder()
                        .setOrder()
                        .setDistinct()
                        .addPrefixes(databasePort.getPrefixMapping(graphIdentifier.workspaceName()))
                        .setGraph(graphIdentifier.schemaName())
                        .buildWithoutUriVar();

        var query = new CIMQueryBuilder(baseQuery).appendStereotypeQuery(REQUIRED).build();

        // execute query
        var queryResult =
                InMemorySparqlExecutor.executeSingleQuery(
                        databasePort, graphIdentifier, query, graphIdentifier.schemaName());

        // format results
        List<CIMSStereotype> resultList = new ArrayList<>();
        while (queryResult.hasNext()) {
            var parser = new CIMQuerySolutionParser(queryResult.next());
            resultList.add(parser.getStereotype(CIMQueryVars.STEREOTYPE));
        }

        for (String s : schemaConfig.getStereotypes()) {
            var stereotype = new CIMSStereotype(s);
            if (!resultList.contains(stereotype)) {
                resultList.add(stereotype);
            }
        }

        return resultList;
    }

    @Override
    public UUID resolveIRI(GraphIdentifier graphIdentifier, String resourceIRI) {
        try (var transaction =
                databasePort.beginTransaction(graphIdentifier.workspaceName(), ReadWrite.READ)) {
            var ctx = transaction.graph(graphIdentifier.schemaName());
            var model = ModelFactory.createModelForGraph(ctx.getRdfGraph());
            var resource = model.getResource(resourceIRI);
            if (resource == null || !model.contains(resource, RDFA.uuid)) {
                throw new DataAccessException("Resource with IRI " + resourceIRI + " not found.");
            }
            var uuidLiteral = model.getProperty(resource, RDFA.uuid).getObject().asLiteral();
            return UUID.fromString(uuidLiteral.getString());
        }
    }
}
