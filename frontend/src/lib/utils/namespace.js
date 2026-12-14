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

/**
 * The prefix as a prefixed name starts with it, with a trailing colon.
 * @param prefix The prefix, with or without a trailing colon
 * @returns {string} The prefix with a trailing colon
 */
export function withColon(prefix) {
    const trimmed = (prefix ?? "").trim();
    return trimmed.endsWith(":") ? trimmed : `${trimmed}:`;
}

/**
 * The prefix as RDF stores it, without a trailing colon.
 * @param prefix The prefix, with or without a trailing colon
 * @returns {string} The prefix without a trailing colon
 */
export function withoutColon(prefix) {
    return (prefix ?? "").trim().replace(/:$/, "");
}
/**
 * Formats a namespace as it is shown in a field: its prefix without colon, e.g. "cim", or its URI
 * if it has no prefix.
 * @param {{prefix: string, uri: string}} namespace The namespace to format
 * @returns {string} The formatted namespace
 */
export function formatNamespace(namespace) {
    return namespace.prefix || namespace.uri;
}

/**
 * Formats a namespace as it is shown in a list of options: its prefix and its URI, e.g.
 * "cim: http://iec.ch/TC57/CIM100#", or only its URI if it has no prefix.
 * @param {{prefix: string, uri: string}} namespace The namespace to format
 * @returns {string} The formatted namespace
 */
export function formatNamespaceOption(namespace) {
    return namespace.prefix
        ? `${namespace.prefix}: ${namespace.uri}`
        : namespace.uri;
}

/**
 * Resolves typed text to a namespace URI. Accepts a prefix with or without a colon, a namespace
 * URI, or an option as {@link formatNamespaceOption} writes it.
 * @param {Array<{prefix: string, uri: string}>} namespaces The known namespaces
 * @param {string} text The typed text
 * @returns {string} The URI of the matching namespace, or the trimmed text if none matches
 */
export function resolveNamespace(namespaces, text) {
    const trimmed = (text ?? "").trim();
    if (!trimmed) {
        return trimmed;
    }
    const match = (namespaces ?? []).find(
        namespace =>
            namespace.uri === trimmed ||
            formatNamespaceOption(namespace) === trimmed ||
            (namespace.prefix && namespace.prefix === withoutColon(trimmed)),
    );
    return match ? match.uri : trimmed;
}

/**
 * Compares namespaces by prefix and then by URI, with namespaces without prefix last.
 * @param {{prefix: string, uri: string}} one The first namespace
 * @param {{prefix: string, uri: string}} other The second namespace
 * @returns {number} A negative number if one comes first, a positive number if other comes first
 */
export function compareNamespaces(one, other) {
    if (!one.prefix !== !other.prefix) {
        return one.prefix ? -1 : 1;
    }
    return (
        (one.prefix ?? "").localeCompare(other.prefix ?? "") ||
        one.uri.localeCompare(other.uri)
    );
}
