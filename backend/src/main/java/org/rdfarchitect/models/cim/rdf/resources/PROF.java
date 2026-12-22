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

package org.rdfarchitect.models.cim.rdf.resources;

import lombok.experimental.UtilityClass;

import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;

/** Terms of the <a href="https://www.w3.org/TR/dx-prof/">Profiles Vocabulary</a>. */
@UtilityClass
public class PROF {

    public final String namespace = "http://www.w3.org/ns/dx/prof/";

    public final Resource profile = ResourceFactory.createResource(namespace + "Profile");

    public final Property hasToken = ResourceFactory.createProperty(namespace + "hasToken");

    public final Property hasResource = ResourceFactory.createProperty(namespace + "hasResource");

    public final Property hasRole = ResourceFactory.createProperty(namespace + "hasRole");

    public final Property hasArtifact = ResourceFactory.createProperty(namespace + "hasArtifact");

    // roles
    public final Resource vocabulary =
            ResourceFactory.createResource(namespace + "role/vocabulary");

    public final Resource constraints =
            ResourceFactory.createResource(namespace + "role/constraints");

    public final Resource validation =
            ResourceFactory.createResource(namespace + "role/validation");
}
