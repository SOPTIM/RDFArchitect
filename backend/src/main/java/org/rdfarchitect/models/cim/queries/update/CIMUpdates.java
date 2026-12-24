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

package org.rdfarchitect.models.cim.queries.update;

import lombok.experimental.UtilityClass;

import org.apache.jena.arq.querybuilder.ExprFactory;
import org.apache.jena.arq.querybuilder.SelectBuilder;
import org.apache.jena.arq.querybuilder.UpdateBuilder;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.update.Update;
import org.apache.jena.update.UpdateExecutionFactory;
import org.apache.jena.update.UpdateRequest;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.context.UserSettingsContext;
import org.rdfarchitect.database.inmemory.SessionDataStore;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.CIMObjectFetcher;
import org.rdfarchitect.models.cim.data.dto.CIMAssociation;
import org.rdfarchitect.models.cim.data.dto.CIMAssociationPair;
import org.rdfarchitect.models.cim.data.dto.CIMAttribute;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.CIMEnumEntry;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.AttributeValueNode;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSMultiplicity;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSDomain;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.RDFType;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSDataType;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.RDFSRange;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.CIMQueryVars;
import org.rdfarchitect.models.cim.queries.select.CIMQueries;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.relations.model.properties.CIMPropertyUtils;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.models.cim.umladapted.data.CIMClassUMLAdapted;
import org.rdfarchitect.rdf.RDFUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@UtilityClass
public class CIMUpdates {

    private static final String ANY_1 = "?any1";
    private static final String ANY_2 = "?any2";
    private static final String ANY_3 = "?any3";
    private static final String ANY_4 = "?any4";

    /**
     * The predicates a save writes again. All other statements of a class or property stay as they
     * are, also those the editor does not show.
     */
    private static final List<Property> EDITED_CLASS_PREDICATES =
            List.of(
                    RDFS.label,
                    RDFS.comment,
                    RDFS.subClassOf,
                    CIMS.belongsToCategory,
                    CIMS.stereotype);

    private static final List<Property> EDITED_ATTRIBUTE_PREDICATES =
            List.of(
                    RDFS.label,
                    RDFS.comment,
                    RDFS.range,
                    CIMS.datatype,
                    CIMS.multiplicity,
                    CIMS.stereotype,
                    CIMS.isFixed,
                    CIMS.isDefault);

    private static final List<Property> EDITED_ASSOCIATION_PREDICATES =
            List.of(RDFS.label, RDFS.comment, CIMS.multiplicity, CIMS.associationUsed);

    /** The predicates that name the class a property belongs to. */
    private static final List<Property> DOMAIN_PREDICATES =
            Stream.concat(
                            Stream.of(RDFS.domain, RDFA.derivedDomain),
                            SchemaOrg.domainIncludes.stream())
                    .toList();

    /**
     * replaces a class in a {@link Graph} with a new {@link CIMClassUMLAdapted}
     *
     * @param graph The graph to replace the class in.
     * @param prefixMapping The {@link PrefixMapping} of the graph.
     * @param newClass The new {@link CIMClassUMLAdapted} to replace.
     * @param newValuesAsBlankNode whether to persist new attribute fixed/default values as
     *     blank-node wrappers (existing attributes always keep their existing shape).
     * @return the uuid that a referenced only resource lost because the class took over its uri, or
     *     {@code null} if the uri was free. Diagram layout data may still be keyed on it, so the
     *     caller has to clean that up.
     */
    public UUID replaceClass(
            Graph graph,
            PrefixMapping prefixMapping,
            CIMClassUMLAdapted newClass,
            boolean newValuesAsBlankNode) {
        keepClassUri(graph, newClass);
        assertNoPackageWithSameIri(graph, newClass.getUri());
        var oldUri = CIMResourceUtils.findResourceForUuid(graph, newClass.getUuid()).getURI();
        var releasedUuid =
                releaseUriFromExternalResource(graph, newClass.getUri(), newClass.getUuid());
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        // replace attributes in database
        var updateAttributes =
                replaceAttributes(
                        graph,
                        prefixMapping,
                        null,
                        newClass.getUuid(),
                        newClass.getAttributes(),
                        newValuesAsBlankNode);
        UpdateExecutionFactory.create(updateAttributes, dataset).execute();
        // replace associations in database
        var updateAssociations =
                replaceAssociations(
                        graph,
                        prefixMapping,
                        null,
                        newClass.getUuid(),
                        newClass.getAssociationPairs());
        UpdateExecutionFactory.create(updateAssociations, dataset).execute();
        // replace enum entries in database
        var updateEnumEntries =
                replaceEnumEntries(
                        prefixMapping, null, newClass.getUuid(), newClass.getEnumEntries());
        UpdateExecutionFactory.create(updateEnumEntries.build(), dataset).execute();
        // update other references to this class
        updateReferences(graph, prefixMapping, newClass.getUuid(), newClass.getUri());
        // replace classObject in database
        var updateClassBase =
                new UpdateRequest().add(replaceClassBase(prefixMapping, null, newClass).build());
        addRename(updateClassBase, null, oldUri, newClass.getUri());
        UpdateExecutionFactory.create(updateClassBase, dataset).execute();
        return releasedUuid;
    }

    /**
     * Keeps the IRI of a class if the user changes neither its label nor its namespace. The editor
     * builds it from both, but the label can differ from the end of the IRI.
     */
    private void keepClassUri(Graph graph, CIMClassUMLAdapted newClass) {
        var stored = CIMResourceUtils.findResourceForUuid(graph, newClass.getUuid());
        var uri = new URI(stored.getURI());
        var label = newClass.getLabel();
        var isRenamed =
                !uri.getPrefix().equals(newClass.getUri().getPrefix())
                        || !label.getValue().equals(CIMResourceUtils.findLabelForResource(stored));
        if (isRenamed || uri.equals(newClass.getUri())) {
            return;
        }
        newClass.setUri(uri);
        var domain = new RDFSDomain(uri, label);
        newClass.getAttributes().forEach(attribute -> attribute.setDomain(domain));
        newClass.getEnumEntries().forEach(entry -> entry.setType(new RDFType(uri, label)));
        for (var pair : newClass.getAssociationPairs()) {
            pair.getFrom().setDomain(domain);
            pair.getTo().setRange(new RDFSRange(uri, label));
        }
    }

    public UUID insertClass(Graph graph, PrefixMapping prefixMapping, CIMClass newClass) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        assertNoPackageWithSameIri(graph, newClass.getUri());
        newClass.setUuid(createUUID(graph, newClass));
        var insertClass = insertClass(prefixMapping, null, newClass);
        UpdateExecutionFactory.create(insertClass.build(), dataset).execute();
        return newClass.getUuid();
    }

    private UpdateBuilder insertClass(
            PrefixMapping prefixMapping, String schemaName, CIMClass newClass) {
        var newClassURI = newClass.getUri().toNode();
        var classBaseUpdate =
                new CIMBaseUpdateBuilder().addPrefixes(prefixMapping).setGraph(schemaName).build();
        classBaseUpdate
                .addInsert(newClassURI, RDF.type, RDFS.Class)
                .addInsert(newClassURI, RDFS.label, newClass.getLabel().asLangLiteral());
        if (newClass.getUuid() != null) {
            classBaseUpdate.addInsert(newClassURI, RDFA.uuid, newClass.getUuid().toString());
        }
        for (var superClass : newClass.getSuperClasses()) {
            classBaseUpdate.addInsert(newClassURI, RDFS.subClassOf, superClass.getUri().toNode());
        }
        if (newClass.getComment() != null) {
            classBaseUpdate.addInsert(
                    newClassURI,
                    RDFS.comment,
                    asLiteralWithOptionalNormalization(newClass.getComment()));
        }
        if (newClass.getBelongsToCategory() != null) {
            classBaseUpdate.addInsert(
                    newClassURI,
                    CIMS.belongsToCategory,
                    newClass.getBelongsToCategory().getUri().toNode());
        }
        for (CIMSStereotype stereotype : newClass.getStereotypes()) {
            classBaseUpdate.addInsert(
                    newClassURI,
                    CIMS.stereotype,
                    RDFUtils.wrapURLorLiteral(stereotype.getStereotype()));
        }
        return classBaseUpdate;
    }

    private UUID createUUID(Graph graph, CIMClass newClass) {
        var uuid = UUID.randomUUID();
        var model = ModelFactory.createModelForGraph(graph);
        var existingResource = model.getResource(newClass.getUri().toString());
        if (existingResource != null && existingResource.hasProperty(RDFA.uuid)) {
            var existingUUIDLiteral = existingResource.getProperty(RDFA.uuid).getObject();
            if (existingUUIDLiteral != null) {
                uuid = UUID.fromString(existingUUIDLiteral.asLiteral().getString());
            }
        }
        return uuid;
    }

    public UUID insertUMLAdaptedClass(
            Graph graph,
            PrefixMapping prefixMapping,
            CIMClassUMLAdapted newClass,
            boolean newValuesAsBlankNode) {

        assertNoPackageWithSameIri(graph, newClass.getUri());

        newClass.setUuid(createUUID(graph, newClass));

        var request = new UpdateRequest();

        request.add(insertClass(prefixMapping, null, newClass).build());

        if (newClass.getAttributes() != null) {
            for (CIMAttribute attribute : newClass.getAttributes()) {
                AttributeFixedDefaultResolver.resolve(graph, attribute, newValuesAsBlankNode);
                request.add(
                        insertAttribute(graph, prefixMapping, null, attribute, newValuesAsBlankNode)
                                .build());
            }
        }

        if (newClass.getEnumEntries() != null && !newClass.getEnumEntries().isEmpty()) {
            var enumUpdate =
                    new CIMBaseUpdateBuilder().addPrefixes(prefixMapping).setGraph(null).build();
            for (CIMEnumEntry enumEntry : newClass.getEnumEntries()) {
                appendInsertEnumEntry(enumUpdate, enumEntry);
            }
            request.add(enumUpdate.build());
        }

        if (newClass.getAssociationPairs() != null && !newClass.getAssociationPairs().isEmpty()) {
            var assocUpdate =
                    new CIMBaseUpdateBuilder()
                            .addPrefixes(prefixMapping)
                            .setGraph(null)
                            .build()
                            .addOptional("?sub", "?pre", "?obj");
            for (CIMAssociationPair pair : newClass.getAssociationPairs()) {
                appendInsertAssociationPair(assocUpdate, pair);
            }
            request.add(assocUpdate.build());
        }

        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        UpdateExecutionFactory.create(request, dataset).execute();

        return newClass.getUuid();
    }

    public void deleteClass(Graph graph, PrefixMapping prefixMapping, UUID classUUID) {
        DerivedDomainUtils.moveToOtherIncludedClass(
                CIMResourceUtils.findResourceForUuid(graph, classUUID));
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        UpdateExecutionFactory.create(deleteAttributes(prefixMapping, null, classUUID), dataset)
                .execute();
        var deleteEnumEntries = deleteEnumEntries(prefixMapping, null, classUUID);
        UpdateExecutionFactory.create(deleteEnumEntries.build(), dataset).execute();
        var classBaseDelete = deleteBase(prefixMapping, null, classUUID);
        UpdateExecutionFactory.create(classBaseDelete.build(), dataset).execute();

        deleteUuidIfNotReferencedAnyWhereElse(graph, classUUID);
    }

    /**
     * Deletes a single attribute and any blank-node fixed/default value wrappers attached to it.
     * The wrapper sub-triples ({@code _:b rdfs:Literal "..."}) are not reachable via {@code
     * attribute SPO}, so they are removed by separate operations bundled into the same {@link
     * UpdateRequest}.
     */
    public UpdateRequest deleteAttribute(
            PrefixMapping prefixMapping, String schemaName, UUID attributeUUID) {
        var request = deleteAttributeValueNodes(schemaName, attributeUUID);
        request.add(
                new CIMBaseUpdateBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .build()
                        .addWhere(CIMQueryVars.URI, RDFA.uuid, attributeUUID.toString())
                        .addDelete(CIMQueryVars.URI, "?pre", "?obj")
                        .addWhere(CIMQueryVars.URI, "?pre", "?obj")
                        .build());
        return request;
    }

    /**
     * Builds the SPARQL update that inserts {@code attribute}. {@link
     * AttributeFixedDefaultResolver} is consulted on the open graph transaction to fix the
     * fixed/default value shape and XSD datatype before the INSERT triples are assembled.
     *
     * @param graph The graph the update will be executed against (used for the existing-shape
     *     lookup; the caller must already hold an open transaction).
     * @param newValuesAsBlankNode default {@code blankNode} flag for fresh values; existing values
     *     always keep their existing shape.
     */
    public UpdateBuilder insertAttribute(
            Graph graph,
            PrefixMapping prefixMapping,
            String schemaName,
            CIMAttribute attribute,
            boolean newValuesAsBlankNode) {
        AttributeFixedDefaultResolver.resolve(graph, attribute, newValuesAsBlankNode);
        var baseUpdate =
                new CIMBaseUpdateBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .build()
                        // Force the WHERE clause to match exactly once. Without this, the INSERT
                        // would fire for every triple in the graph and duplicate any blank-node
                        // value wrappers (which produce a fresh blank-node id per match).
                        .addBind("1", "?__insertAttribute");
        return appendInsertAttribute(baseUpdate, attribute);
    }

    /**
     * Replaces a single attribute: delete (including any blank-node value wrappers) followed by
     * insert. See {@link #deleteAttribute} for why the blank-node cleanup is part of the delete.
     * The fixed/default value shape and XSD datatype are resolved against {@code graph} via {@link
     * AttributeFixedDefaultResolver} (caller must hold an open transaction). Of an attribute that
     * is already in the graph, only the statements the editor edits are replaced.
     */
    public UpdateRequest replaceAttribute(
            Graph graph,
            PrefixMapping prefixMapping,
            String schemaName,
            CIMAttribute attribute,
            boolean newValuesAsBlankNode) {
        var stored = findStoredProperty(graph, attribute.getUuid());
        if (stored == null) {
            return new UpdateRequest()
                    .add(
                            insertAttribute(
                                            graph,
                                            prefixMapping,
                                            schemaName,
                                            attribute,
                                            newValuesAsBlankNode)
                                    .build());
        }
        var uri =
                storedOrNewUri(
                        stored,
                        attribute.getUri().getPrefix(),
                        attribute.getDomain(),
                        attribute.getLabel());
        var edited =
                attribute.toBuilder()
                        .uri(uri)
                        .domain(null)
                        .multiplicity(storedOrNewMultiplicity(stored, attribute.getMultiplicity()))
                        .build();

        var request = deleteAttributeValueNodes(schemaName, attribute.getUuid());
        request.add(deleteStatements(schemaName, attribute.getUuid(), EDITED_ATTRIBUTE_PREDICATES));
        request.add(
                insertAttribute(graph, prefixMapping, schemaName, edited, newValuesAsBlankNode)
                        .build());
        addReplaceObject(
                request,
                schemaName,
                stored,
                DOMAIN_PREDICATES,
                stored.getPropertyResourceValue(RDFS.domain),
                attribute.getDomain().getUri());
        addRename(request, schemaName, stored.getURI(), uri);
        return request;
    }

    private Resource findStoredProperty(Graph graph, UUID uuid) {
        return ModelFactory.createModelForGraph(graph)
                .listSubjectsWithProperty(RDFA.uuid, uuid.toString())
                .filterDrop(CIMPropertyUtils::isNotProperty)
                .nextOptional()
                .orElse(null);
    }

    /**
     * Returns the IRI a stored property is written under. The editor builds IRIs as {@code
     * Class.label}. The stored IRI stays if label, namespace and class stay the same. An IRI
     * without a class part, such as {@code dcterms:title}, does not depend on the class.
     */
    private URI storedOrNewUri(
            Resource stored, String prefix, RDFSDomain newDomain, RDFSLabel newLabel) {
        var uri = new URI(stored.getURI());
        var domain = stored.getPropertyResourceValue(RDFS.domain);
        var hasNewClassPart =
                domain != null
                        && !domain.getURI().equals(newDomain.getUri().toString())
                        && uri.getSuffix().startsWith(new URI(domain.getURI()).getSuffix() + ".");
        var isSameName =
                uri.getPrefix().equals(prefix)
                        && stored.hasProperty(RDFS.label)
                        && stored.getProperty(RDFS.label)
                                .getString()
                                .strip()
                                .equals(newLabel.getValue().strip());
        return isSameName && !hasNewClassPart
                ? uri
                : new URI(prefix + newDomain.getUri().getSuffix() + "." + newLabel.getValue());
    }

    /**
     * Keeps the stored notation of a multiplicity, such as M:1..1, if the new one means the same.
     */
    private CIMSMultiplicity storedOrNewMultiplicity(Resource stored, CIMSMultiplicity newValue) {
        var storedUri = stored.getPropertyResourceValue(CIMS.multiplicity);
        if (storedUri == null) {
            return newValue;
        }
        var storedValue = new CIMSMultiplicity(storedUri.getURI());
        var oldBounds = CIMPropertyUtils.resolveMultiplicity(storedValue.getUri().getSuffix());
        var newBounds = CIMPropertyUtils.resolveMultiplicity(newValue.getUri().getSuffix());
        var isSame =
                Objects.equals(oldBounds.upperBound(), newBounds.upperBound())
                        && Objects.requireNonNullElse(oldBounds.lowerBound(), 0)
                                .equals(Objects.requireNonNullElse(newBounds.lowerBound(), 0));
        return isSame ? storedValue : newValue;
    }

    private Update deleteStatements(String schemaName, UUID uuid, List<Property> predicates) {
        return new CIMBaseUpdateBuilder()
                .setGraph(schemaName)
                .build()
                .addDelete(CIMQueryVars.URI, ANY_1, ANY_2)
                .addWhere(CIMQueryVars.URI, RDFA.uuid, uuid.toString())
                .addWhere(CIMQueryVars.URI, ANY_1, ANY_2)
                .addFilter(new ExprFactory().in(ANY_1, predicates.toArray()))
                .build();
    }

    /** Replaces the object of the given predicates where it is {@code oldObject}. */
    private void addReplaceObject(
            UpdateRequest request,
            String schemaName,
            Resource subject,
            List<Property> predicates,
            Resource oldObject,
            URI newObject) {
        if (oldObject == null || oldObject.getURI().equals(newObject.toString())) {
            return;
        }
        request.add(
                new CIMBaseUpdateBuilder()
                        .setGraph(schemaName)
                        .build()
                        .addDelete(CIMQueryVars.URI, ANY_1, oldObject)
                        .addInsert(CIMQueryVars.URI, ANY_1, newObject.toNode())
                        .addWhere(
                                CIMQueryVars.URI,
                                RDFA.uuid,
                                subject.getProperty(RDFA.uuid).getString())
                        .addWhere(CIMQueryVars.URI, ANY_1, oldObject)
                        .addFilter(new ExprFactory().in(ANY_1, predicates.toArray()))
                        .build());
    }

    /**
     * Moves the statements that a save leaves alone, and references to the resource, to its IRI.
     */
    private void addRename(UpdateRequest request, String schemaName, String oldUri, URI newUri) {
        if (oldUri.equals(newUri.toString())) {
            return;
        }
        var oldNode = NodeFactory.createURI(oldUri);
        request.add(
                new CIMBaseUpdateBuilder()
                        .setGraph(schemaName)
                        .build()
                        .addDelete(oldNode, ANY_1, ANY_2)
                        .addInsert(newUri.toNode(), ANY_1, ANY_2)
                        .addWhere(oldNode, ANY_1, ANY_2)
                        .build());
        request.add(
                new CIMBaseUpdateBuilder()
                        .setGraph(schemaName)
                        .build()
                        .addDelete(ANY_1, ANY_2, oldNode)
                        .addInsert(ANY_1, ANY_2, newUri.toNode())
                        .addWhere(ANY_1, ANY_2, oldNode)
                        .build());
    }

    private UpdateBuilder appendInsertAttribute(UpdateBuilder baseUpdate, CIMAttribute attribute) {
        var newURI = attribute.getUri().toNode();

        var label = attribute.getLabel().asLangLiteral();
        baseUpdate.addInsert(newURI, RDFA.uuid, attribute.getUuid().toString());
        baseUpdate.addInsert(newURI, RDFS.label, label);
        baseUpdate.addInsert(
                newURI, CIMS.multiplicity, attribute.getMultiplicity().getUri().toNode());
        baseUpdate.addInsert(newURI, RDF.type, RDF.Property);
        if (attribute.getDomain() != null) {
            baseUpdate.addInsert(newURI, RDFS.domain, attribute.getDomain().getUri().toNode());
        }
        baseUpdate.addInsert(newURI, CIMS.stereotype, CIMStereotypes.attribute);
        if (attribute.getStereotypes() != null) {
            for (CIMSStereotype stereotype : attribute.getStereotypes()) {
                baseUpdate.addInsert(
                        newURI,
                        CIMS.stereotype,
                        RDFUtils.wrapURLorLiteral(stereotype.getStereotype()));
            }
        }
        // range/datatype
        if (attribute.getDataType().getType() == CIMSDataType.Type.PRIMITIVE) {
            baseUpdate.addInsert(newURI, CIMS.datatype, attribute.getDataType().getUri().toNode());
        } else {
            baseUpdate.addInsert(newURI, RDFS.range, attribute.getDataType().getUri().toNode());
        }
        // comment
        if (attribute.getComment() != null) {
            baseUpdate.addInsert(
                    newURI,
                    RDFS.comment,
                    asLiteralWithOptionalNormalization(attribute.getComment()));
        }
        // isFixed
        appendValueNode(baseUpdate, newURI, CIMS.isFixed, attribute.getFixedValue());
        // isDefault
        appendValueNode(baseUpdate, newURI, CIMS.isDefault, attribute.getDefaultValue());
        return baseUpdate;
    }

    /**
     * Appends an attribute fixed/default value to {@code baseUpdate}, either as a direct literal
     * triple or as a blank-node wrapper ({@code subject -> predicate -> _:blank ; _:blank ->
     * rdfs:Literal -> literal}) depending on {@link AttributeValueNode#isBlankNode()}.
     */
    private void appendValueNode(
            UpdateBuilder baseUpdate, Node subject, Property predicate, AttributeValueNode value) {
        if (value == null || value.getValue() == null) {
            return;
        }
        if (!value.isBlankNode()) {
            baseUpdate.addInsert(subject, predicate, value.asLiteral());
            return;
        }
        var blankNode = NodeFactory.createBlankNode();
        baseUpdate.addInsert(subject, predicate, blankNode);
        baseUpdate.addInsert(
                blankNode,
                ResourceFactory.createProperty(RDFS.Literal.getURI()),
                value.asLiteral());
    }

    /**
     * Deletes every attribute of the given class together with any blank-node fixed/default value
     * wrappers attached to those attributes. The wrapper sub-triples are not reachable via {@code
     * attribute SPO}, so they are removed by separate operations bundled into the same {@link
     * UpdateRequest}.
     */
    private UpdateRequest deleteAttributes(
            PrefixMapping prefixMapping, String schemaName, UUID classUUID) {
        var request = deleteAttributeValueNodesForClass(schemaName, classUUID);
        request.add(
                new CIMBaseUpdateBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .build()
                        .addDelete(CIMQueryVars.URI, ANY_1, ANY_2)
                        .addWhere(CIMQueryVars.DOMAIN_URI, RDFA.uuid, classUUID.toString())
                        .addWhere(CIMQueryVars.URI, RDFS.domain, CIMQueryVars.DOMAIN_URI)
                        .addWhere(CIMQueryVars.URI, CIMS.stereotype, CIMStereotypes.attribute)
                        .addWhere(CIMQueryVars.URI, ANY_1, ANY_2)
                        .build());
        return request;
    }

    /**
     * Replaces all attributes of the given class, see {@link #replaceAttribute}. Attributes the
     * class editor shows and that are not in the list are deleted; attributes it cannot show stay.
     */
    public UpdateRequest replaceAttributes(
            Graph graph,
            PrefixMapping prefixMapping,
            String schemaName,
            UUID classUUID,
            List<CIMAttribute> attributes,
            boolean newValuesAsBlankNode) {
        var request = new UpdateRequest();
        var writtenUuids =
                attributes.stream().map(CIMAttribute::getUuid).collect(Collectors.toSet());
        var shownQuery =
                CIMQueries.getAttributesQuery(prefixMapping, classUUID.toString(), schemaName);
        new CIMObjectFetcher(graph, schemaName, prefixMapping)
                .fetchCIMAttributeList(shownQuery.build()).stream()
                        .map(CIMAttribute::getUuid)
                        .filter(uuid -> !writtenUuids.contains(uuid))
                        .map(uuid -> deleteAttribute(prefixMapping, schemaName, uuid))
                        .forEach(delete -> delete.getOperations().forEach(request::add));
        for (CIMAttribute attribute : attributes) {
            replaceAttribute(graph, prefixMapping, schemaName, attribute, newValuesAsBlankNode)
                    .getOperations()
                    .forEach(request::add);
        }
        return request;
    }

    private static final String VAR_ATTRIBUTE = "?__attribute";
    private static final String VAR_CLASS = "?__class";
    private static final String VAR_BLANK = "?__blank";
    private static final String VAR_BLANK_P = "?__blankP";
    private static final String VAR_BLANK_O = "?__blankO";

    private static final List<Property> VALUE_NODE_PREDICATES =
            List.of(CIMS.isFixed, CIMS.isDefault);

    /**
     * Builds SPARQL updates that remove any blank-node fixed/default value wrappers attached to the
     * attribute identified by {@code attributeUUID}. Uses {@link UpdateBuilder} so {@code
     * attributeUUID} flows through Jena's node coercion rather than being interpolated into a
     * SPARQL string. One operation is emitted per value predicate (UpdateBuilder has no VALUES
     * clause primitive), and they are bundled into a single {@link UpdateRequest}.
     */
    private UpdateRequest deleteAttributeValueNodes(String schemaName, UUID attributeUUID) {
        var request = new UpdateRequest();
        if (attributeUUID == null) {
            return request;
        }
        for (var predicate : VALUE_NODE_PREDICATES) {
            request.add(
                    new CIMBaseUpdateBuilder()
                            .setGraph(schemaName)
                            .build()
                            .addDelete(VAR_BLANK, VAR_BLANK_P, VAR_BLANK_O)
                            .addWhere(VAR_ATTRIBUTE, RDFA.uuid, attributeUUID.toString())
                            .addWhere(VAR_ATTRIBUTE, predicate, VAR_BLANK)
                            .addWhere(VAR_BLANK, VAR_BLANK_P, VAR_BLANK_O)
                            .addFilter(new ExprFactory().isBlank(VAR_BLANK))
                            .build());
        }
        return request;
    }

    /**
     * Same as {@link #deleteAttributeValueNodes(String, UUID)} but for every attribute belonging to
     * the given class. {@code classUUID} is passed through Jena's node coercion rather than
     * interpolated.
     */
    private UpdateRequest deleteAttributeValueNodesForClass(String schemaName, UUID classUUID) {
        var request = new UpdateRequest();
        if (classUUID == null) {
            return request;
        }
        for (var predicate : VALUE_NODE_PREDICATES) {
            request.add(
                    new CIMBaseUpdateBuilder()
                            .setGraph(schemaName)
                            .build()
                            .addDelete(VAR_BLANK, VAR_BLANK_P, VAR_BLANK_O)
                            .addWhere(VAR_CLASS, RDFA.uuid, classUUID.toString())
                            .addWhere(VAR_ATTRIBUTE, RDFS.domain, VAR_CLASS)
                            .addWhere(VAR_ATTRIBUTE, CIMS.stereotype, CIMStereotypes.attribute)
                            .addWhere(VAR_ATTRIBUTE, predicate, VAR_BLANK)
                            .addWhere(VAR_BLANK, VAR_BLANK_P, VAR_BLANK_O)
                            .addFilter(new ExprFactory().isBlank(VAR_BLANK))
                            .build());
        }
        return request;
    }

    /** Deletes an association, and its inverse if that names the association as its inverse. */
    public UpdateBuilder deleteAssociation(
            PrefixMapping prefixMapping, String schemaName, UUID fromAssociationUUID) {
        // init baseUpdate
        var baseUpdate =
                new CIMBaseUpdateBuilder().addPrefixes(prefixMapping).setGraph(schemaName).build();

        return baseUpdate
                .addDelete(CIMQueryVars.URI, ANY_1, ANY_2)
                .addDelete(CIMQueryVars.Inverse.URI, ANY_3, ANY_4)
                .addWhere(CIMQueryVars.URI, RDFA.uuid, fromAssociationUUID.toString())
                .addWhere(CIMQueryVars.URI, ANY_1, ANY_2)
                .addOptional(
                        new SelectBuilder()
                                .addWhere(
                                        CIMQueryVars.URI,
                                        CIMS.inverseRoleName,
                                        CIMQueryVars.Inverse.URI)
                                .addWhere(
                                        CIMQueryVars.Inverse.URI,
                                        CIMS.inverseRoleName,
                                        CIMQueryVars.URI)
                                .addWhere(CIMQueryVars.Inverse.URI, ANY_3, ANY_4));
    }

    public UpdateBuilder insertAssociation(
            PrefixMapping prefixMapping, String schemaName, CIMAssociationPair associationPair) {
        var baseUpdate =
                new CIMBaseUpdateBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(schemaName)
                        .build()
                        .addOptional("?sub", "?pre", "?obj");

        return appendInsertAssociationPair(baseUpdate, associationPair);
    }

    /**
     * Builds the SPARQL update that replaces an association. Of ends that are already in the graph,
     * only the statements the editor edits are replaced. Their class, target and inverse stay as
     * they are unless the user changes them, because the inverse end can belong to another class
     * than the target or name another inverse.
     *
     * @param graph The graph the update will be executed against; the caller must already hold an
     *     open transaction.
     */
    public UpdateRequest replaceAssociation(
            Graph graph,
            PrefixMapping prefixMapping,
            String schemaName,
            CIMAssociationPair associationPair) {
        var request = new UpdateRequest();
        addReplaceAssociations(request, graph, prefixMapping, schemaName, List.of(associationPair));
        return request;
    }

    private void addReplaceAssociations(
            UpdateRequest request,
            Graph graph,
            PrefixMapping prefixMapping,
            String schemaName,
            List<CIMAssociationPair> pairs) {
        // An end that is also the inverse of another one is written once, as the user edited it.
        var ends = new LinkedHashMap<UUID, CIMAssociation>();
        pairs.forEach(pair -> ends.putIfAbsent(pair.getFrom().getUuid(), pair.getFrom()));
        pairs.forEach(pair -> ends.putIfAbsent(pair.getTo().getUuid(), inverseOf(graph, pair)));

        for (var pair : pairs) {
            addMoveOfAssociation(request, graph, schemaName, pair);
        }
        var renames = new UpdateRequest();
        for (var end : ends.values()) {
            var stored = findStoredProperty(graph, end.getUuid());
            var edited = end;
            if (stored != null) {
                edited = withoutClasses(stored, end);
                request.add(
                        deleteStatements(schemaName, end.getUuid(), EDITED_ASSOCIATION_PREDICATES));
                addRename(renames, schemaName, stored.getURI(), edited.getUri());
            }
            var insert =
                    new CIMBaseUpdateBuilder()
                            .addPrefixes(prefixMapping)
                            .setGraph(schemaName)
                            .build()
                            .addBind("1", "?__insertAssociation");
            appendInsertAssociation(insert, edited);
            request.add(insert.build());
        }
        renames.getOperations().forEach(request::add);
    }

    /** Returns the inverse end of an association with its own class if that is not the target. */
    private CIMAssociation inverseOf(Graph graph, CIMAssociationPair pair) {
        var from = findStoredProperty(graph, pair.getFrom().getUuid());
        var to = findStoredProperty(graph, pair.getTo().getUuid());
        var ownClass = to == null ? null : to.getPropertyResourceValue(RDFS.domain);
        if (from == null || ownClass == null || from.hasProperty(RDFS.range, ownClass)) {
            return pair.getTo();
        }
        return pair.getTo().toBuilder()
                .domain(new RDFSDomain(new URI(ownClass.getURI()), null))
                .build();
    }

    /** Returns what a save writes for a stored end: not its class, target and inverse. */
    private CIMAssociation withoutClasses(Resource stored, CIMAssociation end) {
        return end.toBuilder()
                .uri(
                        storedOrNewUri(
                                stored, end.getUri().getPrefix(), end.getDomain(), end.getLabel()))
                .multiplicity(storedOrNewMultiplicity(stored, end.getMultiplicity()))
                .domain(null)
                .range(null)
                .inverseRoleName(null)
                .build();
    }

    /**
     * Changes class and target of a stored association if the user changes them. The inverse end
     * follows where it refers to the old ones.
     */
    private void addMoveOfAssociation(
            UpdateRequest request, Graph graph, String schemaName, CIMAssociationPair pair) {
        var from = findStoredProperty(graph, pair.getFrom().getUuid());
        var to = findStoredProperty(graph, pair.getTo().getUuid());
        if (from == null || to == null) {
            return;
        }
        var range = List.<Property>of(RDFS.range);
        var oldClass = from.getPropertyResourceValue(RDFS.domain);
        var newClass = pair.getFrom().getDomain().getUri();
        addReplaceObject(request, schemaName, from, DOMAIN_PREDICATES, oldClass, newClass);
        addReplaceObject(request, schemaName, to, range, oldClass, newClass);
        var oldTarget = from.getPropertyResourceValue(RDFS.range);
        var newTarget = pair.getFrom().getRange().getUri();
        addReplaceObject(request, schemaName, from, range, oldTarget, newTarget);
        addReplaceObject(request, schemaName, to, DOMAIN_PREDICATES, oldTarget, newTarget);
    }

    private UpdateBuilder appendInsertAssociationPair(
            UpdateBuilder baseUpdate, CIMAssociationPair associationPair) {
        var from = associationPair.getFrom();
        var to = associationPair.getTo();
        appendInsertAssociation(baseUpdate, from);
        appendInsertAssociation(baseUpdate, to);
        return baseUpdate;
    }

    private void appendInsertAssociation(UpdateBuilder baseUpdate, CIMAssociation association) {
        baseUpdate
                .addInsert(association.getUri().toNode(), RDF.type, RDF.Property)
                .addInsert(
                        association.getUri().toNode(), RDFA.uuid, association.getUuid().toString())
                .addInsert(
                        association.getUri().toNode(),
                        RDFS.label,
                        association.getLabel().asLangLiteral())
                .addInsert(
                        association.getUri().toNode(),
                        CIMS.associationUsed,
                        "\"" + association.getAssociationUsed().toString() + "\"")
                .addInsert(
                        association.getUri().toNode(),
                        CIMS.multiplicity,
                        association.getMultiplicity().getUri().toNode());
        if (association.getDomain() != null) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    RDFS.domain,
                    association.getDomain().getUri().toNode());
        }
        if (association.getRange() != null) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    RDFS.range,
                    association.getRange().getUri().toNode());
        }
        if (association.getInverseRoleName() != null) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    CIMS.inverseRoleName,
                    association.getInverseRoleName().getUri().toNode());
        }
        if (association.getComment() != null) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    RDFS.comment,
                    asLiteralWithOptionalNormalization(association.getComment()));
        }
        for (CIMSStereotype stereotype : association.getStereotypes()) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    CIMS.stereotype,
                    RDFUtils.wrapURLorLiteral(stereotype.getStereotype()));
        }
    }

    /**
     * Builds the SPARQL update that replaces all associations of a class, see {@link
     * #replaceAssociation}. Associations the class editor shows and that are not in the list are
     * deleted; associations it cannot show stay.
     *
     * @param graph The graph the update will be executed against; the caller must already hold an
     *     open transaction.
     */
    public UpdateRequest replaceAssociations(
            Graph graph,
            PrefixMapping prefixMapping,
            String schemaName,
            UUID classUUID,
            List<CIMAssociationPair> associationPairs) {
        var request = new UpdateRequest();
        var writtenUuids =
                associationPairs.stream()
                        .flatMap(pair -> Stream.of(pair.getFrom(), pair.getTo()))
                        .map(CIMAssociation::getUuid)
                        .collect(Collectors.toSet());
        var shownQuery =
                CIMQueries.getAssociationPairsQuery(
                        prefixMapping, classUUID.toString(), schemaName);
        new CIMObjectFetcher(graph, schemaName, prefixMapping)
                .fetchCIMAssociationPairsList(shownQuery.build()).stream()
                        .map(pair -> pair.getFrom().getUuid())
                        .filter(uuid -> !writtenUuids.contains(uuid))
                        .map(uuid -> deleteAssociation(prefixMapping, schemaName, uuid).build())
                        .forEach(request::add);
        addReplaceAssociations(request, graph, prefixMapping, schemaName, associationPairs);
        return request;
    }

    public UpdateBuilder deleteAttributesOfType(
            PrefixMapping prefixMapping, String schemaName, String classUUID) {
        return new CIMBaseUpdateBuilder()
                .addPrefixes(prefixMapping)
                .setGraph(schemaName)
                .build()
                .addWhere(CIMQueryVars.RANGE_URI, RDFA.uuid, classUUID)
                .addDelete(CIMQueryVars.URI, ANY_1, ANY_2)
                .addWhere(CIMQueryVars.URI, RDFS.range, CIMQueryVars.RANGE_URI)
                .addWhere(CIMQueryVars.URI, ANY_1, ANY_2);
    }

    public UpdateBuilder replaceClassBase(
            PrefixMapping prefixMapping, String schemaName, CIMClass newClass) {
        return insertClass(prefixMapping, schemaName, newClass)
                .addDelete(CIMQueryVars.URI, "?pre", "?obj")
                .addWhere(CIMQueryVars.URI, RDFA.uuid, newClass.getUuid().toString())
                .addWhere(CIMQueryVars.URI, "?pre", "?obj")
                .addFilter(new ExprFactory().in("?pre", EDITED_CLASS_PREDICATES.toArray()));
    }

    public UpdateBuilder deleteBase(
            PrefixMapping prefixMapping, String schemaName, UUID classUUID) {
        var classBaseUpdate =
                new CIMBaseUpdateBuilder().addPrefixes(prefixMapping).setGraph(schemaName).build();
        classBaseUpdate
                .addDelete(CIMQueryVars.URI, "?pre", "?obj")
                .addWhere(CIMQueryVars.URI, RDFA.uuid, classUUID.toString())
                .addOptional(CIMQueryVars.URI, "?pre", "?obj")
                .addFilter(new ExprFactory().ne("?pre", RDFA.uuid));

        return classBaseUpdate;
    }

    private UpdateBuilder insertEnumEntry(
            PrefixMapping prefixMapping, String schemaName, CIMEnumEntry newEnumEntry) {
        var classBaseUpdate =
                new CIMBaseUpdateBuilder().addPrefixes(prefixMapping).setGraph(schemaName).build();
        appendInsertEnumEntry(classBaseUpdate, newEnumEntry);
        return classBaseUpdate;
    }

    private void appendInsertEnumEntry(UpdateBuilder baseUpdate, CIMEnumEntry newEnumEntry) {
        var newEnumEntryURI = NodeFactory.createURI(newEnumEntry.getUri().toString());
        baseUpdate
                .addInsert(newEnumEntryURI, RDF.type, newEnumEntry.getType().getUri().toNode())
                .addInsert(newEnumEntryURI, RDFS.label, newEnumEntry.getLabel().asLangLiteral());
        if (newEnumEntry.getUuid() != null) {
            baseUpdate.addInsert(newEnumEntryURI, RDFA.uuid, newEnumEntry.getUuid().toString());
        }
        if (newEnumEntry.getComment() != null) {
            baseUpdate.addInsert(
                    newEnumEntryURI,
                    RDFS.comment,
                    asLiteralWithOptionalNormalization(newEnumEntry.getComment()));
        }
        if (newEnumEntry.getStereotype() != null) {
            baseUpdate.addInsert(newEnumEntryURI, CIMS.stereotype, CIMStereotypes.enumLiteral);
        }
    }

    public void insertEnumEntry(
            Graph graph, PrefixMapping prefixMapping, CIMEnumEntry newEnumEntry) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        var insertEnumEntry = insertEnumEntry(prefixMapping, null, newEnumEntry);
        UpdateExecutionFactory.create(insertEnumEntry.build(), dataset).execute();
    }

    public void deleteEnumEntry(Graph graph, PrefixMapping prefixMapping, UUID enumEntryUUID) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);

        var deleteEnumEntry = deleteBase(prefixMapping, null, enumEntryUUID);
        UpdateExecutionFactory.create(deleteEnumEntry.build(), dataset).execute();
        deleteUuidIfNotReferencedAnyWhereElse(graph, enumEntryUUID);
    }

    private UpdateBuilder deleteEnumEntries(
            PrefixMapping prefixMapping, String schemaName, UUID classUUID) {
        return new CIMBaseUpdateBuilder()
                .addPrefixes(prefixMapping)
                .setGraph(schemaName)
                .build()
                .addDelete(CIMQueryVars.URI, ANY_1, ANY_2)
                .addWhere(CIMQueryVars.TYPE_URI, RDFA.uuid, classUUID.toString())
                .addWhere(CIMQueryVars.TYPE_URI, CIMS.stereotype, CIMStereotypes.enumeration)
                .addWhere(CIMQueryVars.URI, RDF.type, CIMQueryVars.TYPE_URI)
                .addWhere(CIMQueryVars.URI, ANY_1, ANY_2);
    }

    public UpdateBuilder replaceEnumEntries(
            PrefixMapping prefixMapping,
            String schemaName,
            UUID classUUID,
            List<CIMEnumEntry> enumEntries) {
        var baseUpdate = CIMUpdates.deleteEnumEntries(prefixMapping, schemaName, classUUID);
        for (CIMEnumEntry enumEntry : enumEntries) {
            appendInsertEnumEntry(baseUpdate, enumEntry);
        }
        return baseUpdate;
    }

    public void replaceEnumEntry(Graph graph, PrefixMapping prefixMapping, CIMEnumEntry enumEntry) {
        deleteEnumEntry(graph, prefixMapping, enumEntry.getUuid());
        insertEnumEntry(graph, prefixMapping, enumEntry);
    }

    public void replacePackage(Graph graph, PrefixMapping prefixMapping, CIMPackage newPackage) {
        assertNoClassWithSameIri(graph, newPackage.getUri());
        // update belongsToCategory references from classes
        updateReferences(graph, prefixMapping, newPackage.getUuid(), newPackage.getUri());

        // delete old package
        deletePackage(graph, prefixMapping, newPackage.getUuid());

        // insert new package
        insertPackage(graph, prefixMapping, newPackage);
    }

    public void insertPackage(Graph graph, PrefixMapping prefixMapping, CIMPackage newPackage) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);

        var newPackageURI = newPackage.getUri().toNode();
        assertNoClassWithSameIri(graph, newPackage.getUri());
        var packageUpdateBuilder =
                new CIMBaseUpdateBuilder().addPrefixes(prefixMapping).setGraph(null).build();
        packageUpdateBuilder
                .addInsert(newPackageURI, RDF.type, CIMS.classCategory)
                .addInsert(newPackageURI, RDFS.label, newPackage.getLabel().asLangLiteral());
        if (newPackage.getUuid() != null) {
            packageUpdateBuilder.addInsert(
                    newPackageURI, RDFA.uuid, newPackage.getUuid().toString());
        }
        if (newPackage.getComment() != null) {
            packageUpdateBuilder.addInsert(
                    newPackageURI,
                    RDFS.comment,
                    asLiteralWithOptionalNormalization(newPackage.getComment()));
        }

        UpdateExecutionFactory.create(packageUpdateBuilder.build(), dataset).execute();
    }

    public void deletePackage(Graph graph, PrefixMapping prefixMapping, UUID packageUUID) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);

        var packageBaseDelete = deleteBase(prefixMapping, null, packageUUID);
        UpdateExecutionFactory.create(packageBaseDelete.build(), dataset).execute();
        deleteUuidIfNotReferencedAnyWhereElse(graph, packageUUID);
    }

    private void updateReferences(Graph graph, PrefixMapping prefixMapping, UUID uuid, URI newURI) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);

        var updateReferencesToThis =
                new CIMBaseUpdateBuilder()
                        .addPrefixes(prefixMapping)
                        .setGraph(null)
                        .build()
                        .addDelete(CIMQueryVars.URI, "?pre", "?ref")
                        .addWhere("?ref", RDFA.uuid, uuid.toString())
                        .addWhere(CIMQueryVars.URI, "?pre", "?ref")
                        .addFilter(new ExprFactory().ne("?pre", RDF.type))
                        .addInsert(CIMQueryVars.URI, "?pre", newURI.toNode());
        UpdateExecutionFactory.create(updateReferencesToThis.build(), dataset).execute();
    }

    private void assertNoClassWithSameIri(Graph graph, URI packageUri) {
        if (CIMResourceUtils.containsClass(graph, packageUri)) {
            throw new IllegalArgumentException(
                    "Cannot create package "
                            + packageUri
                            + " because a class with the same IRI already exists.");
        }
    }

    private void assertNoPackageWithSameIri(Graph graph, URI classUri) {
        if (CIMResourceUtils.containsPackage(graph, classUri)) {
            throw new IllegalArgumentException(
                    "Cannot create class "
                            + classUri
                            + " because a package with the same IRI already exists.");
        }
    }

    /**
     * Prepares the target URI of a rename for its new owner. A URI that is only referenced by other
     * resources carries a {@code rdfa:uuid} of its own; that identity is dropped so the renamed
     * resource becomes the single owner of the URI. A URI that is still owned by another existing
     * resource cannot be taken over.
     *
     * @return the dropped uuid, or {@code null} if the uri carried no foreign identity.
     */
    private UUID releaseUriFromExternalResource(Graph graph, URI uri, UUID newOwnerUuid) {
        var model = ModelFactory.createModelForGraph(graph);
        var resource = model.getResource(uri.toString());
        var foreignUuids =
                resource.listProperties(RDFA.uuid).toList().stream()
                        .filter(stmt -> !stmt.getString().equals(newOwnerUuid.toString()))
                        .toList();
        if (foreignUuids.isEmpty()) {
            return null;
        }
        if (!CIMResourceUtils.isExternalResource(resource)) {
            throw new ResourceConflictException(
                    "Cannot rename resource to "
                            + uri
                            + " because another resource with the same IRI already exists.");
        }
        model.remove(foreignUuids);
        return UUID.fromString(foreignUuids.getFirst().getString());
    }

    private void deleteUuidIfNotReferencedAnyWhereElse(Graph graph, UUID uuid) {
        var model = ModelFactory.createModelForGraph(graph);
        var uuidLiteral = model.createLiteral(uuid.toString());

        var resource =
                model.listStatements(null, RDFA.uuid, uuidLiteral)
                        .nextOptional()
                        .map(Statement::getSubject)
                        .orElse(null);

        if (resource == null) {
            return;
        }

        var isReferencedElsewhere = model.listStatements(null, null, resource).hasNext();

        if (!isReferencedElsewhere) {
            model.removeAll(resource, RDFA.uuid, uuidLiteral);
        }
    }

    private Literal asLiteralWithOptionalNormalization(RDFSComment comment) {
        if (comment == null) {
            return null;
        }
        return UserSettingsContext.get().normalizeComments()
                ? comment.asTypedLiteral()
                : comment.asLiteral();
    }
}
