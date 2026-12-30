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

package org.rdfarchitect.models.cim.data;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ResultSet;
import org.rdfarchitect.models.cim.CIMQuerySolutionParser;
import org.rdfarchitect.models.cim.data.dto.CIMAssociation;
import org.rdfarchitect.models.cim.data.dto.CIMAssociationPair;
import org.rdfarchitect.models.cim.data.dto.CIMAttribute;
import org.rdfarchitect.models.cim.data.dto.CIMClass;
import org.rdfarchitect.models.cim.data.dto.CIMEnumEntry;
import org.rdfarchitect.models.cim.data.dto.CIMPackage;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSSubClassOf;
import org.rdfarchitect.models.cim.data.dto.relations.datatype.CIMSDataType;
import org.rdfarchitect.models.cim.queries.CIMQueryVars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.function.Function;

/** Factory class that provides static methods for creating CIMObjects from queries */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class CIMObjectFactory {

    /**
     * Generic method to create a list of objects from a ResultSet.
     *
     * @param resultSet The result set to process.
     * @param creator A function that maps a {@link QuerySolution} to an object of type <T>.
     * @param <T> The type of object to create.
     * @return A list of created objects, each of type <T>.
     */
    private static <T> List<T> createObjectList(
            ResultSet resultSet, Function<QuerySolution, T> creator) {
        List<T> objectList = new ArrayList<>();
        while (resultSet.hasNext()) {
            objectList.add(creator.apply(resultSet.next()));
        }
        return objectList;
    }

    /** Puts English labels first, then labels without a language. */
    public static final Comparator<RDFSLabel> SHOWN_LABEL_FIRST =
            Comparator.comparing((RDFSLabel label) -> !"en".equals(label.getLang()))
                    .thenComparing(label -> label.getLang() != null && !label.getLang().isEmpty())
                    .thenComparing(RDFSLabel::getValue);

    /**
     * Returns every object once. An object with several values for a property spans several rows.
     * Which row is used depends only on the values, not on the order of the rows.
     */
    private static <T> List<T> firstPerKey(
            List<T> rows, Function<T, Object> key, Comparator<T> order) {
        var first = BinaryOperator.minBy(order.thenComparing(Object::toString));
        var firstRows = new LinkedHashMap<Object, T>();
        rows.forEach(row -> firstRows.merge(key.apply(row), row, first));
        return new ArrayList<>(firstRows.values());
    }

    /**
     * Creates the {@link CIMClass} a result set describes.
     *
     * @param classResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}, all for the same class.
     * @return the class, or {@code null} if there are no results
     */
    public static CIMClass createSingleCIMClass(ResultSet classResultSet) {
        var classes = createCIMClassList(classResultSet);
        return classes.isEmpty() ? null : classes.getFirst();
    }

    /**
     * Creates a List of {@link CIMClass CIMClasses} with one entry per class. Of several labels,
     * the English one is used, otherwise one without a language, otherwise the first in
     * alphabetical order.
     *
     * @param classResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return a list containing {@link CIMClass CIMClasses}, in the order of the rows.
     */
    public static List<CIMClass> createCIMClassList(ResultSet classResultSet) {
        return firstPerKey(
                createObjectList(classResultSet, CIMObjectFactory::createCIMClass),
                CIMClass::getUri,
                Comparator.comparing(CIMClass::getLabel, SHOWN_LABEL_FIRST));
    }

    /**
     * Creates a {@link CIMClass} .
     *
     * @param classQuerySolution {@link QuerySolution} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return {@link CIMClass}
     */
    public static CIMClass createCIMClass(QuerySolution classQuerySolution) {
        var parser = new CIMQuerySolutionParser(classQuerySolution);
        var uri = parser.getURI(CIMQueryVars.URI);
        var label = parser.getLabel(CIMQueryVars.LABEL);
        label = label != null ? label : new RDFSLabel(uri.getSuffix());
        return CIMClass.builder()
                .uuid(parser.getUUID(CIMQueryVars.UUID))
                .uri(uri)
                .label(label)
                // The superclasses are resolved with a query of their own, see CIMObjectFetcher.
                .comment(parser.getComment(CIMQueryVars.COMMENT))
                .belongsToCategory(
                        parser.getBelongsToCategory(
                                CIMQueryVars.PACKAGE_URI,
                                CIMQueryVars.PACKAGE_LABEL,
                                CIMQueryVars.PACKAGE_UUID))
                .build();
    }

    /**
     * Creates a {@link CIMAttribute} from a given query solution. The query is expected to bind
     * both the outer and the inner value-node variables for {@code isFixed} / {@code isDefault} so
     * blank-node value wrappers can be resolved without a separate model lookup.
     *
     * @param querySolution The query solution to create the attribute from.
     * @return The created attribute.
     */
    public static CIMAttribute createCIMAttribute(QuerySolution querySolution) {
        var parser = new CIMQuerySolutionParser(querySolution);
        CIMSDataType dataType =
                parser.getPrimitiveDataType(
                        CIMQueryVars.DATA_TYPE_URI, CIMQueryVars.DATA_TYPE_LABEL);
        if (dataType == null) {
            dataType = parser.getRange(CIMQueryVars.RANGE_URI, CIMQueryVars.RANGE_LABEL);
        }
        return CIMAttribute.builder()
                .uuid(parser.getUUID(CIMQueryVars.UUID))
                .uri(parser.getURI(CIMQueryVars.URI))
                .label(parser.getLabel(CIMQueryVars.LABEL))
                .domain(parser.getDomain(CIMQueryVars.DOMAIN_URI, CIMQueryVars.DOMAIN_LABEL))
                .multiplicity(parser.getMultiplicity(CIMQueryVars.MULTIPLICITY))
                .dataType(dataType)
                .comment(parser.getComment(CIMQueryVars.COMMENT))
                .fixedValue(parser.getIsFixed(CIMQueryVars.IS_FIXED, CIMQueryVars.IS_FIXED_INNER))
                .defaultValue(
                        parser.getIsDefault(CIMQueryVars.IS_DEFAULT, CIMQueryVars.IS_DEFAULT_INNER))
                .build();
    }

    /**
     * Creates a List of {@link CIMAttribute CIMAttributes} with one entry per attribute and class.
     *
     * @param attributeResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return a list containing {@link CIMAttribute CIMAttributes}.
     */
    public static List<CIMAttribute> createCIMAttributeList(ResultSet attributeResultSet) {
        return firstPerKey(
                createObjectList(attributeResultSet, CIMObjectFactory::createCIMAttribute),
                attribute -> List.of(attribute.getUri(), attribute.getDomain().getUri()),
                Comparator.comparing(CIMAttribute::getLabel, SHOWN_LABEL_FIRST));
    }

    /**
     * Creates a {@link CIMAssociation} from a given query solution.
     *
     * @param associationQuerySolution The query solution to create the association from.
     * @return The created association.
     */
    public static CIMAssociation createCIMAssociation(QuerySolution associationQuerySolution) {
        var parser = new CIMQuerySolutionParser(associationQuerySolution);
        return CIMAssociation.builder()
                .uuid(parser.getUUID(CIMQueryVars.UUID))
                .uri(parser.getURI(CIMQueryVars.URI))
                .label(parser.getLabel(CIMQueryVars.LABEL))
                .multiplicity(parser.getMultiplicity(CIMQueryVars.MULTIPLICITY))
                .associationUsed(parser.getAssociationUsed(CIMQueryVars.ASSOCIATION_USED))
                .comment(parser.getComment(CIMQueryVars.COMMENT))
                .domain(parser.getDomain(CIMQueryVars.DOMAIN_URI, CIMQueryVars.DOMAIN_LABEL))
                .range(parser.getRange(CIMQueryVars.RANGE_URI, CIMQueryVars.RANGE_LABEL))
                .inverseRoleName(parser.getInverseRoleName(CIMQueryVars.INVERSE_ROLE_NAME))
                .build();
    }

    /**
     * Creates a {@link CIMAssociation} from a given query solution. Uses inverse QueryVars to
     * create the association.
     *
     * @param associationQuerySolution The query solution to create the association from.
     * @return The created association.
     */
    public static CIMAssociation createInverseCIMAssociation(
            QuerySolution associationQuerySolution) {
        var parser = new CIMQuerySolutionParser(associationQuerySolution);
        return CIMAssociation.builder()
                .uuid(parser.getUUID(CIMQueryVars.Inverse.UUID))
                .uri(parser.getURI(CIMQueryVars.INVERSE_ROLE_NAME))
                .label(parser.getLabel(CIMQueryVars.Inverse.LABEL))
                .multiplicity(parser.getMultiplicity(CIMQueryVars.Inverse.MULTIPLICITY))
                .associationUsed(parser.getAssociationUsed(CIMQueryVars.Inverse.ASSOCIATION_USED))
                .comment(parser.getComment(CIMQueryVars.Inverse.COMMENT))
                .inverseRoleName(parser.getInverseRoleName(CIMQueryVars.URI))
                .range(parser.getRange(CIMQueryVars.DOMAIN_URI, CIMQueryVars.DOMAIN_LABEL))
                .domain(parser.getDomain(CIMQueryVars.RANGE_URI, CIMQueryVars.RANGE_LABEL))
                .build();
    }

    /**
     * Creates a List of {@link CIMAssociation CIMAssociations} .
     *
     * @param associationResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return a list containing {@link CIMAssociation CIMAssociations}.
     */
    public static List<CIMAssociation> createCIMAssociationList(ResultSet associationResultSet) {
        return createObjectList(associationResultSet, CIMObjectFactory::createCIMAssociation);
    }

    /**
     * Creates a {@link CIMAssociationPair} from a given query solution.
     *
     * @param associationPairQuerySolution The query solution to create the association pair from.
     * @return The created association pair.
     */
    public static CIMAssociationPair createCIMAssociationPair(
            QuerySolution associationPairQuerySolution) {
        var from = createCIMAssociation(associationPairQuerySolution);
        var to = createInverseCIMAssociation(associationPairQuerySolution);
        return new CIMAssociationPair(from, to);
    }

    /**
     * Creates a List of {@link CIMAssociation CIMAssociations} .
     *
     * @param associationPairResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return a list containing {@link CIMAssociation CIMAssociations}.
     */
    public static List<CIMAssociationPair> createCIMAssociationPairList(
            ResultSet associationPairResultSet) {
        Comparator<CIMAssociationPair> byFromLabel =
                Comparator.comparing(pair -> pair.getFrom().getLabel(), SHOWN_LABEL_FIRST);
        return firstPerKey(
                createObjectList(
                        associationPairResultSet, CIMObjectFactory::createCIMAssociationPair),
                pair -> pair.getFrom().getUri(),
                byFromLabel.thenComparing(pair -> pair.getTo().getLabel(), SHOWN_LABEL_FIRST));
    }

    /**
     * Creates a {@link CIMPackage} from a given query solution.
     *
     * @param packageQuerySolution The query solution to create the package from.
     * @return The created package.
     */
    public static CIMPackage createCIMPackage(QuerySolution packageQuerySolution) {
        var parser = new CIMQuerySolutionParser(packageQuerySolution);
        return CIMPackage.builder()
                .uuid(parser.getUUID(CIMQueryVars.UUID))
                .uri(parser.getURI(CIMQueryVars.URI))
                .label(parser.getLabel(CIMQueryVars.LABEL))
                .comment(parser.getComment(CIMQueryVars.COMMENT))
                .belongsToCategory(
                        parser.getBelongsToCategory(
                                CIMQueryVars.PACKAGE_URI,
                                CIMQueryVars.PACKAGE_LABEL,
                                CIMQueryVars.PACKAGE_UUID))
                .build();
    }

    /**
     * Returns one package per IRI with its preferred label.
     *
     * @param packageResultSet {@link ResultSet} with results bound to variables from {@link
     *     CIMQueryVars CIMQueryVars}.
     * @return a list containing {@link CIMPackage CIMPackages}.
     */
    public static List<CIMPackage> createCIMPackageList(ResultSet packageResultSet) {
        return firstPerKey(
                createObjectList(packageResultSet, CIMObjectFactory::createCIMPackage),
                CIMPackage::getUri,
                Comparator.comparing(CIMPackage::getLabel, SHOWN_LABEL_FIRST));
    }

    /**
     * Creates a {@link CIMSStereotype} from a given query solution.
     *
     * @param stereotypeQuerySolution The query solution to create the stereotype from.
     * @return The created stereotype.
     */
    public static CIMSStereotype createCIMSStereotype(QuerySolution stereotypeQuerySolution) {
        var parser = new CIMQuerySolutionParser(stereotypeQuerySolution);
        return new CIMSStereotype(parser.getStereotype(CIMQueryVars.STEREOTYPE).toString());
    }

    /**
     * Creates a List of external {@link CIMPackage CIMPackages} .
     *
     * @param externalPackageResultSet {@link ResultSet} with results bound to {@link
     *     CIMQueryVars#URI}, {@link CIMQueryVars#LABEL}, {@link CIMQueryVars#COMMENT}, {@link
     *     CIMQueryVars#PACKAGE_URI} and {@link CIMQueryVars#PACKAGE_LABEL}.
     * @return a list containing external {@link CIMPackage CIMPackage}.
     */
    public static List<CIMPackage> createExternalCIMPackageList(
            ResultSet externalPackageResultSet) {
        List<CIMPackage> externalPackageObjectList = new ArrayList<>();
        while (externalPackageResultSet.hasNext()) {
            var parser = new CIMQuerySolutionParser(externalPackageResultSet.next());
            var uri = parser.getURI(CIMQueryVars.URI);
            var packageObject =
                    CIMPackage.builder()
                            .uuid(parser.getUUID(CIMQueryVars.UUID))
                            .uri(uri)
                            .label(new RDFSLabel(uri.getSuffix()))
                            .build();
            externalPackageObjectList.add(packageObject);
        }
        return externalPackageObjectList;
    }

    /**
     * Creates a List of {@link CIMSStereotype CIMSStereotypes} .
     *
     * @param stereotypeResultSet {@link ResultSet} with results bound to {@link CIMQueryVars}.
     * @return a list containing {@link CIMSStereotype CIMSStereotypes}.
     */
    public static List<CIMSStereotype> createCIMStereotypeList(ResultSet stereotypeResultSet) {
        return createObjectList(stereotypeResultSet, CIMObjectFactory::createCIMSStereotype);
    }

    /**
     * Creates a map of {@link CIMSStereotype CIMSStereotypes} keyed by the UUID of the subject they
     * belong to. Used to resolve the stereotypes of many subjects from the result of a single
     * query.
     *
     * @param stereotypeResultSet {@link ResultSet} with results bound to {@link CIMQueryVars#UUID}
     *     and {@link CIMQueryVars#STEREOTYPE}.
     * @return a map from subject UUID to its {@link CIMSStereotype CIMSStereotypes}.
     */
    public static Map<UUID, List<CIMSStereotype>> createCIMStereotypeListsByUUID(
            ResultSet stereotypeResultSet) {
        Map<UUID, List<CIMSStereotype>> stereotypesByUUID = new HashMap<>();
        while (stereotypeResultSet.hasNext()) {
            var querySolution = stereotypeResultSet.next();
            var uuid = new CIMQuerySolutionParser(querySolution).getUUID(CIMQueryVars.UUID);
            stereotypesByUUID
                    .computeIfAbsent(uuid, key -> new ArrayList<>())
                    .add(createCIMSStereotype(querySolution));
        }
        return stereotypesByUUID;
    }

    /**
     * Groups the superclasses of a result set by the UUID of the class they belong to. A class may
     * declare several, which is why they are read apart from the class itself. A superclass with
     * labels in several languages has one row per label and is listed once.
     *
     * @param superClassResultSet A result set binding the class UUID and a superclass per row.
     * @return Map from class UUID to its superclasses. Classes without one are absent from the map.
     */
    public static Map<UUID, List<RDFSSubClassOf>> createSuperClassListsByUUID(
            ResultSet superClassResultSet) {
        Map<UUID, List<RDFSSubClassOf>> superClassesByUUID = new HashMap<>();
        while (superClassResultSet.hasNext()) {
            var parser = new CIMQuerySolutionParser(superClassResultSet.next());
            var superClass =
                    parser.getSubClassOf(
                            CIMQueryVars.SUPER_CLASS_URI, CIMQueryVars.SUPER_CLASS_LABEL);
            if (superClass == null) {
                continue;
            }
            var superClasses =
                    superClassesByUUID.computeIfAbsent(
                            parser.getUUID(CIMQueryVars.UUID), key -> new ArrayList<>());
            if (superClasses.stream()
                    .noneMatch(known -> known.getUri().equals(superClass.getUri()))) {
                superClasses.add(superClass);
            }
        }
        return superClassesByUUID;
    }

    /**
     * Creates a {@link CIMEnumEntry} from a query solution.
     *
     * @param enumEntryQuerySolution The query solution to create the enum entry from.
     * @return The created enum entry.
     */
    public static CIMEnumEntry createCIMEnumEntry(QuerySolution enumEntryQuerySolution) {
        var parser = new CIMQuerySolutionParser(enumEntryQuerySolution);
        return CIMEnumEntry.builder()
                .uuid(parser.getUUID(CIMQueryVars.UUID))
                .uri(parser.getURI(CIMQueryVars.URI))
                .type(parser.getType(CIMQueryVars.TYPE_URI, CIMQueryVars.TYPE_LABEL))
                .label(parser.getLabel(CIMQueryVars.LABEL))
                .comment(parser.getComment(CIMQueryVars.COMMENT))
                .stereotype(parser.getStereotype(CIMQueryVars.STEREOTYPE))
                .build();
    }

    /**
     * Creates a List of {@link CIMEnumEntry CIMEnumEntries} with one entry per URI. An entry with
     * several stereotypes, labels or comments spans several rows.
     *
     * @param enumEntriesResultSet {@link ResultSet} with results bound to {@link CIMQueryVars}.
     * @return a list containing {@link CIMEnumEntry CIMEnumEntries}, in the order of the rows.
     */
    public static List<CIMEnumEntry> createCIMEnumEntryList(ResultSet enumEntriesResultSet) {
        return firstPerKey(
                createObjectList(enumEntriesResultSet, CIMObjectFactory::createCIMEnumEntry),
                CIMEnumEntry::getUri,
                Comparator.comparing(CIMEnumEntry::getLabel, SHOWN_LABEL_FIRST));
    }
}
