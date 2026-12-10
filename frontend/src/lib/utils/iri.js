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

/**
 * Shortens an IRI to a prefixed name, e.g. "cim:ACLineSegment". Uses the longest matching
 * namespace that has a prefix.
 * @param {Array<{prefix: string, uri: string}>} namespaces The known namespaces
 * @param {string} iri The IRI to shorten
 * @returns {string} The prefixed name, or the IRI if no namespace matches
 */
export function shortenIri(namespaces, iri) {
    if (!iri) {
        return iri ?? "";
    }
    let namespace;
    for (const candidate of namespaces ?? []) {
        if (
            candidate.prefix &&
            iri.startsWith(candidate.uri) &&
            (!namespace || candidate.uri.length > namespace.uri.length)
        ) {
            namespace = candidate;
        }
    }
    return namespace
        ? `${namespace.prefix}:${iri.substring(namespace.uri.length)}`
        : iri;
}

/**
 * Expands a prefixed name, e.g. "cim:ACLineSegment", to an IRI.
 * @param {Array<{prefix: string, uri: string}>} namespaces The known namespaces
 * @param {string} text The prefixed name or IRI
 * @returns {string} The IRI, or the trimmed text if it does not start with a known prefix
 */
export function expandIri(namespaces, text) {
    const trimmed = (text ?? "").trim();
    const colon = trimmed.indexOf(":");
    if (colon < 0) {
        return trimmed;
    }
    const prefix = trimmed.substring(0, colon);
    const namespace = (namespaces ?? []).find(
        candidate => prefix && candidate.prefix === prefix,
    );
    return namespace ? namespace.uri + trimmed.substring(colon + 1) : trimmed;
}

/**
 * Finds the resource that typed text names: by its IRI, its prefixed name, or its label if no
 * other resource has the same label.
 * @param {Array<Object>} resources The resources to search
 * @param {string} text The typed text
 * @param {Array<{prefix: string, uri: string}>} namespaces The known namespaces
 * @param {function(Object): string} getIri Returns the IRI of a resource
 * @param {function(Object): string} getLabel Returns the label of a resource
 * @returns {Object | undefined} The resource, or undefined if none or several match
 */
export function findResource(resources, text, namespaces, getIri, getLabel) {
    const trimmed = (text ?? "").trim();
    if (!trimmed) {
        return undefined;
    }
    const iri = expandIri(namespaces, trimmed);
    const byIri = (resources ?? []).find(resource => getIri(resource) === iri);
    if (byIri) {
        return byIri;
    }
    const byLabel = (resources ?? []).filter(
        resource => getLabel(resource) === trimmed,
    );
    return byLabel.length === 1 ? byLabel[0] : undefined;
}

/**
 * Compares two texts by local name, ignoring case, and then by the whole text.
 * @param {string} one The first IRI, prefixed name or label
 * @param {string} other The second IRI, prefixed name or label
 * @returns {number} A negative number if one comes first, a positive number if other comes first
 */
export function compareByLocalName(one, other) {
    return (
        uriSuffix(one).localeCompare(uriSuffix(other), undefined, {
            sensitivity: "base",
        }) || one.localeCompare(other)
    );
}
