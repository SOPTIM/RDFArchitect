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
 * Editor colours, taken from the palette in the `@theme` block of `src/app.css`.
 *
 * Monaco needs plain hex strings when the theme is registered, so the values are copies rather
 * than `var(--color-…)` references. Keep them in step with `app.css`.
 *
 * The palette's orange, pink and subtle gray read too faintly as 13px text on white, so comments,
 * strings, query predicates and SPARQL variables use darker shades of them.
 * `tests/monaco/themeContrast.test.js` holds every token to 4.5:1.
 */

export const THEME_NAME = "rdfa-turtle";

/**
 * The colours of the context menu and the completion list. Monaco paints its widgets with CSS
 * variables resolved from these. The context menu is drawn in a shadow root that the app's
 * stylesheets do not reach, so these colours are the only styling the app gives it.
 *
 * A menu's selected row uses `list.hover*`, not `menu.selection*`: that is the pair Monaco's menu
 * styles read.
 */
const MENU_AND_WIDGETS = {
    "menu.background": "#f9f9f9",
    "menu.foreground": "#303030",
    "menu.border": "#e0e0e0",
    "menu.separatorBackground": "#e0e0e0",
    // White on this blue reads at only 1.9:1.
    "list.hoverBackground": "#90c1f1",
    "list.hoverForeground": "#303030",
    "widget.border": "#e0e0e0",
    "widget.shadow": "#0000001f",
    "editorWidget.background": "#f9f9f9",
    "editorWidget.foreground": "#303030",
    "editorWidget.border": "#e0e0e0",
    "editorSuggestWidget.background": "#f9f9f9",
    "editorSuggestWidget.foreground": "#303030",
    "editorSuggestWidget.border": "#e0e0e0",
    "editorSuggestWidget.selectedBackground": "#90c1f1",
    "editorSuggestWidget.selectedForeground": "#303030",
    "editorSuggestWidget.focusHighlightForeground": "#0a3a7a",
    "editorSuggestWidget.highlightForeground": "#1f75cb",
    focusBorder: "#1f75cb",
};

export const THEME = {
    base: "vs",
    inherit: true,
    rules: [
        { token: "comment", foreground: "696969", fontStyle: "italic" },
        { token: "directive", foreground: "6e49cb", fontStyle: "bold" },
        { token: "prefix", foreground: "1f75cb" },
        { token: "localName", foreground: "2e2e2e" },
        { token: "iri", foreground: "1f75cb", fontStyle: "underline" },
        { token: "blankNode", foreground: "6e49cb" },
        { token: "string", foreground: "c2410c" },
        { token: "escape", foreground: "db3b21" },
        { token: "number", foreground: "6e49cb" },
        { token: "boolean", foreground: "6e49cb" },
        { token: "typeKeyword", foreground: "1f75cb", fontStyle: "bold" },
        { token: "typeMarker", foreground: "696969" },
        { token: "shaclQuery", foreground: "c21d68", fontStyle: "bold" },
        { token: "sparqlKeyword", foreground: "1f75cb", fontStyle: "bold" },
        { token: "sparqlFunction", foreground: "6e49cb" },
        { token: "sparqlVariable", foreground: "a8480e" },
        { token: "sparqlOperator", foreground: "2e2e2e" },
        { token: "invalid", foreground: "db3b21", fontStyle: "underline" },
    ],
    colors: {
        "editor.background": "#ffffff",
        "editor.foreground": "#303030",
        "editorLineNumber.foreground": "#707070",
        "editorLineNumber.activeForeground": "#1a6bbd",
        "editor.lineHighlightBackground": "#f1f1f1",
        "editor.selectionBackground": "#cfe3f8",
        "editorIndentGuide.background1": "#e0e0e0",
        "editorGutter.background": "#f9f9f9",
        ...MENU_AND_WIDGETS,
    },
};
