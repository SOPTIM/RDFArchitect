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
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.sys.JenaSystem;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.XSD;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class XSDDatatypeMapperTest {

    /**
     * {@code TypeMapper.getInstance()} is null until Jena has initialised, and this class can be
     * the first in the JVM to touch Jena.
     */
    @BeforeAll
    static void initialiseJena() {
        JenaSystem.init();
    }

    @ParameterizedTest
    @CsvSource({
        "Float, float",
        "String, string",
        "Boolean, boolean",
        "DateTime, dateTime",
        "Duration, duration",
        "Integer, integer",
        "MonthDay, gMonthDay",
        "URI, anyURI",
        "IRI, anyURI",
        "StringIRI, anyURI",
        "URL, anyURI",
        "StringFixedLanguage, string",
        "UUID, string",
        "Version, string"
    })
    void classLabelToDatatype_cimPrimitive_returnsRegisteredXsdDatatype(
            String label, String xsdLocalName) {
        var datatype = XSDDatatypeMapper.classLabelToDatatype(label);

        assertThat(datatype.getURI()).isEqualTo(XSD.getURI() + xsdLocalName);
        assertThat(TypeMapper.getInstance().getTypeByName(datatype.getURI())).isSameAs(datatype);
    }

    @Test
    void classLabelToDatatype_langString_returnsRdfLangString() {
        var datatype = XSDDatatypeMapper.classLabelToDatatype("LangString");

        assertThat(datatype.getURI()).isEqualTo(RDF.dtLangString.getURI());
        assertThat(TypeMapper.getInstance().getTypeByName(datatype.getURI())).isSameAs(datatype);
    }

    @Test
    void datatypeForUntaggedValue_langString_returnsXsdString() {
        var datatype =
                XSDDatatypeMapper.datatypeForUntaggedValue(
                        XSDDatatypeMapper.classLabelToDatatype("LangString"));

        assertThat(datatype.getURI()).isEqualTo(XSD.xstring.getURI());
    }

    @Test
    void datatypeForUntaggedValue_otherDatatype_returnsItUnchanged() {
        var monthDay = XSDDatatypeMapper.classLabelToDatatype("MonthDay");

        assertThat(XSDDatatypeMapper.datatypeForUntaggedValue(monthDay)).isSameAs(monthDay);
    }

    @Test
    void classLabelToDatatype_unmappedPrimitive_returnsXsdString() {
        var datatype = XSDDatatypeMapper.classLabelToDatatype("AssetCode");

        assertThat(datatype.getURI()).isEqualTo(XSD.xstring.getURI());
    }

    @Test
    void classLabelToDatatype_unmappedPrimitiveRegisteredByJena_returnsXsdString() {
        var registered =
                TypeMapper.getInstance().getSafeTypeByName(XSD.getURI() + "RegisteredUnknownCode");
        try {
            var datatype = XSDDatatypeMapper.classLabelToDatatype("RegisteredUnknownCode");

            assertThat(datatype.getURI()).isEqualTo(XSD.xstring.getURI());
        } finally {
            TypeMapper.getInstance().unregisterDatatype(registered);
        }
    }

    @Test
    void findMappedDatatype_unmappedPrimitive_returnsEmpty() {
        assertThat(XSDDatatypeMapper.findMappedDatatype("AssetCode")).isEmpty();
    }

    @Test
    void findMappedDatatype_aliasedPrimitive_returnsAlias() {
        assertThat(XSDDatatypeMapper.findMappedDatatype("UUID")).contains(XSDDatatype.XSDstring);
    }
}
