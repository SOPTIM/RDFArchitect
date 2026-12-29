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

import org.apache.jena.arq.querybuilder.UpdateBuilder;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.update.UpdateExecutionFactory;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.database.inmemory.SessionDataStore;
import org.rdfarchitect.exception.database.ResourceConflictException;
import org.rdfarchitect.models.cim.data.CIMObjectFetcher;
import org.rdfarchitect.models.cim.data.dto.CIMAssociation;
import org.rdfarchitect.models.cim.data.dto.CIMAssociationPair;
import org.rdfarchitect.models.cim.data.dto.CIMAttribute;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.CIMEnumEntry;
import org.rdfarchitect.models.cim.data.dto.relations.AttributeValueNode;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSAssociationUsed;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSBelongsToCategory;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSInverseRoleName;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSMultiplicity;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSComment;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSDomain;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.RDFType;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSDataType;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.RDFSRange;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.queries.select.CIMQueries;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.rdf.resources.SchemaOrg;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.relations.model.properties.CIMPropertyUtils;
import org.rdfarchitect.models.cim.umladapted.data.CIMClassUMLAdapted;
import org.rdfarchitect.rdf.RDFUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Saves a class, or single attributes, associations and enum entries of it, as the editor sends
 * them.
 *
 * <p>Every value is compared with the one the editor shows. Only values the user changed are
 * written. All other statements stay as they are, also those the editor does not show. A save runs
 * in this order:
 *
 * <ol>
 *   <li>Members the user removed are deleted.
 *   <li>Changed values are written. All resources still have their stored IRIs.
 *   <li>All new IRIs are applied at once, so that members can exchange their names.
 *   <li>New members are added.
 * </ol>
 *
 * <p>An instance is used for one save. The caller holds an open write transaction.
 */
class ClassSave {

    private static final Property VALUE = ResourceFactory.createProperty(RDFS.Literal.getURI());

    /** One bound or two, such as {@code M:1}, {@code M:n} or {@code M:0..n}. */
    private static final String MULTIPLICITY_NOTATION = "M:[^.]+(\\.\\.[^.]+)?";

    /** The predicates that name the class a property belongs to. */
    private static final List<Property> DOMAIN_PREDICATES =
            Stream.concat(
                            Stream.of(RDFS.domain, RDFA.derivedDomain),
                            SchemaOrg.domainIncludes.stream())
                    .toList();

    private final Graph graph;
    private final Model model;
    private final PrefixMapping prefixMapping;
    private final boolean newValuesAsBlankNode;
    private final CIMObjectFetcher fetcher;
    private final UUID classUuid;
    private final Resource cls;

    /** The new IRIs of stored resources. Resources that keep their IRI are absent. */
    private final Map<Resource, URI> newUris = new LinkedHashMap<>();

    private final List<Runnable> additions = new ArrayList<>();

    /**
     * @param newValuesAsBlankNode whether new fixed and default values are wrapped in a blank node;
     *     existing values keep their shape
     */
    ClassSave(
            Graph graph,
            PrefixMapping prefixMapping,
            UUID classUuid,
            boolean newValuesAsBlankNode) {
        this.graph = graph;
        this.model = ModelFactory.createModelForGraph(graph);
        this.prefixMapping = prefixMapping;
        this.newValuesAsBlankNode = newValuesAsBlankNode;
        this.fetcher = new CIMObjectFetcher(graph, null, prefixMapping);
        this.classUuid = classUuid;
        this.cls = CIMResourceUtils.findClassToSave(graph, classUuid);
    }

    /**
     * Saves the class with all its members. Members the editor shows and that are missing in {@code
     * edited} are deleted.
     *
     * @param edited the class; its IRI is set to the one it is saved under
     * @return the UUID that a resource lost because the class took over its IRI, otherwise {@code
     *     null}
     */
    UUID saveClass(CIMClassUMLAdapted edited) {
        var shown =
                Objects.requireNonNullElseGet(
                        fetcher.fetchCIMClass(classUuid.toString()), CIMClass::new);
        if (isRenamed(shown.getLabel(), edited.getLabel())
                || !uriOf(cls).getPrefix().equals(edited.getUri().getPrefix())) {
            setNewUri(cls, edited.getUri());
        }
        editEnumEntries(edited.getEnumEntries(), true);
        editAttributes(edited.getAttributes(), true);
        editAssociations(edited.getAssociationPairs(), true);
        editClass(shown, edited);
        edited.setUri(newUriOf(cls));
        return finish();
    }

    void saveAttributes(List<CIMAttribute> edited) {
        editAttributes(edited, true);
        finish();
    }

    void saveAttribute(CIMAttribute edited) {
        editAttributes(List.of(edited), false);
        finish();
    }

    void saveAssociations(List<CIMAssociationPair> edited) {
        editAssociations(edited, true);
        finish();
    }

    void saveAssociation(CIMAssociationPair edited) {
        editAssociations(List.of(edited), false);
        finish();
    }

    void saveEnumEntry(CIMEnumEntry edited) {
        editEnumEntries(List.of(edited), false);
        finish();
    }

    // class

    private void editClass(CIMClass shown, CIMClass edited) {
        editLabel(cls, shown.getLabel(), edited.getLabel());
        editComment(cls, shown.getComment(), edited.getComment());
        editStereotypes(cls, edited.getStereotypes());
        var newPackage = packageOf(edited);
        if (!Objects.equals(packageOf(shown), newPackage)) {
            replace(cls, CIMS.belongsToCategory, newPackage);
        }
        var newSuperClasses = superClassesOf(edited);
        if (!superClassesOf(shown).equals(newSuperClasses)) {
            cls.removeAll(RDFS.subClassOf);
            newSuperClasses.forEach(superClass -> cls.addProperty(RDFS.subClassOf, superClass));
        }
    }

    private Resource packageOf(CIMClass cimClass) {
        CIMSBelongsToCategory category = cimClass.getBelongsToCategory();
        return category == null ? null : model.createResource(category.getUri().toString());
    }

    private Set<Resource> superClassesOf(CIMClass cimClass) {
        return cimClass.getSuperClasses().stream()
                .map(superClass -> findSuperClass(superClass.getUri()))
                .collect(Collectors.toSet());
    }

    /** Returns a stored superclass as it is, also if another class has its name as label. */
    private Resource findSuperClass(URI uri) {
        var superClass = model.createResource(uri.toString());
        return cls.hasProperty(RDFS.subClassOf, superClass) ? superClass : findClass(uri, null);
    }

    // enum entries

    private void editEnumEntries(List<CIMEnumEntry> edited, boolean deleteMissing) {
        var shown = new HashMap<UUID, CIMEnumEntry>();
        if (cls.hasProperty(CIMS.stereotype, CIMStereotypes.enumeration)) {
            var query = CIMQueries.getEnumEntriesQuery(prefixMapping, null, classUuid.toString());
            fetcher.fetchCIMEnumEntryList(query.build())
                    .forEach(entry -> shown.put(entry.getUuid(), entry));
        }
        if (deleteMissing) {
            deleteMissing(shown.keySet(), edited, CIMEnumEntry::getUuid);
        }
        edited.forEach(entry -> editEnumEntry(shown.get(entry.getUuid()), entry));
    }

    private void editEnumEntry(CIMEnumEntry shownEntry, CIMEnumEntry edited) {
        var stored = findMember(edited.getUuid());
        if (stored == null) {
            additions.add(() -> addEnumEntry(edited));
            return;
        }
        var shown = shownEntry == null ? CIMEnumEntry.builder().build() : shownEntry;
        editUri(stored, shown.getLabel(), edited.getLabel(), edited.getUri().getPrefix(), cls, cls);
        editLabel(stored, shown.getLabel(), edited.getLabel());
        editComment(stored, shown.getComment(), edited.getComment());
        var hasStereotype = edited.getStereotype() != null;
        if (hasStereotype != (shown.getStereotype() != null)) {
            replace(stored, CIMS.stereotype, hasStereotype ? CIMStereotypes.enumLiteral : null);
        }
    }

    private void addEnumEntry(CIMEnumEntry entry) {
        var uuid = uuidOrNew(entry.getUuid());
        CIMUpdates.insertEnumEntry(
                graph,
                prefixMapping,
                entry.toBuilder()
                        .uuid(uuid)
                        .uri(claimMemberUri(uuid, entry.getUri(), cls, entry.getLabel()))
                        .type(new RDFType(newUriOf(cls), null))
                        .build());
    }

    // attributes

    private void editAttributes(List<CIMAttribute> edited, boolean deleteMissing) {
        var query = CIMQueries.getAttributesQuery(prefixMapping, classUuid.toString(), null);
        var shown = new HashMap<UUID, CIMAttribute>();
        fetcher.fetchCIMAttributeList(query.build())
                .forEach(attribute -> shown.put(attribute.getUuid(), attribute));
        if (deleteMissing) {
            deleteMissing(shown.keySet(), edited, CIMAttribute::getUuid);
        }
        edited.forEach(attribute -> editAttribute(shown.get(attribute.getUuid()), attribute));
    }

    private void editAttribute(CIMAttribute shownAttribute, CIMAttribute edited) {
        var stored = findMember(edited.getUuid());
        var dataType = edited.getDataType();
        var oldType = shownAttribute == null ? null : resourceOf(shownAttribute.getDataType());
        var newType = findClass(dataType.getUri(), oldType);
        if (stored == null) {
            additions.add(() -> addAttribute(edited, newType));
            return;
        }
        var shown = shownAttribute == null ? CIMAttribute.builder().build() : shownAttribute;
        editUri(stored, shown.getLabel(), edited.getLabel(), edited.getUri().getPrefix(), cls, cls);
        editLabel(stored, shown.getLabel(), edited.getLabel());
        editComment(stored, shown.getComment(), edited.getComment());
        editMultiplicity(stored, shown.getMultiplicity(), edited.getMultiplicity());
        editStereotypes(stored, edited.getStereotypes());

        var hasNewType = !newType.equals(oldType);
        if (hasNewType) {
            stored.removeAll(CIMS.datatype).removeAll(RDFS.range);
            var isPrimitive = dataType.getType() == CIMSDataType.Type.PRIMITIVE;
            stored.addProperty(isPrimitive ? CIMS.datatype : RDFS.range, newType);
        }
        var resolved = edited.toBuilder().dataType(withUri(dataType, uriOf(newType))).build();
        AttributeFixedDefaultResolver.resolve(graph, resolved, newValuesAsBlankNode);
        editValue(
                stored, CIMS.isFixed, shown.getFixedValue(), resolved.getFixedValue(), hasNewType);
        editValue(
                stored,
                CIMS.isDefault,
                shown.getDefaultValue(),
                resolved.getDefaultValue(),
                hasNewType);
    }

    private void addAttribute(CIMAttribute attribute, Resource type) {
        var uuid = uuidOrNew(attribute.getUuid());
        var added =
                attribute.toBuilder()
                        .uuid(uuid)
                        .uri(claimMemberUri(uuid, attribute.getUri(), cls, attribute.getLabel()))
                        .domain(new RDFSDomain(newUriOf(cls), null))
                        .dataType(withUri(attribute.getDataType(), newUriOf(type)))
                        .build();
        execute(
                CIMUpdates.insertAttribute(
                        graph, prefixMapping, null, added, newValuesAsBlankNode));
    }

    private Resource resourceOf(CIMSDataType dataType) {
        return dataType == null ? null : model.createResource(dataType.getUri().toString());
    }

    private static CIMSDataType withUri(CIMSDataType dataType, URI uri) {
        return new CIMSDataType(uri, dataType.getLabel(), dataType.getType());
    }

    /** Writes a fixed or default value. A stored value keeps its shape. */
    private void editValue(
            Resource stored,
            Property predicate,
            AttributeValueNode shown,
            AttributeValueNode edited,
            boolean hasNewType) {
        var shownValue = shown == null ? "" : textOf(shown.getValue());
        if (edited == null || textOf(edited.getValue()).isEmpty()) {
            if (!shownValue.isEmpty()) {
                deleteBlankNodes(stored.listProperties(predicate).toList());
                stored.removeAll(predicate);
            }
            return;
        }
        if (edited.getValue().equals(shownValue) && !hasNewType) {
            return;
        }
        var wrapper = stored.getPropertyResourceValue(predicate);
        if (wrapper != null && wrapper.isAnon()) {
            replace(wrapper, VALUE, edited.asLiteral());
        } else if (edited.isBlankNode()) {
            stored.addProperty(
                    predicate, model.createResource().addProperty(VALUE, edited.asLiteral()));
        } else {
            replace(stored, predicate, edited.asLiteral());
        }
    }

    // associations

    /** A stored end of an association and the class that its IRI names. */
    private record End(
            Resource stored, CIMAssociation shown, CIMAssociation edited, Resource owner) {}

    private void editAssociations(List<CIMAssociationPair> edited, boolean deleteMissing) {
        var query = CIMQueries.getAssociationPairsQuery(prefixMapping, classUuid.toString(), null);
        var shown = new HashMap<UUID, CIMAssociationPair>();
        fetcher.fetchCIMAssociationPairsList(query.build())
                .forEach(pair -> shown.put(pair.getFrom().getUuid(), pair));
        var deleted =
                deleteMissing ? deleteMissingAssociations(shown, edited) : new HashSet<UUID>();

        // An end can also be the inverse of another one. The user edits it in its own row.
        var ends = new LinkedHashMap<UUID, End>();
        for (var pair : edited) {
            var shownPair = shown.get(pair.getFrom().getUuid());
            addEnd(ends, shownPair == null ? null : shownPair.getFrom(), pair.getFrom(), cls);
        }
        for (var pair : edited) {
            var shownPair = shown.get(pair.getFrom().getUuid());
            addEnd(
                    ends,
                    shownPair == null ? null : shownPair.getTo(),
                    pair.getTo(),
                    targetOf(ends.get(pair.getFrom().getUuid())));
        }

        var newOwners = new HashMap<Resource, Resource>();
        for (var pair : edited) {
            var from = ends.get(pair.getFrom().getUuid());
            var to = ends.get(pair.getTo().getUuid());
            var oldTarget = targetOf(from);
            var newTarget = findClass(pair.getFrom().getRange().getUri(), oldTarget);
            if (from != null && to != null) {
                if (!newTarget.equals(oldTarget)) {
                    moveToTarget(from, to, oldTarget, newTarget, newOwners);
                }
            } else if (from == null
                    && to == null
                    && !deleted.contains(pair.getFrom().getUuid())
                    && !deleted.contains(pair.getTo().getUuid())) {
                assertNotDeletedWithTarget(pair, newTarget);
                additions.add(() -> addAssociation(pair, newTarget));
            }
        }
        ends.values()
                .forEach(end -> editEnd(end, newOwners.getOrDefault(end.stored(), end.owner())));
    }

    private void addEnd(
            Map<UUID, End> ends, CIMAssociation shown, CIMAssociation edited, Resource owner) {
        var stored = findMember(edited.getUuid());
        if (stored == null) {
            return;
        }
        var ownDomain = stored.getPropertyResourceValue(RDFS.domain);
        var isOwner =
                owner != null
                        && (ownDomain == null
                                || ownDomain.isAnon()
                                || stored.hasProperty(RDFS.domain, owner));
        ends.putIfAbsent(
                edited.getUuid(),
                new End(
                        stored,
                        shown == null ? CIMAssociation.builder().build() : shown,
                        edited,
                        isOwner ? owner : ownDomain));
    }

    /** Returns the class an association points to before the save. */
    private Resource targetOf(End from) {
        if (from == null) {
            return null;
        }
        var range = from.shown().getRange();
        return range == null
                ? from.stored().getPropertyResourceValue(RDFS.range)
                : model.createResource(range.getUri().toString());
    }

    /** Changes the target of an association. The inverse moves along if it is the mutual one. */
    private void moveToTarget(
            End from,
            End to,
            Resource oldTarget,
            Resource newTarget,
            Map<Resource, Resource> newOwners) {
        replaceObject(from.stored(), RDFS.range, oldTarget, newTarget);
        if (!isInverseOf(to.stored(), from.stored())) {
            return;
        }
        DOMAIN_PREDICATES.forEach(
                predicate -> replaceObject(to.stored(), predicate, oldTarget, newTarget));
        if (to.owner().equals(oldTarget)) {
            newOwners.put(to.stored(), newTarget);
        }
    }

    private void editEnd(End end, Resource newOwner) {
        var stored = end.stored();
        var shown = end.shown();
        var edited = end.edited();
        editUri(
                stored,
                shown.getLabel(),
                edited.getLabel(),
                edited.getUri().getPrefix(),
                end.owner(),
                newOwner);
        editLabel(stored, shown.getLabel(), edited.getLabel());
        editComment(stored, shown.getComment(), edited.getComment());
        editMultiplicity(stored, shown.getMultiplicity(), edited.getMultiplicity());
        var isUsed = isUsed(edited.getAssociationUsed());
        if (shown.getAssociationUsed() == null || isUsed != isUsed(shown.getAssociationUsed())) {
            replace(stored, CIMS.associationUsed, isUsed ? CIMS.yes : CIMS.no);
        }
    }

    private static boolean isUsed(CIMSAssociationUsed associationUsed) {
        return CIMS.yes.getString().equals(associationUsed.getAssociationUsed());
    }

    /**
     * Deletes the associations the user removed, each with its mutual inverse. An end that another
     * remaining association names as its inverse stays.
     *
     * @return the UUIDs of the deleted ends
     */
    private Set<UUID> deleteMissingAssociations(
            Map<UUID, CIMAssociationPair> shown, List<CIMAssociationPair> edited) {
        var remaining =
                edited.stream().map(pair -> pair.getFrom().getUuid()).collect(Collectors.toSet());
        var neededInverses =
                edited.stream()
                        .filter(pair -> !isMutual(pair))
                        .map(pair -> pair.getTo().getUuid())
                        .collect(Collectors.toSet());
        var deleted = new HashSet<UUID>();
        for (var pair : shown.values()) {
            var from = pair.getFrom().getUuid();
            var to = pair.getTo().getUuid();
            if (remaining.contains(from) || neededInverses.contains(from)) {
                continue;
            }
            deleted.add(from);
            if (isMutual(pair) && !neededInverses.contains(to)) {
                deleted.add(to);
            } else if (isMutual(pair)) {
                model.remove(findMember(to), CIMS.inverseRoleName, findMember(from));
            }
        }
        deleted.forEach(uuid -> delete(findMember(uuid)));
        return deleted;
    }

    private boolean isMutual(CIMAssociationPair pair) {
        var from = findMember(pair.getFrom().getUuid());
        var to = findMember(pair.getTo().getUuid());
        return from != null && to != null && isInverseOf(to, from);
    }

    private static boolean isInverseOf(Resource inverse, Resource association) {
        return inverse.hasProperty(CIMS.inverseRoleName, association);
    }

    /**
     * Refuses an association that was deleted together with its target while the editor still shows
     * it. A new association has no UUID and can point to a class the schema does not define.
     */
    private static void assertNotDeletedWithTarget(CIMAssociationPair pair, Resource target) {
        if (pair.getFrom().getUuid() != null && !target.hasProperty(RDF.type, RDFS.Class)) {
            throw new ResourceConflictException(
                    "Cannot save the association \"%s\" because the class %s no longer exists."
                            .formatted(pair.getFrom().getLabel().getValue(), target.getURI()));
        }
    }

    private void addAssociation(CIMAssociationPair pair, Resource target) {
        var from = pair.getFrom();
        var to = pair.getTo();
        var fromUuid = uuidOrNew(from.getUuid());
        var toUuid = uuidOrNew(to.getUuid());
        from.setUuid(fromUuid);
        to.setUuid(toUuid);
        var fromUri = claimMemberUri(fromUuid, from.getUri(), cls, from.getLabel());
        var toUri = claimMemberUri(toUuid, to.getUri(), target, to.getLabel());
        if (fromUri.equals(toUri)) {
            throw conflict(fromUri);
        }
        var source = newUriOf(cls);
        var destination = newUriOf(target);
        var added =
                new CIMAssociationPair(
                        from.toBuilder()
                                .uuid(fromUuid)
                                .uri(fromUri)
                                .domain(new RDFSDomain(source, null))
                                .range(new RDFSRange(destination, null))
                                .inverseRoleName(new CIMSInverseRoleName(toUri))
                                .build(),
                        to.toBuilder()
                                .uuid(toUuid)
                                .uri(toUri)
                                .domain(new RDFSDomain(destination, null))
                                .range(new RDFSRange(source, null))
                                .inverseRoleName(new CIMSInverseRoleName(fromUri))
                                .build());
        execute(CIMUpdates.insertAssociation(prefixMapping, null, added));
    }

    private void execute(UpdateBuilder update) {
        var dataset = SessionDataStore.wrapGraphInDataset(graph, null);
        UpdateExecutionFactory.create(update.build(), dataset).execute();
    }

    // values

    /** Checks for a new name. Whitespace around a label is not part of the IRI. */
    private static boolean isRenamed(RDFSLabel shown, RDFSLabel edited) {
        return shown == null || !shown.getValue().strip().equals(edited.getValue().strip());
    }

    /** Writes a label in the language of the shown one. Labels in other languages stay. */
    private void editLabel(Resource stored, RDFSLabel shown, RDFSLabel edited) {
        if (shown != null && shown.getValue().equals(edited.getValue())) {
            return;
        }
        var language = shown == null ? edited.getLang() : shown.getLang();
        stored.listProperties(RDFS.label).toList().stream()
                .filter(label -> label.getLanguage().equals(language))
                .forEach(Statement::remove);
        stored.addProperty(RDFS.label, edited.getValue(), language);
    }

    private void editComment(Resource stored, RDFSComment shown, RDFSComment edited) {
        var newComment = edited == null ? "" : textOf(edited.getValue());
        if (!newComment.equals(shown == null ? "" : textOf(shown.getValue()))) {
            replace(
                    stored,
                    RDFS.comment,
                    newComment.isEmpty()
                            ? null
                            : CIMUpdates.asLiteralWithOptionalNormalization(edited));
        }
    }

    /** The editor sends an empty text as {@code null}. */
    private static String textOf(String value) {
        return value == null ? "" : value;
    }

    /** Writes a multiplicity if it means something else, not if only the notation differs. */
    private void editMultiplicity(
            Resource stored, CIMSMultiplicity shown, CIMSMultiplicity edited) {
        if (shown == null || !hasSameMeaning(shown, edited)) {
            replace(stored, CIMS.multiplicity, model.createResource(edited.getUri().toString()));
        }
    }

    /** Compares two multiplicities. One that cannot be parsed differs from every other. */
    private static boolean hasSameMeaning(CIMSMultiplicity shown, CIMSMultiplicity edited) {
        return Stream.of(shown, edited)
                        .map(multiplicity -> multiplicity.getUri().getSuffix())
                        .allMatch(notation -> notation.matches(MULTIPLICITY_NOTATION))
                && boundsOf(shown).equals(boundsOf(edited));
    }

    private static CIMPropertyUtils.Multiplicity boundsOf(CIMSMultiplicity multiplicity) {
        var bounds = CIMPropertyUtils.resolveMultiplicity(multiplicity.getUri().getSuffix());
        return new CIMPropertyUtils.Multiplicity(
                Objects.requireNonNullElse(bounds.lowerBound(), 0), bounds.upperBound());
    }

    private void editStereotypes(Resource stored, List<CIMSStereotype> edited) {
        var newNames =
                edited == null
                        ? Set.<String>of()
                        : edited.stream()
                                .map(CIMSStereotype::getStereotype)
                                .collect(Collectors.toSet());
        var oldNames = new HashSet<String>();
        for (var statement : stored.listProperties(CIMS.stereotype).toList()) {
            var name = nameOf(statement.getObject());
            oldNames.add(name);
            if (!newNames.contains(name) && !name.equals(CIMStereotypes.attributeString)) {
                statement.remove();
            }
        }
        newNames.stream()
                .filter(name -> !oldNames.contains(name))
                .forEach(name -> stored.addProperty(CIMS.stereotype, nodeOf(name)));
    }

    private RDFNode nodeOf(String stereotype) {
        return RDFUtils.isURL(stereotype)
                ? model.createResource(stereotype)
                : model.createLiteral(stereotype);
    }

    private static String nameOf(RDFNode stereotype) {
        return stereotype.isLiteral()
                ? stereotype.asLiteral().getLexicalForm()
                : stereotype.toString();
    }

    // IRIs

    /**
     * Gives a member its new IRI. It stays if label, namespace and class stay the same. An IRI that
     * does not name the class, such as {@code dcterms:title}, does not depend on the class.
     */
    private void editUri(
            Resource stored,
            RDFSLabel shownLabel,
            RDFSLabel newLabel,
            String newPrefix,
            Resource oldOwner,
            Resource newOwner) {
        var uri = uriOf(stored);
        var oldOwnerPart = uriOf(oldOwner).getSuffix() + ".";
        if (isRenamed(shownLabel, newLabel) || !uri.getPrefix().equals(newPrefix)) {
            setNewUri(stored, memberUri(newPrefix, newOwner, newLabel));
        } else if (uri.getSuffix().startsWith(oldOwnerPart)) {
            var name = uri.getSuffix().substring(oldOwnerPart.length());
            setNewUri(stored, new URI(newPrefix + newUriOf(newOwner).getSuffix() + "." + name));
        }
    }

    private URI memberUri(String prefix, Resource owner, RDFSLabel label) {
        return new URI(prefix + newUriOf(owner).getSuffix() + "." + label.getValue().strip());
    }

    private void setNewUri(Resource stored, URI uri) {
        if (!uri.equals(uriOf(stored))) {
            newUris.put(stored, uri);
        }
    }

    private URI newUriOf(Resource stored) {
        return newUris.getOrDefault(stored, uriOf(stored));
    }

    private static URI uriOf(Resource resource) {
        return new URI(resource.getURI());
    }

    /**
     * Applies all new IRIs at once and adds the new members.
     *
     * @return the UUID that a resource lost because the class took over its IRI, otherwise {@code
     *     null}
     */
    private UUID finish() {
        UUID releasedUuid = null;
        var takenUris = new HashSet<URI>();
        for (var entry : newUris.entrySet()) {
            var uri = entry.getValue();
            if (!takenUris.add(uri)) {
                throw conflict(uri);
            }
            var isGivenUp = newUris.containsKey(model.createResource(uri.toString()));
            var released = isGivenUp ? null : claim(uri, uuidOf(entry.getKey()));
            if (entry.getKey().equals(cls)) {
                releasedUuid = released;
            }
        }
        applyNewUris();
        additions.forEach(Runnable::run);
        return releasedUuid;
    }

    private void applyNewUris() {
        var affected = new HashSet<Triple>();
        for (var resource : newUris.keySet()) {
            graph.find(resource.asNode(), Node.ANY, Node.ANY).forEachRemaining(affected::add);
            graph.find(Node.ANY, Node.ANY, resource.asNode()).forEachRemaining(affected::add);
        }
        var newNodes = new HashMap<Node, Node>();
        newUris.forEach((resource, uri) -> newNodes.put(resource.asNode(), uri.toNode()));
        affected.forEach(graph::delete);
        for (var triple : affected) {
            graph.add(
                    newNodes.getOrDefault(triple.getSubject(), triple.getSubject()),
                    triple.getPredicate(),
                    newNodes.getOrDefault(triple.getObject(), triple.getObject()));
        }
    }

    private UUID claim(URI uri, UUID owner) {
        return CIMUpdates.releaseUriFromExternalResource(graph, uri, owner);
    }

    private URI claimMemberUri(UUID uuid, URI sentUri, Resource owner, RDFSLabel label) {
        var uri = memberUri(sentUri.getPrefix(), owner, label);
        claim(uri, uuid);
        return uri;
    }

    private static ResourceConflictException conflict(URI uri) {
        return new ResourceConflictException(
                "Cannot save " + uri + " because two members of the class would have this IRI.");
    }

    // resources

    /**
     * Finds the class the editor means. It builds the IRI of a class from namespace and label, but
     * the label can differ from the end of the IRI.
     *
     * @param shown the class the editor shows, or {@code null}; it is returned if it has the IRI
     */
    private Resource findClass(URI uri, Resource shown) {
        var resource = model.createResource(uri.toString());
        if (resource.equals(shown)) {
            return shown;
        }
        if (resource.equals(cls) || newUriOf(cls).equals(uri)) {
            return cls;
        }
        if (resource.hasProperty(RDF.type, RDFS.Class)) {
            return resource;
        }
        if (hasName(cls, uri)) {
            return cls;
        }
        return model.listSubjectsWithProperty(RDF.type, RDFS.Class).toList().stream()
                .filter(Resource::isURIResource)
                .filter(candidate -> hasName(candidate, uri))
                .findFirst()
                .orElse(resource);
    }

    private static boolean hasName(Resource candidate, URI uri) {
        return uriOf(candidate).getPrefix().equals(uri.getPrefix())
                && candidate.listProperties(RDFS.label).toList().stream()
                        .anyMatch(label -> label.getString().equals(uri.getSuffix()));
    }

    private Resource findMember(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return model.listSubjectsWithProperty(RDFA.uuid, uuid.toString())
                .filterDrop(cls::equals)
                .nextOptional()
                .orElse(null);
    }

    private static UUID uuidOf(Resource resource) {
        return CIMResourceUtils.findUuidForResource(resource);
    }

    private static UUID uuidOrNew(UUID uuid) {
        return uuid == null ? UUID.randomUUID() : uuid;
    }

    private static void replace(Resource stored, Property predicate, RDFNode newObject) {
        stored.removeAll(predicate);
        if (newObject != null) {
            stored.addProperty(predicate, newObject);
        }
    }

    private void replaceObject(
            Resource stored, Property predicate, Resource oldObject, Resource newObject) {
        if (stored.hasProperty(predicate, oldObject)) {
            model.remove(stored, predicate, oldObject);
            stored.addProperty(predicate, newObject);
        }
    }

    private <T> void deleteMissing(
            Set<UUID> shown, List<T> edited, Function<T, UUID> uuidExtractor) {
        var remaining = edited.stream().map(uuidExtractor).collect(Collectors.toSet());
        shown.stream()
                .filter(uuid -> !remaining.contains(uuid))
                .forEach(uuid -> delete(findMember(uuid)));
    }

    private void delete(Resource stored) {
        deleteBlankNodes(stored.listProperties().toList());
        stored.removeProperties();
    }

    private void deleteBlankNodes(List<Statement> statements) {
        statements.stream()
                .map(Statement::getObject)
                .filter(RDFNode::isAnon)
                .forEach(blankNode -> blankNode.asResource().removeProperties());
    }
}
