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
 * Completion and hover for Turtle.
 *
 * Both answer from the context of the editor's model. A model without one gets neither, so an
 * editor offers what it did before it was given a context.
 *
 * Labels, comments and schema names come from imported files. They are shown as plain text: the
 * hover, which Monaco renders as Markdown, gets them escaped.
 */

/**
 * What completion and hover know about a model's surroundings.
 *
 * @typedef {object} LanguageContext
 * @property {Map<string, Term>} terms the known terms by IRI
 * @property {{prefix: string, uri: string}[]} prefixes the namespaces to offer in a prefix
 *     declaration, each prefix with its colon
 */

/**
 * @typedef {object} Term
 * @property {string} iri
 * @property {"CLASS" | "PROPERTY" | "ENUM_ENTRY" | "INDIVIDUAL" | "DATATYPE"} kind
 * @property {string} [label]
 * @property {string} [comment] may hold HTML, as the comments of CIM schemas do
 * @property {string[]} schemas the schemas that declare the term, none for a standard term
 */

const RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
const RDFS = "http://www.w3.org/2000/01/rdf-schema#";
const SH = "http://www.w3.org/ns/shacl#";

/** Predicates whose objects are classes. */
const CLASS_PREDICATES = new Set([
    `${RDF}type`,
    `${RDFS}subClassOf`,
    `${SH}class`,
    `${SH}targetClass`,
]);

const KIND_NAMES = {
    CLASS: "Class",
    PROPERTY: "Property",
    ENUM_ENTRY: "Enum entry",
    INDIVIDUAL: "Individual",
    DATATYPE: "XSD datatype",
};

const PREFIX_DECLARATION = /^\s*(?:@prefix|PREFIX)\s+([^\s:]*):\s*<([^>]*)>/i;
const UNFINISHED_PREFIX_DECLARATION = /^\s*(@prefix|PREFIX)\s+([^\s:]*:?)$/i;
const UNFINISHED_NAME = /([\p{L}\p{N}_.-]*):([\p{L}\p{N}_.:-]*)$/u;
/** The predicate before an unfinished object, which may follow other objects and commas. */
const PREDICATE_BEFORE_OBJECT = /([^\s;,()[\]]+)\s+(?:[^\s,]+\s*,\s*)*$/;
/** An IRI in angle brackets or a prefixed name, which does not end with a dot. */
const IRI_OR_NAME =
    /<([^<>\s]*)>|[\p{L}\p{N}_.-]*:(?:[\p{L}\p{N}_.:-]*[\p{L}\p{N}_:-])?/gu;
/** A local name that needs no escaping after a prefix. */
const PLAIN_LOCAL_NAME = /^[\p{L}\p{N}_](?:[\p{L}\p{N}_.-]*[\p{L}\p{N}_-])?$/u;

/** An IRI or a string, which may hold a `#`, or a `#` that starts a comment. */
const IRI_STRING_OR_HASH = /<[^<>\s]*>|"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|#/g;
/** An HTML tag with its name, such as `br` or `/p`. */
const HTML_TAG = /<(\/?[a-z][a-z\d]*)(?:\s[^<>]*)?\/?>/gi;
/** What a tag becomes in plain text; the others become nothing. */
const TEXT_OF_TAG = new Map([
    ["li", "\n• "],
    ["br", "\n"],
    ["/p", "\n"],
    ["/ul", "\n"],
    ["/ol", "\n"],
]);

const NOTHING = { suggestions: [] };

/** @type {WeakMap<object, LanguageContext>} */
const contexts = new WeakMap();

/** The declared prefixes of the models whose text was read for them. */
const knownPrefixes = new WeakMap();

/**
 * Sets what completion and hover know in a model.
 *
 * @param {object} model the Monaco text model
 * @param {LanguageContext | null | undefined} context the context, or nothing to offer neither
 */
export function setLanguageContext(model, context) {
    if (context) {
        contexts.set(model, context);
    } else {
        contexts.delete(model);
    }
}

/**
 * Registers completion and hover for a language.
 *
 * @param {object} monaco the Monaco namespace
 * @param {string} languageId the id Turtle is registered under
 */
export function registerTurtleLanguageFeatures(monaco, languageId) {
    const { Class, Property, EnumMember, Value, Struct, Module } =
        monaco.languages.CompletionItemKind;
    const itemKinds = {
        CLASS: Class,
        PROPERTY: Property,
        ENUM_ENTRY: EnumMember,
        INDIVIDUAL: Value,
        DATATYPE: Struct,
    };

    monaco.languages.registerCompletionItemProvider(languageId, {
        triggerCharacters: [":"],
        provideCompletionItems(model, position) {
            const context = contexts.get(model);
            const line = model.getLineContent(position.lineNumber);
            const before = line.slice(0, position.column - 1);
            if (!context || endsInComment(before)) {
                return NOTHING;
            }
            const rangeOf = typed => ({
                startLineNumber: position.lineNumber,
                startColumn: position.column - typed.length,
                endLineNumber: position.lineNumber,
                endColumn: position.column,
            });

            const declaration = UNFINISHED_PREFIX_DECLARATION.exec(before);
            if (declaration) {
                const [, keyword, typed] = declaration;
                const end = keyword.startsWith("@") ? " ." : "";
                return line.slice(before.length).trim()
                    ? NOTHING
                    : {
                          suggestions: context.prefixes.map(
                              ({ prefix, uri }) => ({
                                  label: { label: prefix, description: uri },
                                  kind: Module,
                                  insertText: `${prefix} <${uri}>${end}`,
                                  range: rangeOf(typed),
                              }),
                          ),
                      };
            }

            const name = UNFINISHED_NAME.exec(before);
            if (!name) {
                return NOTHING;
            }
            const [typed, prefix] = name;
            const prefixes = declaredPrefixes(model);
            const namespace = prefixes.get(prefix);
            if (!namespace) {
                return NOTHING;
            }
            const classesOnly = expectsClass(
                before.slice(0, -typed.length),
                prefixes,
            );
            const range = rangeOf(typed);
            const suggestions = [];
            for (const term of context.terms.values()) {
                const localName = term.iri.slice(namespace.length);
                if (
                    term.iri.startsWith(namespace) &&
                    (!classesOnly || term.kind === "CLASS") &&
                    PLAIN_LOCAL_NAME.test(localName)
                ) {
                    const label = `${prefix}:${localName}`;
                    suggestions.push({
                        label: { label, description: labelOf(term) },
                        kind: itemKinds[term.kind],
                        insertText: label,
                        range,
                        term,
                    });
                }
            }
            return { suggestions };
        },
        // Runs for the selected item only, so that a list of thousands of items shows at once.
        resolveCompletionItem: item =>
            item.term
                ? {
                      ...item,
                      detail: originOf(item.term),
                      documentation: plainText(item.term.comment),
                  }
                : item,
    });

    monaco.languages.registerHoverProvider(languageId, {
        provideHover(model, position) {
            const context = contexts.get(model);
            const found =
                context &&
                nameAt(
                    model.getLineContent(position.lineNumber),
                    position.column - 1,
                );
            if (!found) {
                return null;
            }
            const iri =
                found.iri ?? resolve(found.text, declaredPrefixes(model));
            const term = context.terms.get(iri);
            if (!term) {
                return null;
            }
            const label = labelOf(term);
            return {
                range: {
                    startLineNumber: position.lineNumber,
                    startColumn: found.start + 1,
                    endLineNumber: position.lineNumber,
                    endColumn: found.start + found.text.length + 1,
                },
                contents: [
                    `**${asMarkdown(found.text)}**${label ? ` \\(${asMarkdown(label)}\\)` : ""}`,
                    asMarkdown(plainText(term.comment)),
                    asMarkdown(originOf(term)),
                ]
                    .filter(Boolean)
                    .map(value => ({ value })),
            };
        },
    });
}

/** Whether a line that ends here ends in a comment, not counting `#` in IRIs and strings. */
function endsInComment(before) {
    return before.match(IRI_STRING_OR_HASH)?.includes("#") ?? false;
}

/**
 * The prefixes a model declares.
 *
 * Finding them reads the whole text, so they are kept until an edit can change them: one that adds
 * or removes lines, or changes a line that is or was a declaration.
 *
 * @param {object} model the Monaco text model
 * @returns {Map<string, string | null>} the namespaces by prefix without colon, null for a prefix
 *     declared with different namespaces
 */
function declaredPrefixes(model) {
    const known = knownPrefixes.get(model);
    if (known) {
        return known;
    }
    const found = model.findMatches(
        PREFIX_DECLARATION.source,
        false,
        true,
        false,
        null,
        true,
    );
    const prefixes = new Map();
    for (const { matches } of found) {
        const [, prefix, namespace] = matches;
        const agrees =
            !prefixes.has(prefix) || prefixes.get(prefix) === namespace;
        prefixes.set(prefix, agrees ? namespace : null);
    }
    const lines = new Set(found.map(({ range }) => range.startLineNumber));
    knownPrefixes.set(model, prefixes);
    const listener = model.onDidChangeContent(({ changes, isFlush }) => {
        const keepsLines = changes.every(
            ({ range, text }) =>
                range.startLineNumber === range.endLineNumber &&
                !/[\r\n]/.test(text),
        );
        const changesDeclaration = ({ range: { startLineNumber: line } }) =>
            lines.has(line) ||
            PREFIX_DECLARATION.test(model.getLineContent(line));
        if (isFlush || !keepsLines || changes.some(changesDeclaration)) {
            knownPrefixes.delete(model);
            listener.dispose();
        }
    });
    return prefixes;
}

function resolve(name, prefixes) {
    const colon = name.indexOf(":");
    const namespace = prefixes.get(name.slice(0, colon));
    return colon >= 0 && namespace ? namespace + name.slice(colon + 1) : null;
}

function expectsClass(beforeObject, prefixes) {
    const predicate = PREDICATE_BEFORE_OBJECT.exec(beforeObject)?.[1] ?? "";
    return (
        predicate === "a" || CLASS_PREDICATES.has(resolve(predicate, prefixes))
    );
}

/** The IRI or prefixed name around an offset of a line, with `iri` set for an IRI. */
function nameAt(line, offset) {
    for (const match of line.matchAll(IRI_OR_NAME)) {
        const [text, iri] = match;
        if (match.index <= offset && offset < match.index + text.length) {
            return { text, iri, start: match.index };
        }
    }
    return null;
}

/** The label, unless the name shows it already, as `ACLineSegment.r` does for the label `r`. */
function labelOf({ iri, label }) {
    const shown = ["#", "/", "."].some(before => iri.endsWith(before + label));
    return label && !shown ? label : undefined;
}

/** What a term is and which schemas declare it. */
function originOf({ kind, schemas }) {
    if (kind === "DATATYPE") {
        return KIND_NAMES[kind];
    }
    return `${KIND_NAMES[kind]} in ${schemas.join(", ") || "SHACL"}`;
}

/** The text of a comment without its HTML tags and entities. */
function plainText(comment) {
    if (!comment) {
        return "";
    }
    // The split puts the name of each tag between the texts around it.
    const withoutTags = comment
        .split(HTML_TAG)
        .map((part, index) =>
            index % 2 === 0
                ? part.replaceAll("<", "&lt;")
                : (TEXT_OF_TAG.get(part.toLowerCase()) ?? ""),
        )
        .join("");
    // A parsed document runs no scripts and loads nothing. Only the entities are left to decode.
    return new DOMParser()
        .parseFromString(withoutTags, "text/html")
        .body.textContent.replace(/\s*\n\s*/g, "\n")
        .trim();
}

/** Markdown that shows a text as it is: all punctuation escaped, each line a paragraph. */
function asMarkdown(text) {
    return text
        .replace(/[!-/:-@[-`{-~]/g, String.raw`\$&`)
        .replace(/\s*\n\s*/g, "\n\n");
}
