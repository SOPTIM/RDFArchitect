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

package org.rdfarchitect.models.cim.data.dto.facade;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.rdfarchitect.models.cim.data.dto.relations.CIMSStereotype;
import org.rdfarchitect.models.cim.data.dto.relations.RDFSLabel;
import org.rdfarchitect.models.cim.rdf.resources.CIMS;
import org.rdfarchitect.models.cim.rdf.resources.CIMStereotypes;
import org.rdfarchitect.models.cim.rdf.resources.RDFA;
import org.rdfarchitect.models.cim.relations.model.CIMClassUtils;
import org.rdfarchitect.models.cim.relations.model.CIMResourceUtils;
import org.rdfarchitect.models.cim.relations.model.properties.CIMPropertyUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class CIMClass extends CIMResource implements ICIMClass {

    public CIMClass(String schemaName, Model model, UUID uuid) {
        super(schemaName, model, uuid);
    }

    public CIMClass(String schemaName, Model model, Resource resource) {
        super(schemaName, model, resource);
    }

    public static ICIMClass fromResource(String schemaName, Model model, Resource resource) {
        var inModel = resource.inModel(model);
        if (!inModel.hasProperty(RDFA.uuid) || CIMResourceUtils.isExternalResource(inModel)) {
            return new ExternalCIMClass(schemaName, model, resource);
        }
        return new CIMClass(schemaName, model, resource);
    }

    @Override
    public boolean isExternal() {
        return false;
    }

    @Override
    public RDFSLabel getLabel() {
        if (getUniqueJenaPropertyNode(RDFS.label) == null) {
            return new RDFSLabel(getUri().getSuffix());
        }
        return super.getLabel();
    }

    @Override
    public List<ICIMClass> getSuperClasses() {
        var resources = CIMClassUtils.findDirectSuperClasses(getJenaResource());
        var superClasses = new ArrayList<ICIMClass>();
        for (var res : resources) {
            superClasses.add(fromResource(this.getSchemaName(), this.getModel(), res));
        }
        return superClasses;
    }

    @Override
    public List<ICIMClass> getSubClasses() {
        return subClassesOf(this.getSchemaName(), this.getModel(), this.getJenaResource());
    }

    static List<ICIMClass> subClassesOf(String schemaName, Model model, Resource resource) {
        var subClasses = new ArrayList<ICIMClass>();
        for (var res :
                CIMResourceUtils.sortByUri(
                        model.listSubjectsWithProperty(RDFS.subClassOf, resource).toList())) {
            subClasses.add(fromResource(schemaName, model, res));
        }
        return subClasses;
    }

    @Override
    public ICIMClassCategory getBelongsToCategory() {
        var category = getUniqueJenaProperty(CIMS.belongsToCategory);
        if (category == null) {
            return null;
        }
        return CIMClassCategory.fromResource(getSchemaName(), getModel(), category);
    }

    @Override
    public List<CIMSStereotype> getStereotypes() {
        return getStereotypeList();
    }

    @Override
    public List<ICIMAttribute> getAttributes() {
        var attributes = new ArrayList<ICIMAttribute>();
        for (var property : listDirectProperties()) {
            if (CIMPropertyUtils.isAttribute(property)) {
                attributes.add(new CIMAttribute(getSchemaName(), getModel(), property));
            }
        }
        return attributes;
    }

    @Override
    public List<ICIMAssociation> getAssociations() {
        var associations = new ArrayList<ICIMAssociation>();
        for (var property : listDirectProperties()) {
            if (CIMPropertyUtils.isAssociation(property)) {
                associations.add(new CIMAssociation(getSchemaName(), getModel(), property));
            }
        }
        return associations;
    }

    @Override
    public List<ICIMEnumEntry> getEnumEntries() {
        var jenaResource = getJenaResource();
        if (!jenaResource.hasProperty(CIMS.stereotype, CIMStereotypes.enumeration)) {
            return List.of();
        }
        var entries = new ArrayList<ICIMEnumEntry>();
        for (var entry :
                CIMResourceUtils.sortByUri(
                        getModel().listSubjectsWithProperty(RDF.type, jenaResource).toList())) {
            entries.add(new CIMEnumEntry(getSchemaName(), getModel(), entry));
        }
        return entries;
    }

    private List<Resource> listDirectProperties() {
        return CIMResourceUtils.sortByUri(
                        getModel()
                                .listSubjectsWithProperty(RDFS.domain, getJenaResource())
                                .toList())
                .stream()
                .filter(property -> getModel().contains(property, RDFA.uuid))
                .toList();
    }
}
