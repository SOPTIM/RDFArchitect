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

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.jena.datatypes.TypeMapper;
import org.apache.jena.sys.JenaSystem;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.XSD;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class XSDDatatypeMapperTest {

    private static final String JENA_REGISTERED_ON_THE_FLY = XSD.getURI() + "currency";

    @BeforeAll
    static void registerDatatypeOnTheFly() {
        JenaSystem.init();
        TypeMapper.getInstance().getSafeTypeByName(JENA_REGISTERED_ON_THE_FLY);
    }

    @AfterAll
    static void unregisterDatatypeOnTheFly() {
        var typeMapper = TypeMapper.getInstance();
        typeMapper.unregisterDatatype(typeMapper.getTypeByName(JENA_REGISTERED_ON_THE_FLY));
    }

    @ParameterizedTest
    @CsvSource({
        "Float, xsd:float",
        "MonthDay, xsd:gMonthDay",
        "URI, xsd:anyURI",
        "IRI, xsd:anyURI",
        "StringIRI, xsd:anyURI",
        "URL, xsd:anyURI",
        "StringFixedLanguage, xsd:string",
        "UUID, xsd:string",
        "Version, xsd:string",
        "LangString, rdf:langString",
        "AssetCode, xsd:string",
        "currency, xsd:string"
    })
    void classLabelToDatatype_cimPrimitive_returnsMappedDatatype(String label, String expected) {
        assertThat(XSDDatatypeMapper.classLabelToDatatype(label).getURI())
                .isEqualTo(expand(expected));
    }

    @ParameterizedTest
    @CsvSource({"LangString, xsd:string", "MonthDay, xsd:gMonthDay"})
    void datatypeForUntaggedValue_primitive_replacesOnlyLangString(String label, String expected) {
        var datatype = XSDDatatypeMapper.classLabelToDatatype(label);

        assertThat(XSDDatatypeMapper.datatypeForUntaggedValue(datatype).getURI())
                .isEqualTo(expand(expected));
    }

    private static String expand(String prefixedName) {
        return prefixedName.replace("xsd:", XSD.getURI()).replace("rdf:", RDF.getURI());
    }
}
