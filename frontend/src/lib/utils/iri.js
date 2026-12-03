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

import { URI } from "$lib/models/dto/index.ts";
import { withColon } from "$lib/utils/namespace.js";

/**
 * The full URI of a resource as the backend sends it: a URI split into prefix and suffix, or a
 * string that already is the URI.
 */
export function uriString(uri) {
    if (typeof uri === "string") {
        return uri;
    }
    return `${uri?.prefix ?? ""}${uri?.suffix ?? ""}`;
}

/** The local name of an iri, or the iri itself when it cannot be parsed. */
export function uriSuffix(iri) {
    if (!iri) {
        return "";
    }
    try {
        return new URI(iri).suffix;
    } catch {
        return iri;
    }
}

export function shortenIri(namespaces, iri) {
    if (!iri) {
        return iri ?? "";
    }
    if (!Array.isArray(namespaces) || namespaces.length === 0) {
        return iri;
    }
    for (const namespace of namespaces) {
        if (!namespace?.uri || !namespace?.prefix) {
            continue;
        }
        if (iri.startsWith(namespace.uri)) {
            return (
                withColon(namespace.prefix) +
                iri.substring(namespace.uri.length)
            );
        }
    }
    return iri;
}
