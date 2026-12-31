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

package org.rdfarchitect.api.dto;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;
import org.rdfarchitect.api.dto.association.AssociationPairMapper;
import org.rdfarchitect.api.dto.attributes.AttributeMapper;
import org.rdfarchitect.api.dto.enumentries.EnumEntryMapper;
import org.rdfarchitect.api.dto.packages.PackageMapper;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSSubClassOf;
import org.rdfarchitect.models.cim.data.dto.relations.uri.URI;
import org.rdfarchitect.models.cim.umladapted.data.CIMClassUMLAdapted;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Mapper(
        componentModel = "spring",
        uses = {
            AttributeMapper.class,
            EnumEntryMapper.class,
            AssociationPairMapper.class,
            PackageMapper.class,
            MappingUtils.class
        })
public interface ClassUMLAdaptedMapper {

    ClassUMLAdaptedMapper INSTANCE = Mappers.getMapper(ClassUMLAdaptedMapper.class);

    @Mapping(target = "iri", source = "uri")
    @Mapping(target = "prefix", source = "uri.prefix")
    @Mapping(target = "label", source = "label.value")
    @Mapping(target = "comment", source = "comment.value")
    @Mapping(target = "superClass", source = "superClasses")
    @Mapping(target = "furtherSuperClasses", source = "superClasses")
    ClassUMLAdaptedDTO toDTO(CIMClassUMLAdapted cimClassUMLAdapted);

    List<ClassUMLAdaptedDTO> toDTOList(List<CIMClassUMLAdapted> cimClassList);

    @Mapping(target = "uri", source = ".")
    @Mapping(target = "schemaName", ignore = true)
    @Mapping(target = "superClasses", source = ".")
    CIMClassUMLAdapted toCIMObject(ClassUMLAdaptedDTO dto);

    List<CIMClassUMLAdapted> toCIMObjectList(List<ClassUMLAdaptedDTO> dtoList);

    /**
     * Maps the first superclass, which the DTO nests to carry a single lineage.
     *
     * @param superClasses the direct superclasses of a class
     * @return the first superclass, or {@code null} if there is none
     */
    default ClassUMLAdaptedDTO mapSuperClass(List<RDFSSubClassOf> superClasses) {
        if (superClasses == null || superClasses.isEmpty()) {
            return null;
        }
        var superClass = superClasses.getFirst();
        return ClassUMLAdaptedDTO.builder()
                .iri(superClass.getUri().toString())
                .prefix(superClass.getUri().getPrefix())
                .label(superClass.getUri().getSuffix())
                .build();
    }

    /**
     * Maps the superclasses that {@link #mapSuperClass} leaves out.
     *
     * @param superClasses the direct superclasses of a class
     * @return all superclasses except the first one
     */
    default List<SuperClassDTO> mapFurtherSuperClasses(List<RDFSSubClassOf> superClasses) {
        if (superClasses == null) {
            return List.of();
        }
        return superClasses.stream()
                .skip(1)
                .map(RDFSSubClassOf::getUri)
                .map(uri -> new SuperClassDTO(uri.getPrefix(), uri.getSuffix()))
                .toList();
    }

    default URI buildURI(ClassUMLAdaptedDTO dto) {
        return new URI(dto.getPrefix() + dto.getLabel());
    }

    /**
     * Collects all superclasses a DTO names.
     *
     * @param dto the class
     * @return the superclass and the further superclasses, each once
     */
    default List<RDFSSubClassOf> buildSuperClasses(ClassUMLAdaptedDTO dto) {
        var superClasses = new LinkedHashMap<URI, RDFSSubClassOf>();
        if (dto.getSuperClass() != null) {
            var superClass = dto.getSuperClass();
            addSuperClass(superClasses, superClass.getPrefix(), superClass.getLabel());
        }
        if (dto.getFurtherSuperClasses() != null) {
            for (var superClass : dto.getFurtherSuperClasses()) {
                addSuperClass(superClasses, superClass.getPrefix(), superClass.getLabel());
            }
        }
        return List.copyOf(superClasses.values());
    }

    private static void addSuperClass(
            Map<URI, RDFSSubClassOf> superClasses, String prefix, String label) {
        var uri = new URI(prefix + label);
        superClasses.putIfAbsent(uri, new RDFSSubClassOf(uri, new RDFSLabel(label, "en")));
    }
}
