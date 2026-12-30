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
import org.apache.jena.arq.querybuilder.UpdateBuilder;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.update.UpdateExecutionFactory;
import org.apache.jena.update.UpdateRequest;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.database.inmemory.SessionDataStore;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.dto.CIMAssociation;
import org.rdfarchitect.models.cim.data.dto.CIMAssociationPair;
import org.rdfarchitect.models.cim.data.dto.CIMAttribute;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.CIMEnumEntry;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.AttributeValueNode;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSDataType;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.CIMQueryVars;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.relations.model.properties.DerivedDomainUtils;
import org.rdfarchitect.models.cim.umladapted.data.CIMClassUMLAdapted;
import org.rdfarchitect.rdf.RDFUtils;

import java.util.List;
import java.util.UUID;

@UtilityClass
public class CIMUpdates {

    private static final String ANY_1 = "?any1";
    private static final String ANY_2 = "?any2";
    private static final String ANY_3 = "?any3";
    private static final String ANY_4 = "?any4";

    /**
     * Replaces a class with all its members, see {@link ClassSave}.
     *
     * @param graph The graph to replace the class in.
     * @param prefixMapping The {@link PrefixMapping} of the graph.
     * @param newClass The class as the editor sends it. Its URI is set to the one it is saved
     *     under.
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
        return new ClassSave(graph, prefixMapping, newClass.getUuid(), newValuesAsBlankNode)
                .saveClass(newClass);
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
                    newClassURI, RDFS.comment, newClass.getComment().asTypedLiteral());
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

    /** Replaces a single attribute of the class, or adds it, see {@link ClassSave}. */
    public void replaceAttribute(
            Graph graph,
            PrefixMapping prefixMapping,
            UUID classUUID,
            CIMAttribute attribute,
            boolean newValuesAsBlankNode) {
        new ClassSave(graph, prefixMapping, classUUID, newValuesAsBlankNode)
                .saveAttribute(attribute);
    }

    private UpdateBuilder appendInsertAttribute(UpdateBuilder baseUpdate, CIMAttribute attribute) {
        var newURI = attribute.getUri().toNode();

        var label = attribute.getLabel().asLangLiteral();
        baseUpdate.addInsert(newURI, RDFA.uuid, attribute.getUuid().toString());
        baseUpdate.addInsert(newURI, RDFS.label, label);
        baseUpdate.addInsert(
                newURI, CIMS.multiplicity, attribute.getMultiplicity().getUri().toNode());
        baseUpdate.addInsert(newURI, RDF.type, RDF.Property);
        baseUpdate.addInsert(newURI, RDFS.domain, attribute.getDomain().getUri().toNode());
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
            baseUpdate.addInsert(newURI, RDFS.comment, attribute.getComment().asTypedLiteral());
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
     * Replaces all attributes of the given class, see {@link ClassSave}. Attributes the class
     * editor shows and that are not in the list are deleted; attributes it cannot show stay.
     */
    public void replaceAttributes(
            Graph graph,
            PrefixMapping prefixMapping,
            UUID classUUID,
            List<CIMAttribute> attributes,
            boolean newValuesAsBlankNode) {
        new ClassSave(graph, prefixMapping, classUUID, newValuesAsBlankNode)
                .saveAttributes(attributes);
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
     * attributes of the given class. One operation is emitted per value predicate (UpdateBuilder
     * has no VALUES clause primitive), and they are bundled into a single {@link UpdateRequest}.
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
     * Replaces an association and its inverse, or adds them, see {@link ClassSave}. New ends get a
     * uuid.
     */
    public void replaceAssociation(
            Graph graph,
            PrefixMapping prefixMapping,
            UUID classUUID,
            CIMAssociationPair associationPair) {
        new ClassSave(graph, prefixMapping, classUUID, false).saveAssociation(associationPair);
    }

    /**
     * Replaces all associations of a class, see {@link ClassSave}. Associations the class editor
     * shows and that are not in the list are deleted; associations it cannot show stay.
     */
    public void replaceAssociations(
            Graph graph,
            PrefixMapping prefixMapping,
            UUID classUUID,
            List<CIMAssociationPair> associationPairs) {
        new ClassSave(graph, prefixMapping, classUUID, false).saveAssociations(associationPairs);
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
                        RDFS.domain,
                        association.getDomain().getUri().toNode())
                .addInsert(
                        association.getUri().toNode(),
                        RDFS.range,
                        association.getRange().getUri().toNode())
                .addInsert(
                        association.getUri().toNode(),
                        CIMS.associationUsed,
                        "\"" + association.getAssociationUsed().toString() + "\"")
                .addInsert(
                        association.getUri().toNode(),
                        CIMS.inverseRoleName,
                        association.getInverseRoleName().getUri().toNode())
                .addInsert(
                        association.getUri().toNode(),
                        CIMS.multiplicity,
                        association.getMultiplicity().getUri().toNode());
        if (association.getComment() != null) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    RDFS.comment,
                    association.getComment().asTypedLiteral());
        }
        for (CIMSStereotype stereotype : association.getStereotypes()) {
            baseUpdate.addInsert(
                    association.getUri().toNode(),
                    CIMS.stereotype,
                    RDFUtils.wrapURLorLiteral(stereotype.getStereotype()));
        }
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
                    newEnumEntryURI, RDFS.comment, newEnumEntry.getComment().asTypedLiteral());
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

    /** Replaces an enum entry of the class, or adds it, see {@link ClassSave}. */
    public void replaceEnumEntry(
            Graph graph, PrefixMapping prefixMapping, UUID classUUID, CIMEnumEntry enumEntry) {
        new ClassSave(graph, prefixMapping, classUUID, false).saveEnumEntry(enumEntry);
    }

    public void replacePackage(Graph graph, PrefixMapping prefixMapping, CIMPackage newPackage) {
        var insert = packageInsert(graph, prefixMapping, newPackage);
        updateReferences(graph, prefixMapping, newPackage.getUuid(), newPackage.getUri());
        deletePackage(graph, prefixMapping, newPackage.getUuid());
        executeInsert(graph, insert);
    }

    public void insertPackage(Graph graph, PrefixMapping prefixMapping, CIMPackage newPackage) {
        executeInsert(graph, packageInsert(graph, prefixMapping, newPackage));
    }

    private UpdateBuilder packageInsert(
            Graph graph, PrefixMapping prefixMapping, CIMPackage newPackage) {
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
        appendPackageComment(graph, packageUpdateBuilder, newPackage);
        return packageUpdateBuilder;
    }

    private void executeInsert(Graph graph, UpdateBuilder insert) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        UpdateExecutionFactory.create(insert.build(), dataset).execute();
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
     * Prepares a URI for its new owner. A URI that is only referenced by other resources, or is
     * left over from a deleted resource, carries a {@code rdfa:uuid} of its own; that identity is
     * dropped so the new owner becomes the single owner of the URI. A URI with any other statement
     * of its own cannot be taken over.
     *
     * @param graph The graph that contains the URI.
     * @param uri The URI to take over.
     * @param newOwnerUuid The uuid of the resource that takes over the URI.
     * @return the dropped uuid, or {@code null} if the uri carried no foreign identity.
     * @throws ResourceConflictException if the URI has any other statement of its own.
     */
    public UUID releaseUriFromExternalResource(Graph graph, URI uri, UUID newOwnerUuid) {
        var model = ModelFactory.createModelForGraph(graph);
        var resource = model.getResource(uri.toString());
        if (!CIMResourceUtils.isExternalResource(resource)) {
            throw new ResourceConflictException(
                    "Cannot save "
                            + uri
                            + " because another resource with the same IRI already exists.");
        }
        var foreignUuids =
                resource.listProperties(RDFA.uuid).toList().stream()
                        .filter(stmt -> !stmt.getString().equals(newOwnerUuid.toString()))
                        .toList();
        if (foreignUuids.isEmpty()) {
            return null;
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

    /**
     * Adds the comment of a package. The editor sends only text, so unchanged text keeps the stored
     * literals with their datatypes.
     */
    private void appendPackageComment(Graph graph, UpdateBuilder update, CIMPackage newPackage) {
        var comment = newPackage.getComment();
        if (comment == null) {
            return;
        }
        var subject = newPackage.getUri().toNode();
        var stored = findStoredComments(graph, newPackage.getUuid());
        if (stored.stream()
                .anyMatch(node -> node.getLiteralLexicalForm().equals(comment.getValue()))) {
            stored.forEach(node -> update.addInsert(subject, RDFS.comment, node));
        } else {
            update.addInsert(subject, RDFS.comment, comment.asTypedLiteral());
        }
    }

    private List<Node> findStoredComments(Graph graph, UUID uuid) {
        if (uuid == null) {
            return List.of();
        }
        var id = NodeFactory.createLiteralString(uuid.toString());
        return graph.stream(Node.ANY, RDFA.uuid.asNode(), id)
                .map(Triple::getSubject)
                .flatMap(subject -> graph.stream(subject, RDFS.comment.asNode(), Node.ANY))
                .map(Triple::getObject)
                .filter(Node::isLiteral)
                .toList();
    }
}
