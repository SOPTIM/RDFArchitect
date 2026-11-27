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

package org.rdfarchitect.shacl;

import lombok.experimental.UtilityClass;

import org.apache.jena.datatypes.RDFDatatype;
import org.apache.jena.datatypes.TypeMapper;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.datatypes.xsd.impl.RDFLangString;
import org.apache.jena.vocabulary.XSD;

import java.util.Map;
import java.util.Optional;

@UtilityClass
public class XSDDatatypeMapper {

    /** CIM primitives whose name is not the local name of the datatype they stand for. */
    private static final Map<String, RDFDatatype> CIM_PRIMITIVE_ALIASES =
            Map.of(
                    "MonthDay", XSDDatatype.XSDgMonthDay,
                    "URI", XSDDatatype.XSDanyURI,
                    "IRI", XSDDatatype.XSDanyURI,
                    "StringIRI", XSDDatatype.XSDanyURI,
                    "URL", XSDDatatype.XSDanyURI,
                    "StringFixedLanguage", XSDDatatype.XSDstring,
                    "UUID", XSDDatatype.XSDstring,
                    "Version", XSDDatatype.XSDstring,
                    "LangString", RDFLangString.rdfLangString);

    /**
     * Returns the datatype a CIM primitive stands for. A primitive that neither has an alias nor
     * matches an XSD datatype built into Jena, such as one a profile defines itself, is a string.
     *
     * @param primitiveDatatypeClassLabel the label of the primitive class, such as {@code Float}
     * @return the mapped datatype, or {@code xsd:string} if there is none
     */
    public RDFDatatype classLabelToDatatype(String primitiveDatatypeClassLabel) {
        return findMappedDatatype(primitiveDatatypeClassLabel).orElse(XSDDatatype.XSDstring);
    }

    /**
     * Returns the datatype a CIM primitive is mapped to by an alias or by the name of an XSD
     * datatype built into Jena, compared case-insensitively.
     *
     * @param primitiveDatatypeClassLabel the label of the primitive class
     * @return the mapped datatype, or empty if {@link #classLabelToDatatype} falls back to {@code
     *     xsd:string}
     */
    Optional<RDFDatatype> findMappedDatatype(String primitiveDatatypeClassLabel) {
        var alias = CIM_PRIMITIVE_ALIASES.get(primitiveDatatypeClassLabel);
        if (alias != null) {
            return Optional.of(alias);
        }
        var xsdUri = XSD.getURI() + primitiveDatatypeClassLabel;
        var typeListIterator = TypeMapper.getInstance().listTypes();
        while (typeListIterator.hasNext()) {
            var dt = typeListIterator.next();
            // Skips the datatypes Jena registers on the fly for unknown datatype IRIs.
            if (dt instanceof XSDDatatype && dt.getURI().equalsIgnoreCase(xsdUri)) {
                return Optional.of(dt);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the datatype for writing a value that has no language tag, such as a default value.
     * {@code rdf:langString} requires a language tag, so it is replaced by {@code xsd:string}; any
     * other datatype is returned unchanged.
     *
     * @param datatype the datatype of the attribute
     * @return the datatype to type the value with
     */
    public RDFDatatype datatypeForUntaggedValue(RDFDatatype datatype) {
        return datatype == RDFLangString.rdfLangString ? XSDDatatype.XSDstring : datatype;
    }
}
