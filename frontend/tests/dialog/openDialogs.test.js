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
import { afterEach, expect, test } from "vitest";

import { isDialogOpen } from "$lib/dialog/openDialogs.js";

/** Monaco keeps its find widget in the editor after closing it, with `aria-hidden`. */
const editor = findHidden =>
    `<div class="monaco-editor"><div class="find-widget" role="dialog" aria-hidden="${findHidden}"></div></div>`;

afterEach(() => {
    document.body.innerHTML = "";
});

test.each([
    ["noDialog", "<main></main>", false],
    ["editorWithOpenFindWidget", editor(false), false],
    ["editorWithClosedFindWidget", editor(true), false],
    ["dialog", '<div role="dialog"></div>', true],
    ["alertDialog", '<div role="alertdialog"></div>', true],
    [
        "dialogWithEditorAndFindWidget",
        `<div role="dialog">${editor(false)}</div>`,
        true,
    ],
    [
        "dialogOverEditorWithFindWidget",
        `${editor(true)}<div role="dialog"></div>`,
        true,
    ],
])("isDialogOpen_%s_returnsWhetherAnAppDialogIsOpen", (_, html, expected) => {
    document.body.innerHTML = html;

    expect(isDialogOpen()).toBe(expected);
});
