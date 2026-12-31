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

package org.rdfarchitect.services.rendering.svelteflow;

import org.rdfarchitect.api.dto.dl.RenderingLayoutData;
import org.rdfarchitect.api.dto.rendering.RenderingDataDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.SvelteFlowDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.AssociationDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.AttributeDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.EdgeDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.EdgeDataDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.EnumEntryDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.NodeDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.NodeDataDTO;
import org.rdfarchitect.api.dto.rendering.svelteflow.sub.SuperClassDTO;
import org.rdfarchitect.dl.data.dto.DiagramObjectPoint;
import org.rdfarchitect.dl.data.dto.relations.DiagramObjectStyle;
import org.rdfarchitect.dl.data.dto.relations.EdgeKey;
import org.rdfarchitect.dl.data.dto.relations.XYZPosition;
import org.rdfarchitect.models.cim.data.dto.facade.ICIMAssociation;
import org.rdfarchitect.models.cim.data.dto.facade.ICIMClass;
import org.rdfarchitect.models.cim.data.dto.facade.ICIMModelReader;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSAssociationUsed;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSMultiplicity;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rendering.GraphFilter;
import org.rdfarchitect.services.diagrams.CrossProfileUtils;
import org.rdfarchitect.services.rendering.CIMProfileModel;
import org.rdfarchitect.services.rendering.DiagramClassSelection;
import org.rdfarchitect.services.rendering.RenderCIMFacadeCollectionUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Converts a {@link ICIMModelReader} to a DTO Record that contains two JSON arrays with nodes and
 * edges used to render a UML diagram using the JavaScript library SvelteFlow.
 */
@Service
@ConditionalOnProperty(
        name = "rendering.renderer",
        havingValue = "svelteflow",
        matchIfMissing = true)
public class RenderCIMFacadeCollectionSvelteFlowService
        implements RenderCIMFacadeCollectionUseCase {

    // CONSTANTS FOR SVELTEFLOW CUSTOM NODE/EDGE TYPES
    private static final String CLASS_NODE_TYPE = "class";
    private static final String INHERITANCE_EDGE_TYPE = "inheritance";
    private static final String ASSOCIATION_EDGE_TYPE = "association";

    private static final Comparator<AttributeDTO> MERGED_ATTRIBUTE_ORDER =
            Comparator.comparing(
                            AttributeDTO::getSchemaName,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(attribute -> attribute.getLabel().toLowerCase(Locale.ROOT));

    private static final Comparator<EnumEntryDTO> MERGED_ENUM_ENTRY_ORDER =
            Comparator.comparing(
                            EnumEntryDTO::getSchemaName,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(entry -> entry.getLabel().toLowerCase(Locale.ROOT));

    @Override
    public RenderingDataDTO renderUML(
            ICIMModelReader cimModel,
            GraphFilter filter,
            RenderingLayoutData layoutData,
            List<CIMProfileModel> otherProfiles,
            String primaryColor,
            String primaryKeyword) {
        var selection = DiagramClassSelection.select(cimModel, filter);
        if (selection.classes().isEmpty()) {
            return createEmptyDiagram();
        }

        var renderContext =
                new RenderContext(
                        new ArrayList<>(selection.classes().values()),
                        selection.classes().values().stream()
                                .map(ICIMClass::getUuid)
                                .collect(Collectors.toSet()),
                        selection.outsidePackageUris(),
                        filter,
                        layoutData,
                        cimModel.getSchemaName(),
                        primaryColor,
                        primaryKeyword,
                        buildProfileLookups(filter, otherProfiles));

        var nodes = assembleNodeDTOList(renderContext);
        var edges = assembleEdgeDTOList(renderContext);

        return SvelteFlowDTO.builder().nodes(nodes).edges(edges).build();
    }

    private List<ProfileLookup> buildProfileLookups(
            GraphFilter filter, List<CIMProfileModel> otherProfiles) {
        if (!filter.isIncludePropertiesFromOtherProfiles() || otherProfiles == null) {
            return List.of();
        }
        var lookups = new ArrayList<ProfileLookup>();
        for (var profile : otherProfiles) {
            var classByUri = new LinkedHashMap<String, ICIMClass>();
            for (var cimClass : profile.model().getCIMClasses()) {
                classByUri.putIfAbsent(cimClass.getUri().toString(), cimClass);
            }
            lookups.add(
                    new ProfileLookup(
                            profile.schemaName(), profile.keyword(), profile.color(), classByUri));
        }
        return lookups;
    }

    @Override
    public RenderingDataDTO renderMergedUML(
            List<CIMProfileModel> profiles,
            RenderingLayoutData layoutData,
            Set<String> renderedClassUris) {
        var mergedClasses = mergeClassesByUri(profiles);
        var renderedClasses = restrictToRenderedUris(mergedClasses, renderedClassUris);
        if (renderedClasses.isEmpty()) {
            return createEmptyDiagram();
        }

        var nodes = new ArrayList<NodeDTO>();
        for (var merged : renderedClasses.values()) {
            nodes.add(assembleMergedNode(merged, mergedClasses, layoutData));
        }
        var edges = assembleMergedEdges(renderedClasses, layoutData);

        return SvelteFlowDTO.builder().nodes(nodes).edges(edges).build();
    }

    private Map<String, MergedFacadeClass> restrictToRenderedUris(
            Map<String, MergedFacadeClass> mergedClasses, Set<String> renderedClassUris) {
        if (renderedClassUris == null) {
            return mergedClasses;
        }
        var rendered = new LinkedHashMap<String, MergedFacadeClass>();
        for (var classUri : renderedClassUris) {
            var merged = mergedClasses.get(classUri);
            if (merged != null) {
                rendered.put(classUri, merged);
            }
        }
        return rendered;
    }

    private Map<String, MergedFacadeClass> mergeClassesByUri(List<CIMProfileModel> profiles) {
        var merged = new LinkedHashMap<String, MergedFacadeClass>();
        if (profiles == null) {
            return merged;
        }
        for (var profile : profiles) {
            for (var cimClass : profile.model().getCIMClasses()) {
                var key = cimClass.getUri().toString();
                var entry =
                        merged.computeIfAbsent(
                                key,
                                classUri ->
                                        new MergedFacadeClass(
                                                classUri,
                                                cimClass.getLabel().getValue(),
                                                CrossProfileUtils.mergedUuid(classUri),
                                                new ArrayList<>()));
                entry.sources()
                        .add(
                                new MergedSource(
                                        profile.schemaName(),
                                        profile.keyword(),
                                        profile.color(),
                                        cimClass));
            }
        }
        return merged;
    }

    /**
     * Whether a class has no position of its own in the diagram yet. A class without a point, or
     * with its point at (0, 0), has none: classes are added to a diagram at (0, 0) until the editor
     * places them.
     */
    private static boolean needsLayout(DiagramObjectPoint classPoint) {
        if (classPoint == null || classPoint.getPosition() == null) {
            return true;
        }
        return classPoint.getPosition().getX() == 0 && classPoint.getPosition().getY() == 0;
    }

    /** Whether an edge is new in the diagram and was never laid out. */
    private static boolean needsLayout(RenderingLayoutData layoutData, EdgeKey edge) {
        return layoutData != null
                && layoutData.getEdgesNeedingLayout() != null
                && layoutData.getEdgesNeedingLayout().contains(edge);
    }

    private NodeDTO assembleMergedNode(
            MergedFacadeClass merged,
            Map<String, MergedFacadeClass> allClasses,
            RenderingLayoutData layoutData) {
        var dop =
                layoutData != null && layoutData.getClassLayoutingData() != null
                        ? layoutData.getClassLayoutingData().get(merged.uuid())
                        : null;
        var positionDTO = dop != null ? dop.getPosition() : new XYZPosition(0, 0, 0);

        var nodeDataDTO =
                NodeDataDTO.builder()
                        .schemaName(merged.sources().getFirst().schemaName())
                        .label(merged.label())
                        .needsLayout(needsLayout(dop))
                        .belongsToCategory(null)
                        .stereotypes(mergedStereotypes(merged))
                        .attributes(mergedAttributes(merged))
                        .enumEntries(mergedEnumEntries(merged))
                        .superClasses(mergedSuperClasses(merged, allClasses))
                        .build();

        return NodeDTO.builder()
                .id(merged.uuid())
                .type(CLASS_NODE_TYPE)
                .position(positionDTO)
                .data(nodeDataDTO)
                .build();
    }

    private List<String> mergedStereotypes(MergedFacadeClass merged) {
        var union = new ArrayList<CIMSStereotype>();
        for (var source : merged.sources()) {
            for (var stereotype : source.cimClass().getStereotypes()) {
                if (!union.contains(stereotype)) {
                    union.add(stereotype);
                }
            }
        }
        return stereotypesToRender(union);
    }

    private List<AttributeDTO> mergedAttributes(MergedFacadeClass merged) {
        var attributes = new ArrayList<AttributeDTO>();
        for (var source : merged.sources()) {
            addAttributeDTOs(
                    attributes,
                    source.cimClass(),
                    source.schemaName(),
                    source.keyword(),
                    source.color());
        }
        attributes.sort(MERGED_ATTRIBUTE_ORDER);
        return attributes;
    }

    private List<EnumEntryDTO> mergedEnumEntries(MergedFacadeClass merged) {
        var enumEntries = new ArrayList<EnumEntryDTO>();
        for (var source : merged.sources()) {
            addEnumEntryDTOs(
                    enumEntries,
                    source.cimClass(),
                    source.schemaName(),
                    source.keyword(),
                    source.color());
        }
        enumEntries.sort(MERGED_ENUM_ENTRY_ORDER);
        return enumEntries;
    }

    private List<SuperClassDTO> mergedSuperClasses(
            MergedFacadeClass merged, Map<String, MergedFacadeClass> allClasses) {
        var superClassDTOs = new ArrayList<SuperClassDTO>();
        var visited = new HashSet<String>();
        visited.add(merged.uri());

        var queue = new ArrayDeque<>(collectSuperClassRefs(merged));
        while (!queue.isEmpty()) {
            var ref = queue.poll();
            if (!visited.add(ref.uri())) {
                continue;
            }
            var resolved = allClasses.get(ref.uri());
            if (resolved != null) {
                superClassDTOs.add(
                        SuperClassDTO.builder()
                                .uuid(resolved.uuid())
                                .label(resolved.label())
                                .attributes(mergedAttributes(resolved))
                                .enumEntries(mergedEnumEntries(resolved))
                                .build());
                queue.addAll(collectSuperClassRefs(resolved));
            } else {
                superClassDTOs.add(
                        SuperClassDTO.builder()
                                .label(ref.label())
                                .attributes(List.of())
                                .enumEntries(List.of())
                                .build());
            }
        }
        return superClassDTOs;
    }

    private List<SuperClassRef> collectSuperClassRefs(MergedFacadeClass merged) {
        var refs = new LinkedHashMap<String, SuperClassRef>();
        for (var source : merged.sources()) {
            for (var superClass : source.cimClass().getSuperClasses()) {
                refs.putIfAbsent(
                        superClass.getUri().toString(),
                        new SuperClassRef(
                                superClass.getUri().toString(), superClass.getLabel().getValue()));
            }
        }
        return new ArrayList<>(refs.values());
    }

    /**
     * Assembles the inheritance and association edges between the merged classes, with the points
     * stored for them in the diagram under their merged UUIDs.
     */
    private List<EdgeDTO> assembleMergedEdges(
            Map<String, MergedFacadeClass> mergedClasses, RenderingLayoutData layoutData) {
        var edges = new ArrayList<EdgeDTO>();
        edges.addAll(assembleMergedInheritanceEdges(mergedClasses, layoutData));
        edges.addAll(assembleMergedAssociationEdges(mergedClasses, layoutData));
        return edges;
    }

    private List<EdgeDTO> assembleMergedInheritanceEdges(
            Map<String, MergedFacadeClass> mergedClasses, RenderingLayoutData layoutData) {
        var edges = new ArrayList<EdgeDTO>();
        for (var merged : mergedClasses.values()) {
            for (var ref : collectSuperClassRefs(merged)) {
                var superClass = mergedClasses.get(ref.uri());
                if (superClass == null) {
                    continue;
                }
                edges.add(
                        EdgeDTO.builder()
                                .id(UUID.randomUUID().toString())
                                .type(INHERITANCE_EDGE_TYPE)
                                .source(merged.uuid())
                                .target(superClass.uuid())
                                .data(
                                        EdgeDataDTO.builder()
                                                .sourceObject(merged.uuid())
                                                .targetObject(superClass.uuid())
                                                .needsLayout(
                                                        needsLayout(
                                                                layoutData,
                                                                EdgeKey.inheritance(
                                                                        merged.uuid(),
                                                                        superClass.uuid())))
                                                .edgePoints(
                                                        SvelteFlowEdgePoints.forEdge(
                                                                layoutData,
                                                                DiagramObjectStyle.INHERITANCE,
                                                                merged.uuid(),
                                                                superClass.uuid(),
                                                                merged.uuid(),
                                                                superClass.uuid()))
                                                .build())
                                .build());
            }
        }
        return edges;
    }

    private List<EdgeDTO> assembleMergedAssociationEdges(
            Map<String, MergedFacadeClass> mergedClasses, RenderingLayoutData layoutData) {
        var edges = new ArrayList<EdgeDTO>();
        var handledAssociationUris = new HashSet<String>();
        for (var merged : mergedClasses.values()) {
            for (var source : merged.sources()) {
                for (var association : source.cimClass().getAssociations()) {
                    if (handledAssociationUris.contains(association.getUri().toString())
                            || !association.isRenderable()) {
                        continue;
                    }
                    var range = association.getRange();
                    var target = mergedClasses.get(range.getUri().toString());
                    if (target == null) {
                        continue;
                    }
                    var inverse = association.getInverseAssociation();
                    // Several associations can name the same inverse. Only one edge shows it, as
                    // labels are identified by their association end.
                    var showsInverse = handledAssociationUris.add(inverse.getUri().toString());
                    handledAssociationUris.add(association.getUri().toString());
                    var labels =
                            SvelteFlowLabels.forAssociation(
                                    showsInverse
                                            ? associationEnd(
                                                    CrossProfileUtils.mergedUuid(
                                                            inverse.getUri().toString()),
                                                    inverse)
                                            : null,
                                    associationEnd(
                                            CrossProfileUtils.mergedUuid(
                                                    association.getUri().toString()),
                                            association),
                                    layoutData);

                    var sourceObject =
                            CrossProfileUtils.mergedUuid(association.getUri().toString());
                    var targetObject = CrossProfileUtils.mergedUuid(inverse.getUri().toString());
                    var edgeData =
                            EdgeDataDTO.builder()
                                    .sourceObject(sourceObject)
                                    .targetObject(targetObject)
                                    .sourceMultiplicityLabel(labels.sourceMultiplicityLabel())
                                    .targetMultiplicityLabel(labels.targetMultiplicityLabel())
                                    .sourceAssociationLabel(labels.sourceAssociationLabel())
                                    .targetAssociationLabel(labels.targetAssociationLabel())
                                    .useToAssociation(
                                            getAssociationUsedValue(
                                                    association.getAssociationUsed()))
                                    .useFromAssociation(
                                            showsInverse
                                                    && getAssociationUsedValue(
                                                            inverse.getAssociationUsed()))
                                    .schemaName(source.schemaName())
                                    .graphKeyword(source.keyword())
                                    .color(source.color())
                                    .needsLayout(
                                            needsLayout(
                                                    layoutData,
                                                    EdgeKey.association(
                                                            sourceObject, targetObject)))
                                    .edgePoints(
                                            SvelteFlowEdgePoints.forEdge(
                                                    layoutData,
                                                    DiagramObjectStyle.ASSOCIATION,
                                                    sourceObject,
                                                    targetObject,
                                                    merged.uuid(),
                                                    target.uuid()))
                                    .build();
                    edges.add(
                            EdgeDTO.builder()
                                    .id(UUID.randomUUID().toString())
                                    .type(ASSOCIATION_EDGE_TYPE)
                                    .source(merged.uuid())
                                    .target(target.uuid())
                                    .data(edgeData)
                                    .build());
                }
            }
        }
        return edges;
    }

    private SvelteFlowDTO createEmptyDiagram() {
        return SvelteFlowDTO.builder().nodes(List.of()).edges(List.of()).build();
    }

    private List<NodeDTO> assembleNodeDTOList(RenderContext renderContext) {
        List<NodeDTO> nodeDTOs = new ArrayList<>();
        for (var cimClass : renderContext.classes()) {
            nodeDTOs.add(assembleNodeDTO(renderContext, cimClass));
        }
        return nodeDTOs;
    }

    private NodeDTO assembleNodeDTO(RenderContext renderContext, ICIMClass cimClass) {
        var dop =
                renderContext.layoutingData() != null
                        ? renderContext
                                .layoutingData()
                                .getClassLayoutingData()
                                .get(cimClass.getUuid())
                        : null;

        var positionDTO = dop != null ? dop.getPosition() : new XYZPosition(0, 0, 0);

        var nodeDataDTO =
                NodeDataDTO.builder()
                        .schemaName(cimClass.getSchemaName())
                        .label(cimClass.getLabel().getValue())
                        .external(cimClass.isExternal())
                        .outsidePackage(
                                renderContext
                                        .outsidePackageUris()
                                        .contains(cimClass.getUri().toString()))
                        .needsLayout(needsLayout(dop))
                        .belongsToCategory(
                                cimClass.getBelongsToCategory() != null
                                        ? cimClass.getBelongsToCategory().getLabel().getValue()
                                        : null)
                        .stereotypes(getClassStereotypes(cimClass))
                        .attributes(getClassAttributes(renderContext, cimClass))
                        .associations(getClassAssociations(renderContext, cimClass))
                        .enumEntries(getClassEnumEntries(renderContext, cimClass))
                        .superClasses(getClassSuperClasses(renderContext, cimClass))
                        .build();

        return NodeDTO.builder()
                .id(cimClass.getUuid())
                .type(CLASS_NODE_TYPE)
                .position(positionDTO)
                .data(nodeDataDTO)
                .build();
    }

    /**
     * Collects the properties of a class, and, while merging is enabled, those the other profiles
     * define for the same class, each tagged with the profile it comes from.
     */
    private <T> List<T> collectProperties(
            RenderContext renderContext, ICIMClass cimClass, PropertyCollector<T> collector) {
        List<T> properties = new ArrayList<>();
        if (!renderContext.filter().isIncludePropertiesFromOtherProfiles()) {
            collector.collect(properties, cimClass, null, null, null);
            return properties;
        }

        collector.collect(
                properties,
                cimClass,
                renderContext.primarySchemaName(),
                renderContext.primaryKeyword(),
                renderContext.primaryColor());

        for (var profile : renderContext.otherProfiles()) {
            var match = profile.classByUri().get(cimClass.getUri().toString());
            if (match == null) {
                continue;
            }
            collector.collect(
                    properties, match, profile.schemaName(), profile.keyword(), profile.color());
        }
        return properties;
    }

    private List<AttributeDTO> getClassAttributes(RenderContext renderContext, ICIMClass cimClass) {
        if (!renderContext.filter().isIncludeAttributes()) {
            return List.of();
        }
        return collectProperties(renderContext, cimClass, this::addAttributeDTOs);
    }

    private void addAttributeDTOs(
            List<AttributeDTO> target,
            ICIMClass cimClass,
            String schemaName,
            String keyword,
            String color) {
        for (var cimAttribute : cimClass.getAttributes()) {
            if (!cimAttribute.isRenderable()) {
                continue;
            }
            target.add(
                    AttributeDTO.builder()
                            .uuid(cimAttribute.getUuid())
                            .label(cimAttribute.getLabel().getValue())
                            .type(cimAttribute.getDataType().getLabel().getValue())
                            .multiplicity(extractMultiplicityString(cimAttribute.getMultiplicity()))
                            .schemaName(schemaName)
                            .graphKeyword(keyword)
                            .color(color)
                            .build());
        }
    }

    /**
     * The association ends of a class rendered as text inside its node. This is independent of
     * {@link GraphFilter#isIncludeAssociations()}, which controls whether the associations are
     * drawn as edges.
     */
    private List<AssociationDTO> getClassAssociations(
            RenderContext renderContext, ICIMClass cimClass) {
        return collectProperties(renderContext, cimClass, this::addAssociationDTOs);
    }

    private void addAssociationDTOs(
            List<AssociationDTO> target,
            ICIMClass cimClass,
            String schemaName,
            String keyword,
            String color) {
        for (var cimAssociation : cimClass.getAssociations()) {
            if (!cimAssociation.isRenderable()) {
                continue;
            }
            var label = cimAssociation.getLabelOrNull();
            target.add(
                    AssociationDTO.builder()
                            .uuid(cimAssociation.getUuid())
                            .label(label == null ? null : label.getValue())
                            .rangeLabel(cimAssociation.getRange().getLabel().getValue())
                            .multiplicity(
                                    extractMultiplicityString(cimAssociation.getMultiplicity()))
                            .schemaName(schemaName)
                            .graphKeyword(keyword)
                            .color(color)
                            .build());
        }
    }

    private List<String> getClassStereotypes(ICIMClass cimClass) {
        return stereotypesToRender(cimClass.getStereotypes());
    }

    private List<String> stereotypesToRender(List<CIMSStereotype> stereotypes) {
        var stereotypesToRender = new ArrayList<String>();

        if (CollectionUtils.isEmpty(stereotypes)
                || !stereotypes.contains(new CIMSStereotype(CIMStereotypes.concrete.toString()))) {
            stereotypesToRender.add("abstract");
        }

        for (var stereotype : stereotypes) {
            if (!stereotype.toString().equals(CIMStereotypes.concrete.toString())) {
                String stereotypeToAdd = stereotype.toString();
                if (stereotype.toString().equals(CIMStereotypes.enumeration.toString())) {
                    stereotypeToAdd = CIMStereotypes.enumeration.getLocalName();
                }
                stereotypesToRender.add(stereotypeToAdd);
            }
        }

        stereotypesToRender.sort(String::compareTo);

        return stereotypesToRender;
    }

    private List<EnumEntryDTO> getClassEnumEntries(
            RenderContext renderContext, ICIMClass cimClass) {
        if (!renderContext.filter().isIncludeEnumEntries()) {
            return List.of();
        }
        return collectProperties(renderContext, cimClass, this::addEnumEntryDTOs);
    }

    private void addEnumEntryDTOs(
            List<EnumEntryDTO> target,
            ICIMClass cimClass,
            String schemaName,
            String keyword,
            String color) {
        for (var cimEnumEntry : cimClass.getEnumEntries()) {
            target.add(
                    EnumEntryDTO.builder()
                            .uuid(cimEnumEntry.getUuid())
                            .label(cimEnumEntry.getLabel().getValue())
                            .schemaName(schemaName)
                            .graphKeyword(keyword)
                            .color(color)
                            .build());
        }
    }

    private List<SuperClassDTO> getClassSuperClasses(
            RenderContext renderContext, ICIMClass cimClass) {
        var superClassDTOs = new ArrayList<SuperClassDTO>();
        var visitedUris = new HashSet<String>();
        visitedUris.add(cimClass.getUri().toString());

        var queue = new ArrayDeque<>(cimClass.getSuperClasses());
        while (!queue.isEmpty()) {
            var superClass = queue.poll();
            if (!visitedUris.add(superClass.getUri().toString())) {
                continue;
            }
            superClassDTOs.add(
                    SuperClassDTO.builder()
                            .uuid(superClass.getUuid())
                            .label(superClass.getLabel().getValue())
                            .attributes(getClassAttributes(renderContext, superClass))
                            .associations(getClassAssociations(renderContext, superClass))
                            .enumEntries(getClassEnumEntries(renderContext, superClass))
                            .build());
            queue.addAll(superClass.getSuperClasses());
        }

        return superClassDTOs;
    }

    /**
     * Assembles the inheritance and association edges between the rendered classes, with the points
     * stored for them in the diagram, see {@link SvelteFlowEdgePoints}.
     */
    private List<EdgeDTO> assembleEdgeDTOList(RenderContext renderContext) {
        List<EdgeDTO> edgeDTOList = new ArrayList<>();
        edgeDTOList.addAll(assembleInheritanceEdgeDTOList(renderContext));
        edgeDTOList.addAll(assembleAssociationEdgeDTOList(renderContext));
        return edgeDTOList;
    }

    private List<EdgeDTO> assembleInheritanceEdgeDTOList(RenderContext renderContext) {
        if (!renderContext.filter().isIncludeInheritance()) {
            return List.of();
        }

        List<EdgeDTO> inheritanceEdgeDTOList = new ArrayList<>();
        for (var cimClass : renderContext.classes()) {
            for (var superClass : cimClass.getSuperClasses()) {
                if (superClass.getUuid() == null
                        || !renderContext.nodeUUIDs().contains(superClass.getUuid())) {
                    continue;
                }
                inheritanceEdgeDTOList.add(
                        EdgeDTO.builder()
                                .id(UUID.randomUUID().toString())
                                .type(INHERITANCE_EDGE_TYPE)
                                .source(cimClass.getUuid())
                                .target(superClass.getUuid())
                                .data(
                                        EdgeDataDTO.builder()
                                                .sourceObject(cimClass.getUuid())
                                                .targetObject(superClass.getUuid())
                                                .needsLayout(
                                                        needsLayout(
                                                                renderContext.layoutingData(),
                                                                EdgeKey.inheritance(
                                                                        cimClass.getUuid(),
                                                                        superClass.getUuid())))
                                                .edgePoints(
                                                        SvelteFlowEdgePoints.forEdge(
                                                                renderContext.layoutingData(),
                                                                DiagramObjectStyle.INHERITANCE,
                                                                cimClass.getUuid(),
                                                                superClass.getUuid(),
                                                                cimClass.getUuid(),
                                                                superClass.getUuid()))
                                                .build())
                                .build());
            }
        }
        return inheritanceEdgeDTOList;
    }

    private List<EdgeDTO> assembleAssociationEdgeDTOList(RenderContext renderContext) {
        if (!renderContext.filter().isIncludeAssociations()) {
            return List.of();
        }

        List<EdgeDTO> associationEdgeDTOList = new ArrayList<>();
        var handledAssociationUris = new HashSet<String>();
        for (var cimClass : renderContext.classes()) {
            for (var from : cimClass.getAssociations()) {
                if (handledAssociationUris.contains(from.getUri().toString())
                        || !from.isRenderable()) {
                    continue;
                }
                var rangeUUID = from.getRange().getUuid();
                if (rangeUUID == null || !renderContext.nodeUUIDs().contains(rangeUUID)) {
                    continue;
                }
                var to = from.getInverseAssociation();
                var showsInverse = handledAssociationUris.add(to.getUri().toString());
                handledAssociationUris.add(from.getUri().toString());

                associationEdgeDTOList.add(
                        assembleAssociationEdgeDTO(
                                renderContext, cimClass, from, to, showsInverse));
            }
        }
        return associationEdgeDTOList;
    }

    private EdgeDTO assembleAssociationEdgeDTO(
            RenderContext renderContext,
            ICIMClass sourceClass,
            ICIMAssociation from,
            ICIMAssociation to,
            boolean showsInverse) {
        var layoutData = renderContext.layoutingData();
        var labels =
                SvelteFlowLabels.forAssociation(
                        showsInverse ? associationEnd(to.getUuid(), to) : null,
                        associationEnd(from.getUuid(), from),
                        layoutData);
        var edgeDataDTO =
                EdgeDataDTO.builder()
                        .sourceObject(from.getUuid())
                        .targetObject(to.getUuid())
                        .sourceMultiplicityLabel(labels.sourceMultiplicityLabel())
                        .targetMultiplicityLabel(labels.targetMultiplicityLabel())
                        .sourceAssociationLabel(labels.sourceAssociationLabel())
                        .targetAssociationLabel(labels.targetAssociationLabel())
                        .useToAssociation(getAssociationUsedValue(from.getAssociationUsed()))
                        .useFromAssociation(
                                showsInverse && getAssociationUsedValue(to.getAssociationUsed()))
                        .needsLayout(
                                needsLayout(
                                        layoutData,
                                        EdgeKey.association(from.getUuid(), to.getUuid())))
                        .edgePoints(
                                SvelteFlowEdgePoints.forEdge(
                                        layoutData,
                                        DiagramObjectStyle.ASSOCIATION,
                                        from.getUuid(),
                                        to.getUuid(),
                                        sourceClass.getUuid(),
                                        from.getRange().getUuid()))
                        .build();

        return EdgeDTO.builder()
                .id(UUID.randomUUID().toString())
                .type(ASSOCIATION_EDGE_TYPE)
                .source(sourceClass.getUuid())
                .target(from.getRange().getUuid())
                .data(edgeDataDTO)
                .build();
    }

    /**
     * The labels of one association end, which are drawn at the class the association points to.
     * The label is read leniently, because an association end without one is still rendered, just
     * without its label.
     *
     * @param uuid the UUID the labels of this end are stored under, which is the merged UUID in a
     *     merged diagram rather than the UUID of the association end itself
     * @param association the association end
     * @return the end together with the texts of its labels
     */
    private SvelteFlowLabels.AssociationEnd associationEnd(UUID uuid, ICIMAssociation association) {
        var label = association.getLabelOrNull();
        return new SvelteFlowLabels.AssociationEnd(
                uuid,
                association.getUuid(),
                extractMultiplicityString(association.getMultiplicity()),
                label == null ? null : label.getValue());
    }

    private String extractMultiplicityString(CIMSMultiplicity multiplicity) {
        return multiplicity.getUri().getSuffix().replace("M:", "");
    }

    private boolean getAssociationUsedValue(CIMSAssociationUsed associationUsed) {
        var associationUsedValue = associationUsed.toString();
        return switch (associationUsedValue) {
            case "Yes" -> true;
            case "No" -> false;
            default ->
                    throw new IllegalArgumentException(
                            "Unexpected associationUsed value: " + associationUsedValue);
        };
    }

    /** Adds the properties of one class to the list rendered inside a class node. */
    @FunctionalInterface
    private interface PropertyCollector<T> {

        void collect(
                List<T> target,
                ICIMClass cimClass,
                String schemaName,
                String keyword,
                String color);
    }

    private record RenderContext(
            List<ICIMClass> classes,
            Set<UUID> nodeUUIDs,
            Set<String> outsidePackageUris,
            GraphFilter filter,
            RenderingLayoutData layoutingData,
            String primarySchemaName,
            String primaryColor,
            String primaryKeyword,
            List<ProfileLookup> otherProfiles) {}

    private record ProfileLookup(
            String schemaName, String keyword, String color, Map<String, ICIMClass> classByUri) {}

    private record MergedFacadeClass(
            String uri, String label, UUID uuid, List<MergedSource> sources) {}

    private record MergedSource(
            String schemaName, String keyword, String color, ICIMClass cimClass) {}

    private record SuperClassRef(String uri, String label) {}
}
