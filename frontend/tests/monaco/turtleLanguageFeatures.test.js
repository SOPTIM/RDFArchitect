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
import { beforeEach, expect, test, vi } from "vitest";

import {
    registerTurtleLanguageFeatures,
    setLanguageContext,
} from "$lib/monaco/turtleLanguageFeatures.js";

const CIM = "http://iec.ch/TC57/CIM100#";
const SH = "http://www.w3.org/ns/shacl#";
const HEADER = [
    `@prefix cim: <${CIM}> .`,
    `@prefix c: <${CIM}> .`,
    `@prefix sh: <${SH}> .`,
    "",
].join("\n");

const monaco = {
    languages: {
        CompletionItemKind: {},
        registerCompletionItemProvider: (_language, provider) =>
            (completion = provider),
        registerHoverProvider: (_language, provider) => (hover = provider),
    },
};

const context = {
    terms: new Map([
        term(`${CIM}Breaker`, "CLASS", { label: "Breaker" }),
        term(`${CIM}Switch.open`, "PROPERTY", {
            label: "open",
            comment: "Is it <i>open</i> (&gt; 0)?",
            schemas: ["EQ", "SSH"],
        }),
        term(`${CIM}with space`, "CLASS"),
        term(`${SH}NodeShape`, "CLASS", { label: "Node shape", schemas: [] }),
        term(`${SH}path`, "PROPERTY", { schemas: [] }),
    ]),
    prefixes: [{ prefix: "cim:", uri: CIM }],
};

let completion;
let hover;

function term(iri, kind, more = {}) {
    return [iri, { iri, kind, schemas: ["EQ"], ...more }];
}

/** A model with the parts of Monaco's text model the providers read. */
function modelOf(text) {
    const lines = text.split("\n");
    const listeners = new Set();
    return {
        getLineContent: line => lines[line - 1],
        findMatches: vi.fn(source =>
            lines.flatMap((line, index) => {
                const matches = new RegExp(source, "iu").exec(line);
                const range = { startLineNumber: index + 1 };
                return matches ? [{ matches, range }] : [];
            }),
        ),
        onDidChangeContent: listener => {
            listeners.add(listener);
            return { dispose: () => listeners.delete(listener) };
        },
        /** Replaces one line, as typing in it does. */
        editLine: (line, next) => {
            lines[line - 1] = next;
            const range = { startLineNumber: line, endLineNumber: line };
            const event = { changes: [{ range, text: "" }], isFlush: false };
            [...listeners].forEach(listener => listener(event));
        },
    };
}

/** Completes at the `|` in the last line of a text. */
function complete(text, languageContext = context) {
    const line = text.split("\n").at(-1);
    const model = modelOf(text.replaceAll("|", ""));
    setLanguageContext(model, languageContext);
    return completion.provideCompletionItems(model, {
        lineNumber: text.split("\n").length,
        column: line.indexOf("|") + 1,
    }).suggestions;
}

function completedNames(line) {
    return complete(`${HEADER}${line}`).map(item => item.insertText);
}

/** Hovers the character after the `|` in a line. */
function hoverAt(line, languageContext = context) {
    const model = modelOf(`${HEADER}${line.replaceAll("|", "")}`);
    setLanguageContext(model, languageContext);
    return hover.provideHover(model, {
        lineNumber: HEADER.split("\n").length,
        column: line.indexOf("|") + 1,
    });
}

beforeEach(() => registerTurtleLanguageFeatures(monaco, "turtle"));

test.each([
    ["ex:S sh:path cim:|", ["cim:Breaker", "cim:Switch.open"]],
    ["ex:S sh:path c:Sw|", ["c:Breaker", "c:Switch.open"]],
    ["ex:S sh:|", ["sh:NodeShape", "sh:path"]],
    ["ex:S a sh:|", ["sh:NodeShape"]],
    ["ex:S sh:targetClass cim:|", ["cim:Breaker"]],
    ["ex:S sh:targetClass cim:Breaker, cim:|", ["cim:Breaker"]],
    ["ex:S [sh:class cim:|", ["cim:Breaker"]],
    ["ex:S sh:path unknown:|", []],
    ["ex:S sh:path Bre|", []],
    ["# see cim:|", []],
    [
        `<${CIM}x> sh:message "#1" ; sh:path cim:|`,
        ["cim:Breaker", "cim:Switch.open"],
    ],
])("provideCompletionItems_%s_offersMatchingTerms", (line, expected) => {
    expect(completedNames(line)).toEqual(expected);
});

test.each([
    ["@prefix |", [`cim: <${CIM}> .`]],
    ["@prefix ci|", [`cim: <${CIM}> .`]],
    ["PREFIX cim:|", [`cim: <${CIM}>`]],
    [`@prefix ci| <${CIM}> .`, []],
])("provideCompletionItems_%s_offersWorkspacePrefixes", (line, expected) => {
    expect(completedNames(line)).toEqual(expected);
});

test("provideCompletionItems_partOfNameTyped_replacesNameWithPrefix", () => {
    const [item] = complete(`${HEADER}ex:S sh:path cim:Swi|`);

    expect(item.range).toMatchObject({ startColumn: 14, endColumn: 21 });
});

test("provideCompletionItems_editedModel_rereadsPrefixesOnlyAfterDeclarationChanged", () => {
    const model = modelOf(`${HEADER}ex:S sh:path cim:`);
    setLanguageContext(model, context);
    const names = () =>
        completion
            .provideCompletionItems(model, { lineNumber: 4, column: 18 })
            .suggestions.map(item => item.insertText);

    expect(names()).toHaveLength(2);
    model.editLine(4, "ex:T sh:path cim:");
    expect(names()).toHaveLength(2);
    expect(model.findMatches).toHaveBeenCalledTimes(1);

    model.editLine(1, "@prefi cim:");
    expect(names()).toEqual([]);
    model.editLine(1, `@prefix cim: <${SH}> .`);
    expect(names()).toEqual(["cim:NodeShape", "cim:path"]);
});

test("resolveCompletionItem_commentWithHtml_documentsPlainText", () => {
    const item = complete(`${HEADER}ex:S sh:path cim:|`)[1];

    expect(completion.resolveCompletionItem(item)).toMatchObject({
        label: { label: "cim:Switch.open", description: undefined },
        detail: "Property in EQ, SSH",
        documentation: "Is it open (> 0)?",
    });
});

test("provideCompletionItems_labelUnlikeName_showsItNextToName", () => {
    const [item] = complete(`${HEADER}ex:S a sh:|`);

    expect(item.label).toEqual({
        label: "sh:NodeShape",
        description: "Node shape",
    });
});

test("provideCompletionItems_modelWithoutContext_offersNothing", () => {
    expect(complete(`${HEADER}ex:S sh:path cim:|`, null)).toEqual([]);
    expect(hoverAt("ex:S sh:path |cim:Switch.open", null)).toBeNull();
});

test.each([
    ["ex:S sh:path |cim:Switch.open.", 14, 29],
    ["ex:S sh:path cim:Switch.ope|n.", 14, 29],
    [`ex:S sh:path <${CIM}Switch|.open> .`, 14, 53],
])("provideHover_%s_showsTerm", (line, startColumn, endColumn) => {
    const { range, contents } = hoverAt(line);

    expect(range).toMatchObject({ startColumn, endColumn });
    expect(contents.at(-1).value).toBe(String.raw`Property in EQ\, SSH`);
});

test.each(["cim:Unknown|Term", "wo|rd", "unknown:Bre|aker", "cim:Breaker |"])(
    "provideHover_%s_showsNothing",
    line => {
        expect(hoverAt(line)).toBeNull();
    },
);

test.each([
    {
        name: "anotherNamespace",
        namespaces: [SH],
        hovers: false,
        completed: [],
    },
    {
        name: "anotherNamespaceAndTheFirstAgain",
        namespaces: [SH, CIM],
        hovers: false,
        completed: [],
    },
    {
        name: "theSameNamespace",
        namespaces: [CIM],
        hovers: true,
        completed: ["c:Breaker", "c:Switch.open"],
    },
])(
    "provideHoverAndCompletionItems_prefixDeclaredAgainWith_$name",
    ({ namespaces, hovers, completed }) => {
        const again = namespaces.map(iri => `@prefix c: <${iri}> .`).join("\n");
        const names = ["ex:S sh:path |c:Breaker .", "ex:S sh:path |c:path ."];

        const shown = names.map(line => hoverAt(`${line}\n${again}`));

        expect(shown.map(Boolean)).toEqual([hovers, false]);
        expect(completedNames(`${again}\nex:S sh:path c:|`)).toEqual(completed);
    },
);

test("provideHover_commentWithMarkup_escapesIt", () => {
    const comment =
        '<img src=x onerror="alert(1)"><script>alert(2)</script>' +
        "<scr<script>ipt>alert(3)</scr</script>ipt>" +
        "[run](command:x) ![](https://example.org/x.png) &lt;b&gt; p<max";
    const unsafe = {
        ...context,
        terms: new Map([
            term(`${CIM}X`, "CLASS", { label: "[l](command:y)", comment }),
        ]),
    };

    const [title, body] = hoverAt("|cim:X", unsafe).contents;

    expect(title.value).toBe(String.raw`**cim\:X** \(\[l\]\(command\:y\)\)`);
    expect(body).toEqual({
        value: String.raw`alert\(2\)\<script\>alert\(3\)\<\/script\>\[run\]\(command\:x\) \!\[\]\(https\:\/\/example\.org\/x\.png\) \<b\> p\<max`,
    });
});
