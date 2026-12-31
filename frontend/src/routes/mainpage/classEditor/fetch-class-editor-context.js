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

import { Class, DataType, DataTypeTypes, Package } from "$lib/models/dto";
import { classStore } from "$lib/stores/classStore.ts";
import { datatypesStore } from "$lib/stores/datatypesStore.ts";
import { packageStore } from "$lib/stores/packageStore.ts";
import { getXsdPrimitives } from "$lib/stores/xsdDatatypesStore.ts";

export async function getPackages(workspaceName, schemaName) {
    // fetch packages
    const packageData = await packageStore.getPackages(
        workspaceName,
        schemaName,
    );

    // Combine internal and external packages
    let packages = [];
    for (const pkg of packageData.internal) {
        packages.push(new Package(pkg));
    }
    for (const pkg of packageData.external) {
        packages.push(new Package({ ...pkg, external: true }));
    }

    packages.sort((a, b) =>
        a.label.localeCompare(b.label, undefined, {
            sensitivity: "base",
        }),
    );

    console.debug("PACKAGES:", packages);
    return packages;
}

export async function getDataTypes(workspaceName, schemaName) {
    const xsd = await getXsdPrimitives();
    const primitivesDto = await datatypesStore.getPrimitives(
        workspaceName,
        schemaName,
    );
    const dataTypesDto = await datatypesStore.getDatatypes(
        workspaceName,
        schemaName,
    );

    // combine all datatypes into one list
    let datatypes = [];
    for (const xsdDatatype of xsd) {
        datatypes.push(
            new DataType({
                iri: xsdDatatype.prefix + xsdDatatype.suffix,
                prefix: xsdDatatype.prefix,
                label: xsdDatatype.suffix,
                type: DataTypeTypes.PRIMITIVE,
            }),
        );
    }
    for (const primitiveDatatype of primitivesDto) {
        datatypes.push(
            new DataType({
                iri: primitiveDatatype.iri,
                prefix: primitiveDatatype.prefix,
                label: primitiveDatatype.label,
                type: DataTypeTypes.PRIMITIVE,
            }),
        );
    }
    for (const datatype of dataTypesDto) {
        datatypes.push(
            new DataType({
                iri: datatype.iri,
                prefix: datatype.prefix,
                label: datatype.label,
                type: DataTypeTypes.RANGE,
            }),
        );
    }

    datatypes.sort((a, b) =>
        a.label.localeCompare(b.label, undefined, {
            sensitivity: "base",
        }),
    );
    console.debug("DATATYPES:", datatypes);
    return datatypes;
}

export async function getClasses(
    workspaceName,
    schemaName,
    includeExternalClasses = true,
) {
    const res =
        (await classStore.getClasses(
            workspaceName,
            schemaName,
            includeExternalClasses,
        )) ?? [];
    let classes = res.map(cls => new Class(cls));
    console.debug("CLASSES:", classes);
    return classes;
}
