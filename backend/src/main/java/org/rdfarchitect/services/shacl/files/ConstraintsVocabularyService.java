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

package org.rdfarchitect.services.shacl.files;

import lombok.RequiredArgsConstructor;

import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ReadWrite;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.shacl.vocabulary.SHACL;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO;
import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO.TermKind;
import org.rdfarchitect.api.dto.shacl.ConstraintsVocabularyDTO.VocabularyTermDTO;
import org.rdfarchitect.database.DatabasePort;
import org.rdfarchitect.database.GraphIdentifier;
import org.rdfarchitect.database.inmemory.InMemorySparqlExecutor;
import org.rdfarchitect.models.cim.queries.templates.SparqlTemplateLoader;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class ConstraintsVocabularyService implements GetConstraintsVocabularyUseCase {

    private static final String SCHEMA_VOCABULARY_TEMPLATE = "shacl/schema-vocabulary";

    /** The W3C SHACL vocabulary, as jena-shacl ships it. */
    private static final String SHACL_VOCABULARY = "/std/shacl.ttl";

    private static final List<VocabularyTermDTO> SHACL_TERMS = readShaclTerms();

    private final DatabasePort databasePort;

    @Override
    public ConstraintsVocabularyDTO getConstraintsVocabulary(String workspaceName) {
        var query = SparqlTemplateLoader.loadTemplate(SCHEMA_VOCABULARY_TEMPLATE).asQuery();
        var terms = new LinkedHashMap<String, VocabularyTermDTO>();
        SHACL_TERMS.forEach(term -> add(terms, term));
        try (var transaction = databasePort.beginTransaction(workspaceName, ReadWrite.READ)) {
            var schemas = transaction.schemaNames().stream().sorted().toList();
            for (int i = 0; i < schemas.size(); i++) {
                var schema = i;
                InMemorySparqlExecutor.executeSingleQuery(
                                databasePort,
                                new GraphIdentifier(workspaceName, schemas.get(i)),
                                query,
                                null)
                        .forEachRemaining(row -> add(terms, termOf(row, schema)));
            }
            return new ConstraintsVocabularyDTO(schemas, List.copyOf(terms.values()));
        }
    }

    private static void add(Map<String, VocabularyTermDTO> terms, VocabularyTermDTO term) {
        terms.merge(term.iri(), term, ConstraintsVocabularyService::merge);
    }

    private static VocabularyTermDTO merge(VocabularyTermDTO first, VocabularyTermDTO second) {
        return new VocabularyTermDTO(
                first.iri(),
                first.kind(),
                first.label() != null ? first.label() : second.label(),
                first.comment() != null ? first.comment() : second.comment(),
                Stream.concat(first.schemas().stream(), second.schemas().stream())
                        .distinct()
                        .toList());
    }

    private static VocabularyTermDTO termOf(QuerySolution row, int schema) {
        return new VocabularyTermDTO(
                row.getResource("term").getURI(),
                TermKind.valueOf(text(row, "kind")),
                text(row, "label"),
                text(row, "comment"),
                List.of(schema));
    }

    private static String text(QuerySolution row, String variable) {
        return row.contains(variable) ? row.getLiteral(variable).getString() : null;
    }

    private static List<VocabularyTermDTO> readShaclTerms() {
        var model = ModelFactory.createDefaultModel();
        RDFDataMgr.read(model, SHACL.class.getResourceAsStream(SHACL_VOCABULARY), Lang.TURTLE);
        return model.listSubjectsWithProperty(RDFS.isDefinedBy)
                .filterKeep(term -> term.getURI().startsWith(SHACL.getURI()))
                .mapWith(ConstraintsVocabularyService::shaclTermOf)
                .toList();
    }

    private static VocabularyTermDTO shaclTermOf(Resource term) {
        return new VocabularyTermDTO(
                term.getURI(),
                shaclKindOf(term),
                text(term, RDFS.label),
                text(term, RDFS.comment),
                List.of());
    }

    private static TermKind shaclKindOf(Resource term) {
        if (term.hasProperty(RDF.type, RDFS.Class)) {
            return TermKind.CLASS;
        }
        return term.hasProperty(RDF.type, RDF.Property) ? TermKind.PROPERTY : TermKind.INDIVIDUAL;
    }

    private static String text(Resource term, Property property) {
        var statement = term.getProperty(property);
        return statement == null ? null : statement.getString();
    }
}
